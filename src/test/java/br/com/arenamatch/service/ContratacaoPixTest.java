package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.dto.CheckoutDTO;
import br.com.arenamatch.dto.ContratacaoDTO;
import br.com.arenamatch.dto.PixDTO;
import br.com.arenamatch.dto.SituacaoCheckoutDTO;
import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.entity.PlanoOferta;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.enums.ModalidadeAssinatura;
import br.com.arenamatch.enums.Periodicidade;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.CobrancaRepository;
import br.com.arenamatch.repository.PagamentoRepository;
import br.com.arenamatch.repository.PlanoOfertaRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** ARENA-123: Pix na nossa tela, com o código copia e cola guardado na cobrança. */
class ContratacaoPixTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final LocalDateTime AGORA = LocalDateTime.of(2027, 3, 10, 14, 0);
    private static final String CODIGO = "00020126580014BR.GOV.BCB.PIX-teste";

    private GatewayPagamento gateway;
    private AssinaturaRepository assinaturaRepository;
    private CobrancaRepository cobrancaRepository;
    private UsuarioRepository usuarioRepository;
    private ProcessamentoPagamentoService processamento;
    private ContratacaoAssinaturaService service;

    private Usuario usuario;
    private Assinatura salva;
    private Cobranca cobranca;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        gateway = mock(GatewayPagamento.class);
        assinaturaRepository = mock(AssinaturaRepository.class);
        cobrancaRepository = mock(CobrancaRepository.class);
        PlanoOfertaRepository ofertaRepository = mock(PlanoOfertaRepository.class);
        usuarioRepository = mock(UsuarioRepository.class);
        UsuarioAutenticadoService usuarioAutenticado = mock(UsuarioAutenticadoService.class);
        processamento = mock(ProcessamentoPagamentoService.class);
        ParametroSistemaService parametroService = mock(ParametroSistemaService.class);
        CpfValidator cpfValidator = mock(CpfValidator.class);
        LiberacaoVendaService liberacaoVenda = mock(LiberacaoVendaService.class);
        PagamentoProperties properties = new PagamentoProperties();
        properties.setUrlPublica("https://arena.teste");

        TransactionTemplate tx = mock(TransactionTemplate.class);
        when(tx.execute(any())).thenAnswer(inv -> ((TransactionCallback<Object>) inv.getArgument(0))
                .doInTransaction(mock(TransactionStatus.class)));
        doAnswer(inv -> {
            ((Consumer<TransactionStatus>) inv.getArgument(0)).accept(mock(TransactionStatus.class));
            return null;
        }).when(tx).executeWithoutResult(any());

        service = new ContratacaoAssinaturaService(gateway, assinaturaRepository, cobrancaRepository,
                mock(PagamentoRepository.class), ofertaRepository, usuarioRepository, usuarioAutenticado, processamento,
                mock(HistoricoAssinaturaService.class), mock(OperacaoPendenteService.class), parametroService, cpfValidator,
                properties, liberacaoVenda, tx, Clock.fixed(AGORA.atZone(ZONA).toInstant(), ZONA));

        usuario = new Usuario();
        usuario.setId(7L);
        usuario.setEmail("time@arena.teste");
        usuario.setCpf("52998224725");
        when(usuarioAutenticado.exigirUsuario()).thenReturn(usuario);
        when(usuarioRepository.travarPorId(7L)).thenReturn(Optional.of(usuario));
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        when(cpfValidator.isValido("52998224725")).thenReturn(true);
        when(liberacaoVenda.isVendaDisponivelPara(usuario)).thenReturn(true);
        when(parametroService.buscarHorasExpiracaoCheckout()).thenReturn(24);
        when(assinaturaRepository.findFirstByUsuarioIdAndEstado(eq(7L), any())).thenReturn(Optional.empty());
        when(assinaturaRepository.findFirstByUsuarioIdAndEstadoIn(eq(7L), any())).thenReturn(Optional.empty());

        PlanoOferta oferta = new PlanoOferta();
        oferta.setId(1L);
        oferta.setPlano(PlanoAssinatura.PRO);
        oferta.setPeriodicidade(Periodicidade.MENSAL);
        oferta.setValor(new BigDecimal("19.90"));
        when(ofertaRepository.findFirstByPlanoAndPeriodicidadeAndDisponivelVendaTrue(PlanoAssinatura.PRO, Periodicidade.MENSAL))
                .thenReturn(Optional.of(oferta));
        when(assinaturaRepository.save(any(Assinatura.class))).thenAnswer(inv -> {
            Assinatura a = inv.getArgument(0);
            if (a.getId() == null) {
                a.setId(50L);
            }
            salva = a;
            return a;
        });
        when(assinaturaRepository.findById(50L)).thenAnswer(inv -> Optional.ofNullable(salva));
        when(cobrancaRepository.save(any(Cobranca.class))).thenAnswer(inv -> {
            Cobranca c = inv.getArgument(0);
            c.setId(60L);
            cobranca = c;
            return c;
        });
        when(cobrancaRepository.findById(60L)).thenAnswer(inv -> Optional.ofNullable(cobranca));
        when(gateway.criarPix(any())).thenAnswer(inv -> {
            GatewayPagamento.NovoPix novo = inv.getArgument(0);
            return new GatewayPagamento.PixGerado("PAY-1", CODIGO, "iVBORw0KGgo=", novo.expiraEm());
        });
    }

    private CheckoutDTO contratarPix() {
        ContratacaoDTO dto = new ContratacaoDTO();
        dto.setModalidade(ModalidadeAssinatura.PIX_MENSAL);
        dto.setAceiteTermos(true);
        return service.contratar(dto);
    }

    @Test
    void pixNasceNaNossaTelaComOCodigoGuardadoNaCobranca() {
        CheckoutDTO checkout = contratarPix();

        ArgumentCaptor<GatewayPagamento.NovoPix> novo = ArgumentCaptor.forClass(GatewayPagamento.NovoPix.class);
        verify(gateway).criarPix(novo.capture());
        verify(gateway, never()).criarCheckoutAvulso(any());
        assertEquals(cobranca.getReferencia().toString(), novo.getValue().referencia());
        assertEquals("time@arena.teste", novo.getValue().emailPagador());
        assertEquals(0, new BigDecimal("19.90").compareTo(novo.getValue().valor()));
        assertEquals(AGORA.plusHours(24), novo.getValue().expiraEm());
        assertTrue(novo.getValue().chaveIdempotencia().startsWith("PIX:" + cobranca.getReferencia()));

        assertEquals("pagamento-pix.xhtml?ref=" + cobranca.getReferencia(), checkout.getUrl());
        assertEquals(checkout.getUrl(), salva.getCheckoutUrl());
        assertEquals("PAY-1", cobranca.getCheckoutExterno());
        assertEquals(CODIGO, cobranca.getPixCopiaCola());
        assertEquals("iVBORw0KGgo=", cobranca.getPixQrBase64());
        assertEquals(AGORA.plusHours(24), cobranca.getCheckoutExpiraEm());
    }

    @Test
    void pixValidoNaoGeraOutroPagamento() {
        CheckoutDTO primeiro = contratarPix();
        when(assinaturaRepository.findFirstByUsuarioIdAndEstado(7L, EstadoAssinatura.PENDENTE)).thenReturn(Optional.of(salva));
        salva.setCheckoutExpiraEm(AGORA.plusHours(24));

        CheckoutDTO segundo = contratarPix();

        assertEquals(primeiro.getUrl(), segundo.getUrl());
        verify(gateway, times(1)).criarPix(any());
    }

    @Test
    void pixRecusadoPeloGatewayExpiraAContratacao() {
        doThrow(new GatewayPagamento.RecusouException("sem chave Pix")).when(gateway).criarPix(any());

        ResponseStatusException e = assertThrows(ResponseStatusException.class, this::contratarPix);

        assertEquals(400, e.getStatusCode().value());
        verify(processamento).expirarRecusado(any(Assinatura.class), any());
    }

    @Test
    void situacaoDoPixAguardandoConfirmadoEVencido() {
        contratarPix();
        salva.setUsuarioId(7L);
        UUID ref = cobranca.getReferencia();
        when(cobrancaRepository.findByReferencia(ref)).thenAnswer(inv -> Optional.of(cobranca));

        PixDTO aguardando = service.pix(ref.toString());
        assertEquals(SituacaoCheckoutDTO.AGUARDANDO, aguardando.getSituacao());
        assertEquals(CODIGO, aguardando.getCopiaECola());
        assertEquals("iVBORw0KGgo=", aguardando.getQrCodeBase64());
        // Enquanto a cobrança está aberta, a consulta sincroniza com o gateway.
        verify(processamento).sincronizarAssinatura(eq(50L), any());

        cobranca.setEstado(EstadoCobranca.QUITADA);
        assertEquals(SituacaoCheckoutDTO.CONFIRMADO, service.pix(ref.toString()).getSituacao());

        cobranca.setEstado(EstadoCobranca.ABERTA);
        cobranca.setCheckoutExpiraEm(AGORA.minusMinutes(1));
        assertEquals(SituacaoCheckoutDTO.EXPIRADO, service.pix(ref.toString()).getSituacao());
    }

    @Test
    void pixDeOutroUsuarioNaoAparece() {
        contratarPix();
        salva.setUsuarioId(99L);
        UUID ref = cobranca.getReferencia();
        when(cobrancaRepository.findByReferencia(ref)).thenAnswer(inv -> Optional.of(cobranca));

        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> service.pix(ref.toString()));
        assertEquals(404, e.getStatusCode().value());
        assertThrows(ResponseStatusException.class, () -> service.pix("nao-e-uuid"));
    }

    @Test
    void chaveDeIdempotenciaIncluiAValidade() {
        // Um Pix novo para a mesma cobrança (depois de vencer o anterior) não pode devolver o pagamento antigo.
        contratarPix();
        assertEquals("PIX:" + cobranca.getReferencia() + ":" + AGORA.plusHours(24).atZone(ZONA).toEpochSecond(), capturarChave());
    }

    private String capturarChave() {
        ArgumentCaptor<GatewayPagamento.NovoPix> novo = ArgumentCaptor.forClass(GatewayPagamento.NovoPix.class);
        verify(gateway).criarPix(novo.capture());
        return novo.getValue().chaveIdempotencia();
    }
}
