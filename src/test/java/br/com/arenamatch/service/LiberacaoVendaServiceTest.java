package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.dto.AlterarVendaDTO;
import br.com.arenamatch.dto.IncluirPilotoVendaDTO;
import br.com.arenamatch.dto.LiberacaoVendaDTO;
import br.com.arenamatch.entity.ParametroSistema;
import br.com.arenamatch.entity.PilotoVenda;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.AmbientePagamento;
import br.com.arenamatch.enums.Perfil;
import br.com.arenamatch.repository.ParametroSistemaRepository;
import br.com.arenamatch.repository.PilotoVendaRepository;
import br.com.arenamatch.repository.TimeRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

/** ARENA-119: a venda do PRO é aberta no banco, pelo admin, para todos ou só para os pilotos. */
class LiberacaoVendaServiceTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final LocalDateTime AGORA = LocalDateTime.of(2026, 12, 15, 10, 0);

    private final ParametroSistemaRepository parametroRepository = mock(ParametroSistemaRepository.class);
    private final PilotoVendaRepository pilotoRepository = mock(PilotoVendaRepository.class);
    private final UsuarioRepository usuarioRepository = mock(UsuarioRepository.class);
    private final TimeRepository timeRepository = mock(TimeRepository.class);
    private final PagamentoProperties properties = new PagamentoProperties();
    private LiberacaoVendaService service;

    private Usuario admin;
    private Usuario time;
    private Usuario outroTime;

    @BeforeEach
    void configurar() {
        Clock clock = Clock.fixed(AGORA.atZone(ZONA).toInstant(), ZONA);
        service = new LiberacaoVendaService(parametroRepository, pilotoRepository, usuarioRepository, timeRepository,
                new UsuarioAutenticadoService(usuarioRepository), properties, clock);
        admin = usuario(1L, "admin@arena.com", Perfil.ADMIN);
        time = usuario(2L, "time@arena.com", Perfil.REPRESENTANTE);
        outroTime = usuario(3L, "outro@arena.com", Perfil.REPRESENTANTE);
        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(time));
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(timeRepository.findByResponsavelId(any())).thenReturn(Optional.empty());
        when(pilotoRepository.findAllByOrderByIncluidoEmDesc()).thenReturn(List.of());
        logar(admin);
    }

    @AfterEach
    void limpar() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void vendaFechadaPorPadrao() {
        assertFalse(service.isVendaHabilitada());
        assertFalse(service.isVendaDisponivelPara(time));
        assertFalse(service.isVendaDisponivelParaEmail(null));
    }

    @Test
    void soOPilotoVeAVendaFechada() {
        when(pilotoRepository.existsByUsuarioId(2L)).thenReturn(true);
        when(pilotoRepository.existsByEmailDoUsuario("time@arena.com")).thenReturn(true);

        assertTrue(service.isVendaDisponivelPara(time));
        assertTrue(service.isVendaDisponivelParaEmail(" time@arena.com "));
        assertFalse(service.isVendaDisponivelPara(outroTime));
        assertFalse(service.isVendaDisponivelParaEmail(null));
    }

    @Test
    void vendaAbertaValeParaTodosInclusiveAnonimo() {
        parametro("true");

        assertTrue(service.isVendaDisponivelPara(outroTime));
        assertTrue(service.isVendaDisponivelParaEmail(null));
    }

    @Test
    void abrirAVendaGravaOParametro() {
        ArgumentCaptor<ParametroSistema> salvo = ArgumentCaptor.forClass(ParametroSistema.class);
        when(parametroRepository.save(salvo.capture())).thenAnswer(inv -> inv.getArgument(0));

        service.alterarVenda(alterar(true));

        assertEquals(LiberacaoVendaService.PAGAMENTO_VENDA_HABILITADA, salvo.getValue().getChave());
        assertEquals("true", salvo.getValue().getValor());
    }

    @Test
    void simuladoEmProducaoNaoVendeNemDeixaAbrir() {
        properties.getMercadopago().setAmbiente(AmbientePagamento.PRODUCAO);
        parametro("true");
        when(pilotoRepository.existsByUsuarioId(2L)).thenReturn(true);

        assertFalse(service.isVendaDisponivelPara(time));
        assertFalse(service.isVendaDisponivelParaEmail(null));
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> service.alterarVenda(alterar(true)))
                .getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> service.incluirPiloto(incluir(2L)))
                .getStatusCode().value());
    }

    @Test
    void mercadoPagoSoVendeComTodasAsCredenciais() {
        properties.setGateway(PagamentoProperties.GATEWAY_MERCADO_PAGO);
        properties.getMercadopago().setAccessToken("token");
        properties.getMercadopago().setWebhookSecret("segredo");

        LiberacaoVendaDTO situacao = service.situacao();
        assertFalse(situacao.isGatewayPronto());
        assertTrue(situacao.getMotivoGatewayNaoPronto().contains("MP_CONTA_RECEBEDORA"));
        assertThrows(ResponseStatusException.class, () -> service.alterarVenda(alterar(true)));

        properties.getMercadopago().setContaRecebedora("123");
        // ARENA-122: sem a chave pública o formulário de cartão não abre.
        assertFalse(service.situacao().isGatewayPronto());
        assertTrue(service.situacao().getMotivoGatewayNaoPronto().contains("MP_PUBLIC_KEY"));

        properties.getMercadopago().setPublicKey("APP_USR-chave-publica");
        assertTrue(service.situacao().isGatewayPronto());
        assertNull(service.situacao().getMotivoGatewayNaoPronto());
    }

    @Test
    void fecharAVendaSempreFunciona() {
        properties.getMercadopago().setAmbiente(AmbientePagamento.PRODUCAO);
        parametro("true");
        when(parametroRepository.save(any(ParametroSistema.class))).thenAnswer(inv -> inv.getArgument(0));

        service.alterarVenda(alterar(false));

        verify(parametroRepository).save(any(ParametroSistema.class));
    }

    @Test
    void incluirPilotoGravaQuemIncluiuEAObservacao() {
        ArgumentCaptor<PilotoVenda> salvo = ArgumentCaptor.forClass(PilotoVenda.class);
        when(pilotoRepository.save(salvo.capture())).thenAnswer(inv -> inv.getArgument(0));
        IncluirPilotoVendaDTO dto = incluir(2L);
        dto.setObservacao("  time parceiro  ");

        service.incluirPiloto(dto);

        assertEquals(2L, salvo.getValue().getUsuarioId());
        assertEquals(1L, salvo.getValue().getIncluidoPor());
        assertEquals(AGORA, salvo.getValue().getIncluidoEm());
        assertEquals("time parceiro", salvo.getValue().getObservacao());
    }

    @Test
    void contaAdminNaoPodeSerPiloto() {
        ResponseStatusException erro = assertThrows(ResponseStatusException.class, () -> service.incluirPiloto(incluir(1L)));

        assertEquals(400, erro.getStatusCode().value());
        verify(pilotoRepository, never()).save(any());
    }

    @Test
    void pilotoDuplicadoERecusado() {
        when(pilotoRepository.existsByUsuarioId(2L)).thenReturn(true);

        ResponseStatusException erro = assertThrows(ResponseStatusException.class, () -> service.incluirPiloto(incluir(2L)));

        assertEquals(409, erro.getStatusCode().value());
        verify(pilotoRepository, never()).save(any());
    }

    @Test
    void removerQuemNaoEPilotoDa404() {
        when(pilotoRepository.deleteByUsuarioId(3L)).thenReturn(0L);

        assertEquals(404, assertThrows(ResponseStatusException.class, () -> service.removerPiloto(3L)).getStatusCode().value());
    }

    @Test
    void contaDeTimeNaoAdministraAVenda() {
        logar(time);

        assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.alterarVenda(alterar(true)))
                .getStatusCode().value());
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.incluirPiloto(incluir(2L)))
                .getStatusCode().value());
        verify(parametroRepository, never()).save(any());
        verify(pilotoRepository, never()).save(any());
    }

    private void parametro(String valor) {
        ParametroSistema p = new ParametroSistema();
        p.setChave(LiberacaoVendaService.PAGAMENTO_VENDA_HABILITADA);
        p.setValor(valor);
        when(parametroRepository.findById(LiberacaoVendaService.PAGAMENTO_VENDA_HABILITADA)).thenReturn(Optional.of(p));
    }

    private void logar(Usuario u) {
        when(usuarioRepository.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u.getEmail(), null, List.of()));
    }

    private static AlterarVendaDTO alterar(boolean abrir) {
        AlterarVendaDTO dto = new AlterarVendaDTO();
        dto.setVendaHabilitada(abrir);
        return dto;
    }

    private static IncluirPilotoVendaDTO incluir(Long usuarioId) {
        IncluirPilotoVendaDTO dto = new IncluirPilotoVendaDTO();
        dto.setUsuarioId(usuarioId);
        return dto;
    }

    private static Usuario usuario(Long id, String email, Perfil perfil) {
        Usuario u = new Usuario();
        u.setId(id);
        u.setNome("Usuário " + id);
        u.setEmail(email);
        u.setPerfil(perfil);
        return u;
    }
}
