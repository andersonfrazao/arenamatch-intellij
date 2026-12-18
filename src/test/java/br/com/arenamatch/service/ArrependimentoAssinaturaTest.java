package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.entity.Pagamento;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.enums.EstadoPagamento;
import br.com.arenamatch.enums.OrigemAssinatura;
import br.com.arenamatch.enums.TipoPedidoCancelamento;
import br.com.arenamatch.repository.AjustePagamentoRepository;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.CobrancaRepository;
import br.com.arenamatch.repository.PagamentoRepository;
import br.com.arenamatch.repository.PedidoCancelamentoRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ARENA-116: desistência em 7 dias, só na primeira contratação, uma vez a cada 12 meses. */
class ArrependimentoAssinaturaTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final LocalDateTime APROVADO = LocalDateTime.of(2027, 5, 1, 10, 0);

    private CobrancaRepository cobrancas;
    private PagamentoRepository pagamentos;
    private AjustePagamentoRepository ajustes;
    private PedidoCancelamentoRepository pedidos;
    private ParametroSistemaService parametros;

    private Assinatura assinatura;
    private Cobranca primeira;
    private Pagamento pagamento;
    private final List<Cobranca> todas = new ArrayList<>();

    @BeforeEach
    void preparar() {
        cobrancas = mock(CobrancaRepository.class);
        pagamentos = mock(PagamentoRepository.class);
        ajustes = mock(AjustePagamentoRepository.class);
        pedidos = mock(PedidoCancelamentoRepository.class);
        parametros = mock(ParametroSistemaService.class);
        when(parametros.buscarDiasArrependimento()).thenReturn(7);
        when(parametros.buscarMesesIntervaloArrependimento()).thenReturn(12);

        assinatura = new Assinatura();
        assinatura.setId(1L);
        assinatura.setUsuarioId(9L);
        assinatura.setEstado(EstadoAssinatura.ATIVA);
        assinatura.setOrigem(OrigemAssinatura.NOVA);

        primeira = new Cobranca();
        primeira.setId(10L);
        primeira.setSequencia(1);
        primeira.setEstado(EstadoCobranca.QUITADA);
        todas.add(primeira);

        pagamento = new Pagamento();
        pagamento.setId(100L);
        pagamento.setValor(new BigDecimal("19.90"));
        pagamento.setAprovadoEm(APROVADO);

        when(cobrancas.findByAssinaturaIdAndSequencia(1L, 1)).thenReturn(Optional.of(primeira));
        when(cobrancas.findByAssinaturaIdOrderBySequenciaAsc(1L)).thenAnswer(i -> List.copyOf(todas));
        when(pagamentos.findFirstByCobrancaIdAndEstadoAndDivergenciaIsNullOrderByIdAsc(10L, EstadoPagamento.APROVADO))
                .thenReturn(Optional.of(pagamento));
        when(ajustes.somarDevolucoes(anyLong())).thenReturn(BigDecimal.ZERO);
        when(pedidos.existsByUsuarioIdAndTipoAndEstadoInAndRecebidoEmAfter(eq(9L), eq(TipoPedidoCancelamento.ARREPENDIMENTO),
                any(), any())).thenReturn(false);
    }

    @Test
    void elegivelAteOFimDoSetimoDia() {
        var r = service(LocalDateTime.of(2027, 5, 8, 23, 59, 59)).avaliarArrependimento(assinatura);

        assertTrue(r.elegivel());
        assertEquals(LocalDateTime.of(2027, 5, 9, 0, 0), r.prazo());
    }

    @Test
    void foraDoPrazoNoOitavoDia() {
        assertFalse(service(LocalDateTime.of(2027, 5, 9, 0, 0)).avaliarArrependimento(assinatura).elegivel());
    }

    @Test
    void valeTambemDepoisDeCancelarDentroDoPrazo() {
        assinatura.setEstado(EstadoAssinatura.CANCELAMENTO_AGENDADO);

        assertTrue(service(APROVADO.plusDays(2)).avaliarArrependimento(assinatura).elegivel());
    }

    @Test
    void reativacaoNaoTemArrependimento() {
        assinatura.setOrigem(OrigemAssinatura.REATIVACAO);

        assertFalse(service(APROVADO.plusDays(1)).avaliarArrependimento(assinatura).elegivel());
    }

    @Test
    void primeiroPagamentoNaoConfirmado() {
        primeira.setEstado(EstadoCobranca.ABERTA);

        assertFalse(service(APROVADO.plusDays(1)).avaliarArrependimento(assinatura).elegivel());
    }

    @Test
    void depoisDaRenovacaoNaoTemArrependimento() {
        Cobranca segunda = new Cobranca();
        segunda.setSequencia(2);
        segunda.setEstado(EstadoCobranca.QUITADA);
        todas.add(segunda);

        assertFalse(service(APROVADO.plusDays(1)).avaliarArrependimento(assinatura).elegivel());
    }

    @Test
    void jaDevolvidoOuUsadoNosUltimos12Meses() {
        when(ajustes.somarDevolucoes(100L)).thenReturn(new BigDecimal("19.90"));
        assertFalse(service(APROVADO.plusDays(1)).avaliarArrependimento(assinatura).elegivel());

        when(ajustes.somarDevolucoes(100L)).thenReturn(BigDecimal.ZERO);
        when(pedidos.existsByUsuarioIdAndTipoAndEstadoInAndRecebidoEmAfter(eq(9L), eq(TipoPedidoCancelamento.ARREPENDIMENTO),
                any(), any())).thenReturn(true);
        var r = service(APROVADO.plusDays(1)).avaliarArrependimento(assinatura);
        assertFalse(r.elegivel());
        assertEquals("O direito de arrependimento já foi usado nos últimos 12 meses.", r.motivo());
    }

    @Test
    void assinaturaEncerradaOuInexistente() {
        assinatura.setEstado(EstadoAssinatura.ENCERRADA);
        CancelamentoAssinaturaService s = service(APROVADO.plusDays(1));

        assertFalse(s.avaliarArrependimento(assinatura).elegivel());
        assertFalse(s.avaliarArrependimento(null).elegivel());
    }

    private CancelamentoAssinaturaService service(LocalDateTime agora) {
        Clock clock = Clock.fixed(agora.atZone(ZONA).toInstant(), ZONA);
        return new CancelamentoAssinaturaService(mock(AssinaturaRepository.class), cobrancas, pagamentos, ajustes, pedidos,
                mock(UsuarioAutenticadoService.class), mock(ProcessamentoPagamentoService.class),
                mock(ConcessaoAcessoService.class), mock(HistoricoAssinaturaService.class),
                mock(OperacaoPendenteService.class), parametros, clock);
    }
}
