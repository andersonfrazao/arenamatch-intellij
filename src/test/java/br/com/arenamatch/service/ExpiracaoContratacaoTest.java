package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento;
import br.com.arenamatch.repository.AjustePagamentoRepository;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.CobrancaRepository;
import br.com.arenamatch.repository.PagamentoRepository;
import br.com.arenamatch.repository.PedidoCancelamentoRepository;
import br.com.arenamatch.repository.PlanoOfertaRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

/** ARENA-123: contratação recusada pelo gateway não deixa cobrança ABERTA; checkout abandonado deixa. */
class ExpiracaoContratacaoTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final LocalDateTime AGORA = LocalDateTime.of(2027, 3, 10, 14, 0);

    private CobrancaRepository cobrancaRepository;
    private ProcessamentoPagamentoService service;
    private Assinatura assinatura;
    private Cobranca cobranca;

    @BeforeEach
    void setUp() {
        AssinaturaRepository assinaturaRepository = mock(AssinaturaRepository.class);
        cobrancaRepository = mock(CobrancaRepository.class);
        service = new ProcessamentoPagamentoService(mock(GatewayPagamento.class), assinaturaRepository, cobrancaRepository,
                mock(PagamentoRepository.class), mock(AjustePagamentoRepository.class), mock(PedidoCancelamentoRepository.class),
                mock(PlanoOfertaRepository.class), mock(UsuarioRepository.class), mock(ConcessaoAcessoService.class),
                mock(HistoricoAssinaturaService.class), mock(OperacaoPendenteService.class), mock(NotaFiscalService.class),
                mock(ParametroSistemaService.class), mock(TransactionTemplate.class),
                Clock.fixed(AGORA.atZone(ZONA).toInstant(), ZONA));

        assinatura = new Assinatura();
        assinatura.setId(50L);
        assinatura.setUsuarioId(7L);
        assinatura.setEstado(EstadoAssinatura.PENDENTE);
        cobranca = new Cobranca();
        cobranca.setId(60L);
        cobranca.setSequencia(1);
        cobranca.setEstado(EstadoCobranca.ABERTA);
        cobranca.setCheckoutUrl("pagamento-pix.xhtml?ref=x");
        cobranca.setCheckoutExpiraEm(AGORA.plusHours(24));
        when(assinaturaRepository.save(any(Assinatura.class))).thenAnswer(inv -> inv.getArgument(0));
        when(cobrancaRepository.save(any(Cobranca.class))).thenAnswer(inv -> inv.getArgument(0));
        when(cobrancaRepository.findByAssinaturaIdOrderBySequenciaAsc(50L)).thenAnswer(inv -> List.of(cobranca));
        when(cobrancaRepository.findByAssinaturaIdAndEstadoOrderBySequenciaAsc(50L, EstadoCobranca.ABERTA))
                .thenAnswer(inv -> cobranca.getEstado() == EstadoCobranca.ABERTA ? List.of(cobranca) : List.of());
        when(cobrancaRepository.findById(60L)).thenAnswer(inv -> Optional.of(cobranca));
    }

    @Test
    void checkoutAbandonadoMantemCobrancaAbertaParaPagamentoTardio() {
        service.expirar(assinatura, OrigemHistorico.JOB);

        assertEquals(EstadoAssinatura.EXPIRADA, assinatura.getEstado());
        assertEquals(EstadoCobranca.ABERTA, cobranca.getEstado());
        assertNull(cobranca.getCheckoutUrl());
    }

    @Test
    void recusaDoGatewayCancelaACobranca() {
        service.expirarRecusado(assinatura, OrigemHistorico.USUARIO);

        assertEquals(EstadoAssinatura.EXPIRADA, assinatura.getEstado());
        assertEquals(EstadoCobranca.CANCELADA, cobranca.getEstado());
        assertNull(cobranca.getCheckoutUrl());
        assertNull(cobranca.getCheckoutExpiraEm());
    }
}
