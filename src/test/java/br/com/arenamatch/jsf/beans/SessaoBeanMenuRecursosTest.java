package br.com.arenamatch.jsf.beans;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import br.com.arenamatch.dto.UsuarioDTO;
import br.com.arenamatch.enums.Perfil;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;

/** Etiquetas do menu em hierarquia (ARENA-105): Recursos PRO e Recursos PREMIUM. */
class SessaoBeanMenuRecursosTest {

    @Test
    void proPagoMostraRecursosProAtivados() {
        SessaoBean sessao = sessao(PlanoAssinatura.PRO, StatusPagamento.PAGO, LocalDateTime.now().plusDays(30));

        assertEquals("ATIVADO", sessao.getEstadoRecursosPro());
        assertFalse(sessao.isPremiumAtivo());
    }

    @Test
    void premiumPagoAtivaProEPremium() {
        SessaoBean sessao = sessao(PlanoAssinatura.PREMIUM, StatusPagamento.PAGO, LocalDateTime.now().plusDays(30));

        assertEquals("ATIVADO", sessao.getEstadoRecursosPro());
        assertTrue(sessao.isPremiumAtivo());
    }

    @Test
    void trialEmVigorMostraEmTeste() {
        SessaoBean sessao = sessao(PlanoAssinatura.TRIAL, StatusPagamento.TRIAL, LocalDateTime.now().plusDays(10));

        assertEquals("EM_TESTE", sessao.getEstadoRecursosPro());
        assertFalse(sessao.isPremiumAtivo());
    }

    @Test
    void trialVencidoFicaBloqueado() {
        SessaoBean sessao = sessao(PlanoAssinatura.TRIAL, StatusPagamento.TRIAL, LocalDateTime.now().minusDays(1));

        assertEquals("BLOQUEADO", sessao.getEstadoRecursosPro());
    }

    @Test
    void basicoFicaBloqueado() {
        SessaoBean sessao = sessao(PlanoAssinatura.BASICO, StatusPagamento.PAGO, null);

        assertEquals("BLOQUEADO", sessao.getEstadoRecursosPro());
        assertFalse(sessao.isPremiumAtivo());
    }

    @Test
    void pagamentoPendenteBloqueiaProEPremium() {
        assertEquals("BLOQUEADO", sessao(PlanoAssinatura.PRO, StatusPagamento.PENDENTE, null).getEstadoRecursosPro());

        SessaoBean premium = sessao(PlanoAssinatura.PREMIUM, StatusPagamento.ATRASADO, null);
        assertEquals("BLOQUEADO", premium.getEstadoRecursosPro());
        assertFalse(premium.isPremiumAtivo());
    }

    @Test
    void adminNaoGanhaAcessoProPeloPerfil() {
        // ARENA-121: vale só o plano, como para qualquer usuário.
        SessaoBean sessao = sessao(PlanoAssinatura.BASICO, StatusPagamento.EXPIRADO, null);
        sessao.getUsuarioLogado().setPerfil(Perfil.ADMIN);

        assertEquals("BLOQUEADO", sessao.getEstadoRecursosPro());
        assertFalse(sessao.isAcessoCompleto());
        assertTrue(sessao.isAdmin());
    }

    @Test
    void semUsuarioFicaBloqueado() {
        SessaoBean sessao = new SessaoBean();

        assertEquals("BLOQUEADO", sessao.getEstadoRecursosPro());
        assertFalse(sessao.isPremiumAtivo());
    }

    private static SessaoBean sessao(PlanoAssinatura plano, StatusPagamento pagamento, LocalDateTime expiracao) {
        UsuarioDTO usuario = new UsuarioDTO();
        usuario.setPerfil(Perfil.REPRESENTANTE);
        usuario.setPlanoAssinatura(plano);
        usuario.setStatusPagamento(pagamento);
        usuario.setDataExpiracao(expiracao);
        SessaoBean sessao = new SessaoBean();
        sessao.setUsuarioLogado(usuario);
        return sessao;
    }
}
