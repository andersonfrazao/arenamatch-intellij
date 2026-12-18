package br.com.arenamatch.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import br.com.arenamatch.dto.UsuarioDTO;
import br.com.arenamatch.enums.Perfil;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/** ARENA-121: a conta ADMIN só abre o painel administrativo; a conta de time não abre o painel. */
class FiltroPerfilAdminTest {
    private final FiltroAutenticacao filtro = new FiltroAutenticacao();

    @Test void adminQueAbrePaginaDeTimeVoltaParaOPainel() throws Exception {
        for (String pagina : new String[]{"/minha-agenda.xhtml", "/busca-time.xhtml", "/chat.xhtml", "/ranking.xhtml",
                "/dashboard.xhtml", "/cadastro.xhtml", "/registrar-jogo.xhtml", "/gestao-time.xhtml", "/vinculos.xhtml"}) {
            Resultado r = executar(Perfil.ADMIN, pagina, false);
            verify(r.chain, never()).doFilter(r.request, r.response);
            assertEquals("/arena/admin.xhtml", r.response.getRedirectedUrl(), pagina);
        }
    }

    @Test void adminEmAjaxRecebeRedirecionamentoDoJsf() throws Exception {
        Resultado r = executar(Perfil.ADMIN, "/minha-agenda.xhtml", true);
        verify(r.chain, never()).doFilter(r.request, r.response);
        assertTrue(r.response.getContentAsString().contains("<redirect url=\"/arena/admin.xhtml\">"));
    }

    @Test void adminAbreOPainelELinksLivres() throws Exception {
        for (String pagina : new String[]{"/admin.xhtml", "/login.xhtml", "/privacidade.xhtml", "/index.xhtml", "/planos.xhtml",
                "/jakarta.faces.resource/layout.css.xhtml", "/jakarta.faces.resource/core.js.xhtml"}) {
            Resultado r = executar(Perfil.ADMIN, pagina, false);
            verify(r.chain).doFilter(r.request, r.response);
            assertNull(r.response.getRedirectedUrl(), pagina);
        }
    }

    @Test void timeNaoAbreOPainelMasAbreAsPaginasDeTime() throws Exception {
        Resultado admin = executar(Perfil.REPRESENTANTE, "/admin.xhtml", false);
        verify(admin.chain, never()).doFilter(admin.request, admin.response);
        assertEquals("/arena/minha-agenda.xhtml", admin.response.getRedirectedUrl());

        Resultado agenda = executar(Perfil.REPRESENTANTE, "/minha-agenda.xhtml", false);
        verify(agenda.chain).doFilter(agenda.request, agenda.response);
        assertNull(agenda.response.getRedirectedUrl());
    }

    private Resultado executar(Perfil perfil, String pagina, boolean ajax) throws Exception {
        UsuarioDTO usuario = new UsuarioDTO();
        usuario.setPerfil(perfil);
        MockHttpSession sessao = new MockHttpSession();
        sessao.setAttribute("usuarioAutenticado", true);
        sessao.setAttribute("usuarioLogado", usuario);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/arena" + pagina);
        request.setContextPath("/arena");
        request.setSession(sessao);
        if (ajax) {
            request.addHeader("Faces-Request", "partial/ajax");
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        filtro.doFilter(request, response, chain);
        return new Resultado(request, response, chain);
    }

    private record Resultado(MockHttpServletRequest request, MockHttpServletResponse response, FilterChain chain) {}
}
