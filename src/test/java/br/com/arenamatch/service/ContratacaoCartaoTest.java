package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.dto.CheckoutDTO;
import br.com.arenamatch.dto.ContratacaoDTO;
import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.entity.PlanoOferta;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.ModalidadeAssinatura;
import br.com.arenamatch.enums.OrigemHistorico;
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

/** ARENA-122: cartão digitado na tela, com o token do formulário do Mercado Pago e sem redirecionamento. */
class ContratacaoCartaoTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final LocalDateTime AGORA = LocalDateTime.of(2027, 3, 10, 14, 0);
    private static final String TOKEN = "tok-cartao-uso-unico";

    private GatewayPagamento gateway;
    private AssinaturaRepository assinaturaRepository;
    private CobrancaRepository cobrancaRepository;
    private PlanoOfertaRepository ofertaRepository;
    private UsuarioRepository usuarioRepository;
    private UsuarioAutenticadoService usuarioAutenticado;
    private ProcessamentoPagamentoService processamento;
    private ParametroSistemaService parametroService;
    private CpfValidator cpfValidator;
    private LiberacaoVendaService liberacaoVenda;
    private PagamentoProperties properties;
    private ContratacaoAssinaturaService service;

    private Usuario usuario;
    private Assinatura salva;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        gateway = mock(GatewayPagamento.class);
        assinaturaRepository = mock(AssinaturaRepository.class);
        cobrancaRepository = mock(CobrancaRepository.class);
        ofertaRepository = mock(PlanoOfertaRepository.class);
        usuarioRepository = mock(UsuarioRepository.class);
        usuarioAutenticado = mock(UsuarioAutenticadoService.class);
        processamento = mock(ProcessamentoPagamentoService.class);
        parametroService = mock(ParametroSistemaService.class);
        cpfValidator = mock(CpfValidator.class);
        liberacaoVenda = mock(LiberacaoVendaService.class);
        properties = new PagamentoProperties();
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
            return c;
        });
    }

    private ContratacaoDTO cartao(String token, String email) {
        ContratacaoDTO dto = new ContratacaoDTO();
        dto.setModalidade(ModalidadeAssinatura.CARTAO_RECORRENTE);
        dto.setAceiteTermos(true);
        dto.setTokenCartao(token);
        dto.setEmailPagador(email);
        return dto;
    }

    private GatewayPagamento.Contrato contratoAutorizado() {
        return new GatewayPagamento.Contrato("PRE-1", salva.getReferencia().toString(),
                GatewayPagamento.STATUS_CONTRATO_AUTORIZADO, null, new BigDecimal("19.90"), AGORA.plusMonths(1));
    }

    @Test
    void cartaoAprovadoCriaContratoAutorizadoSemRedirecionarAoMercadoPago() {
        when(gateway.criarContratoRecorrente(any())).thenAnswer(inv -> contratoAutorizado());

        CheckoutDTO checkout = service.contratar(cartao(TOKEN, " pagador@exemplo.com "));

        ArgumentCaptor<GatewayPagamento.NovoContrato> novo = ArgumentCaptor.forClass(GatewayPagamento.NovoContrato.class);
        verify(gateway).criarContratoRecorrente(novo.capture());
        assertEquals(TOKEN, novo.getValue().tokenCartao());
        assertEquals("pagador@exemplo.com", novo.getValue().emailPagador());
        assertEquals(0, new BigDecimal("19.90").compareTo(novo.getValue().valor()));
        // O cliente vai para a página de retorno do próprio Arena Match, que acompanha a confirmação.
        assertTrue(checkout.getUrl().startsWith("assinatura-retorno.xhtml?ref="));
        assertEquals("PRE-1", salva.getContratoExterno());
        assertEquals(checkout.getUrl(), salva.getCheckoutUrl());
        // A 1ª mensalidade é cobrada na hora: sincroniza logo, mas o acesso continua vindo só do pagamento confirmado.
        verify(processamento).sincronizarAssinatura(50L, OrigemHistorico.RECONCILIACAO);
    }

    @Test
    void semEmailUsaOdaContaDoArenaMatch() {
        when(gateway.criarContratoRecorrente(any())).thenAnswer(inv -> contratoAutorizado());

        service.contratar(cartao(TOKEN, null));

        ArgumentCaptor<GatewayPagamento.NovoContrato> novo = ArgumentCaptor.forClass(GatewayPagamento.NovoContrato.class);
        verify(gateway).criarContratoRecorrente(novo.capture());
        assertEquals("time@arena.teste", novo.getValue().emailPagador());
    }

    @Test
    void cartaoSemTokenEhRecusadoSemChamarOGateway() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> service.contratar(cartao(" ", null)));

        assertEquals(400, e.getStatusCode().value());
        assertEquals("Preencha os dados do cartão.", e.getReason());
        verify(gateway, never()).criarContratoRecorrente(any());
    }

    @Test
    void cartaoRecusadoExpiraAContratacaoEOrientaSobreOEmailEOPix() {
        when(gateway.criarContratoRecorrente(any())).thenThrow(new GatewayPagamento.RecusouException("Mercado Pago recusou (400 CC_VAL_433)"));

        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> service.contratar(cartao(TOKEN, null)));

        assertEquals(400, e.getStatusCode().value());
        assertEquals(ContratacaoAssinaturaService.MENSAGEM_CARTAO_RECUSADO, e.getReason());
        assertTrue(e.getReason().contains("Mercado Livre") && e.getReason().contains("Pix"));
        verify(processamento).expirarRecusado(any(Assinatura.class), eq(OrigemHistorico.USUARIO));
        verify(processamento, never()).sincronizarAssinatura(any(), any());
    }

    @Test
    void cartaoJaEnviadoNuncaGeraSegundoContrato() {
        Assinatura enviada = pendenteCartao();
        enviada.setContratoExterno("PRE-1");
        enviada.setCheckoutUrl("assinatura-retorno.xhtml?ref=" + enviada.getReferencia());
        when(assinaturaRepository.findFirstByUsuarioIdAndEstado(7L, EstadoAssinatura.PENDENTE)).thenReturn(Optional.of(enviada));

        // Mesmo escolhendo o Pix depois, o cartão já cobrado não é abandonado.
        ContratacaoDTO pix = cartao(null, null);
        pix.setModalidade(ModalidadeAssinatura.PIX_MENSAL);
        CheckoutDTO checkout = service.contratar(pix);

        assertEquals(enviada.getCheckoutUrl(), checkout.getUrl());
        verify(gateway, never()).criarContratoRecorrente(any());
        verify(gateway, never()).criarPix(any());
        verify(processamento, never()).expirar(any(), any());
        verify(processamento, never()).expirarRecusado(any(), any());
    }

    @Test
    void cartaoAindaACaminhoDoMercadoPagoBloqueiaOSegundoClique() {
        when(assinaturaRepository.findFirstByUsuarioIdAndEstado(7L, EstadoAssinatura.PENDENTE))
                .thenReturn(Optional.of(pendenteCartao()));

        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> service.contratar(cartao(TOKEN, null)));

        assertEquals(409, e.getStatusCode().value());
        verify(gateway, never()).criarContratoRecorrente(any());
    }

    @Test
    void tokenNaoApareceNoTextoDoContrato() {
        GatewayPagamento.NovoContrato novo = new GatewayPagamento.NovoContrato("ref", "PRO", "a@b.c", BigDecimal.TEN,
                "BRL", null, "ret", "not", TOKEN);
        assertFalse(novo.toString().contains(TOKEN));
        assertFalse(novo.toString().contains("a@b.c"));
        assertFalse(cartao(TOKEN, null).toString().contains(TOKEN));
    }

    private Assinatura pendenteCartao() {
        Assinatura p = new Assinatura();
        p.setId(40L);
        p.setUsuarioId(7L);
        p.setModalidade(ModalidadeAssinatura.CARTAO_RECORRENTE);
        p.setEstado(EstadoAssinatura.PENDENTE);
        p.setReferencia(UUID.randomUUID());
        p.setCheckoutExpiraEm(AGORA.plusHours(23));
        return p;
    }
}
