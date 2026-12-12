package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.ConcessaoAcesso;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.OrigemConcessao;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.ConcessaoAcessoRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ARENA-112: a projeção em usuario sai só dos períodos de acesso [inicio, fim). */
class ConcessaoAcessoProjecaoTest {

    private static final Long USUARIO = 7L;
    private static final LocalDateTime AGORA = LocalDateTime.of(2027, 6, 15, 12, 0);

    private ConcessaoAcessoRepository concessoes;
    private AssinaturaRepository assinaturas;
    private UsuarioRepository usuarios;
    private ConcessaoAcessoService service;
    private final List<ConcessaoAcesso> lista = new ArrayList<>();

    @BeforeEach
    void preparar() {
        concessoes = mock(ConcessaoAcessoRepository.class);
        assinaturas = mock(AssinaturaRepository.class);
        usuarios = mock(UsuarioRepository.class);
        service = new ConcessaoAcessoService(concessoes, assinaturas, usuarios,
                mock(HistoricoAssinaturaService.class), Clock.systemDefaultZone());
        when(concessoes.findByUsuarioIdAndRevogadaEmIsNullOrderByInicioEmAsc(USUARIO))
                .thenAnswer(i -> lista.stream().filter(c -> c.getRevogadaEm() == null).toList());
        when(concessoes.findByUsuarioIdOrderByInicioEmDesc(USUARIO)).thenAnswer(i -> List.copyOf(lista));
        when(assinaturas.findFirstByUsuarioIdAndEstado(USUARIO, EstadoAssinatura.EM_ATRASO)).thenReturn(Optional.empty());
    }

    @Test
    void testeVigenteDaTrialAteOFim() {
        add(OrigemConcessao.TRIAL, PlanoAssinatura.PREMIUM, AGORA.minusDays(10), AGORA.plusDays(110));

        assertEquals(new ConcessaoAcessoService.Projecao(PlanoAssinatura.TRIAL, StatusPagamento.TRIAL, AGORA.plusDays(110)),
                service.calcular(USUARIO, AGORA));
    }

    @Test
    void pagamentoTemPrioridadeSobreOTeste() {
        add(OrigemConcessao.TRIAL, PlanoAssinatura.PREMIUM, AGORA.minusDays(10), AGORA.plusDays(110));
        add(OrigemConcessao.PAGAMENTO, PlanoAssinatura.PRO, AGORA.minusDays(1), AGORA.plusDays(29));

        var p = service.calcular(USUARIO, AGORA);

        assertEquals(PlanoAssinatura.PRO, p.plano());
        assertEquals(StatusPagamento.PAGO, p.status());
        assertEquals(AGORA.plusDays(29), p.dataExpiracao());
    }

    @Test
    void periodosPagosEncostadosViramUmFimContinuo() {
        add(OrigemConcessao.PAGAMENTO, PlanoAssinatura.PRO, AGORA.minusDays(20), AGORA.plusDays(10));
        add(OrigemConcessao.PAGAMENTO, PlanoAssinatura.PRO, AGORA.plusDays(10), AGORA.plusDays(40));
        // Um período futuro separado não entra no fim contínuo.
        add(OrigemConcessao.PAGAMENTO, PlanoAssinatura.PRO, AGORA.plusDays(50), AGORA.plusDays(80));

        assertEquals(AGORA.plusDays(40), service.calcular(USUARIO, AGORA).dataExpiracao());
    }

    @Test
    void fimEhExclusivo() {
        add(OrigemConcessao.PAGAMENTO, PlanoAssinatura.PRO, AGORA.minusDays(30), AGORA);

        var p = service.calcular(USUARIO, AGORA);

        assertEquals(PlanoAssinatura.BASICO, p.plano());
        assertEquals(StatusPagamento.CANCELADO, p.status());
        assertNull(p.dataExpiracao());
    }

    @Test
    void toleranciaMostraAtrasadoSoComAssinaturaEmAtraso() {
        add(OrigemConcessao.TOLERANCIA, PlanoAssinatura.PRO, AGORA.minusDays(1), AGORA.plusDays(3));
        assertEquals(StatusPagamento.PAGO, service.calcular(USUARIO, AGORA).status());

        when(assinaturas.findFirstByUsuarioIdAndEstado(USUARIO, EstadoAssinatura.EM_ATRASO))
                .thenReturn(Optional.of(new Assinatura()));
        var p = service.calcular(USUARIO, AGORA);
        assertEquals(StatusPagamento.ATRASADO, p.status());
        assertEquals(PlanoAssinatura.PRO, p.plano());
    }

    @Test
    void semPeriodoVigenteVoltaAoBasico() {
        assertEquals(StatusPagamento.EXPIRADO, service.calcular(USUARIO, AGORA).status());

        add(OrigemConcessao.TRIAL, PlanoAssinatura.PREMIUM, AGORA.minusDays(120), AGORA.minusDays(1));
        assertEquals(new ConcessaoAcessoService.Projecao(PlanoAssinatura.BASICO, StatusPagamento.EXPIRADO, null),
                service.calcular(USUARIO, AGORA));
    }

    @Test
    void periodoRevogadoNaoDaAcesso() {
        ConcessaoAcesso c = add(OrigemConcessao.PAGAMENTO, PlanoAssinatura.PRO, AGORA.minusDays(1), AGORA.plusDays(29));
        c.setRevogadaEm(AGORA.minusHours(1));

        assertEquals(PlanoAssinatura.BASICO, service.calcular(USUARIO, AGORA).plano());
    }

    @Test
    void premiumPagoPrevaleceSobrePro() {
        add(OrigemConcessao.PAGAMENTO, PlanoAssinatura.PRO, AGORA.minusDays(1), AGORA.plusDays(29));
        add(OrigemConcessao.PAGAMENTO, PlanoAssinatura.PREMIUM, AGORA.minusDays(1), AGORA.plusDays(29));

        assertEquals(PlanoAssinatura.PREMIUM, service.calcular(USUARIO, AGORA).plano());
    }

    @Test
    void recalculoNaoApagaTesteAntigoSemPeriodoRegistrado() {
        Usuario u = usuario(PlanoAssinatura.TRIAL, StatusPagamento.TRIAL, LocalDateTime.now().plusDays(60));

        assertSame(u, service.recalcularProjecao(u, OrigemHistorico.WEBHOOK));
        assertEquals(PlanoAssinatura.TRIAL, u.getPlanoAssinatura());
        verifyNoInteractions(usuarios);
    }

    @Test
    void testeAntigoVencidoVoltaAoBasico() {
        Usuario u = usuario(PlanoAssinatura.TRIAL, StatusPagamento.TRIAL, LocalDateTime.now().minusDays(1));
        when(usuarios.save(u)).thenReturn(u);

        service.recalcularProjecao(u, OrigemHistorico.JOB);

        assertEquals(PlanoAssinatura.BASICO, u.getPlanoAssinatura());
        assertEquals(StatusPagamento.EXPIRADO, u.getStatusPagamento());
    }

    @Test
    void comPeriodoRegistradoValeOCalculo() {
        Usuario u = usuario(PlanoAssinatura.TRIAL, StatusPagamento.TRIAL, LocalDateTime.now().plusDays(60));
        ConcessaoAcesso pago = add(OrigemConcessao.PAGAMENTO, PlanoAssinatura.PRO, LocalDateTime.now().minusDays(1),
                LocalDateTime.now().plusDays(29));
        pago.setRevogadaEm(LocalDateTime.now());
        when(usuarios.save(u)).thenReturn(u);

        service.recalcularProjecao(u, OrigemHistorico.USUARIO);

        assertEquals(PlanoAssinatura.BASICO, u.getPlanoAssinatura());
    }

    private Usuario usuario(PlanoAssinatura plano, StatusPagamento status, LocalDateTime expiracao) {
        Usuario u = new Usuario();
        u.setId(USUARIO);
        u.setPlanoAssinatura(plano);
        u.setStatusPagamento(status);
        u.setDataExpiracao(expiracao);
        return u;
    }

    private ConcessaoAcesso add(OrigemConcessao origem, PlanoAssinatura plano, LocalDateTime inicio, LocalDateTime fim) {
        ConcessaoAcesso c = new ConcessaoAcesso();
        c.setUsuarioId(USUARIO);
        c.setOrigem(origem);
        c.setPlano(plano);
        c.setInicioEm(inicio);
        c.setFimEm(fim);
        lista.add(c);
        return c;
    }
}
