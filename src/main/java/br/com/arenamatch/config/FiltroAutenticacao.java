package br.com.arenamatch.config;

import br.com.arenamatch.dto.UsuarioDTO;
import br.com.arenamatch.enums.Perfil;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class FiltroAutenticacao implements Filter {

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse res = (HttpServletResponse) response;
        HttpSession session = req.getSession(false);

        String path = req.getContextPath();
        String url = req.getRequestURI();

        if (url.contains("/api/")) {
            chain.doFilter(request, response);
            return;
        }

        // 1. LIBERAÇÃO TOTAL DE RECURSOS (Imprescindível para a Agenda carregar)
        boolean isResource = url.contains("jakarta.faces.resource") || url.contains("javax.faces.resource") ||
                             url.matches(".*(css|js|jpg|png|gif|woff|woff2|ttf|svg|eot).*");

        // 2. PÁGINAS PÚBLICAS (Login e Cadastro precisam estar escancarados)
        // Usamos o final da URL para evitar falsos positivos
        boolean isLoginPage = url.endsWith("login.xhtml") || url.equals(path + "/");
        boolean isInstitutionalPage = url.equals(path + "/index.xhtml") || url.equals(path + "/como-funciona.xhtml")
                || url.equals(path + "/encontrar-times-futebol-amador.xhtml") || url.equals(path + "/planos.xhtml");
        boolean isSearchResource = url.equals(path + "/robots.txt") || url.equals(path + "/sitemap.xml");
        
        // MÁGICA AQUI: Libera as rotas de API para o seu AuthClient (Feign) conseguir conversar com o backend!
        // Se a sua API tiver um prefixo diferente (ex: /v1/ ou /rest/), adicione aqui.
        boolean isApiInterna = url.contains("/auth/") || url.endsWith("/login");
        
        boolean isPublicPage = isLoginPage || url.contains("cadastro") || url.contains("privacidade") || url.contains("ativar-conta") || url.contains("/ws-arenamatch") 
                || isApiInterna || url.contains("senha") || url.contains("recuperar");
        // 3. VERIFICAÇÃO DE SESSÃO
        boolean isLogado = (session != null && session.getAttribute("usuarioAutenticado") != null);
        // ARENA-110/119: o painel tem mais de uma página (admin, admin-assinaturas, admin-notas-fiscais).
        boolean isAdminPage = url.matches(".*/admin(-[a-z-]+)?\\.xhtml$");
        boolean isUsuarioAdmin = isUsuarioAdmin(session);

        if (isAdminPage && !isUsuarioAdmin) {
            redirecionar(req, res, path + "/minha-agenda.xhtml");
            return;
        }

        // ARENA-121: a conta ADMIN só administra. Fora do painel, só login, páginas
        // institucionais e privacidade; agenda, busca, chat, cadastro etc. voltam para o painel.
        boolean isPaginaLivreParaAdmin = isAdminPage || isLoginPage || isInstitutionalPage || url.contains("privacidade");
        // Recursos do JSF (CSS/JS) também terminam em .xhtml (jakarta.faces.resource/...css.xhtml).
        if (isUsuarioAdmin && url.endsWith(".xhtml") && !isResource && !isPaginaLivreParaAdmin) {
            redirecionar(req, res, path + "/admin.xhtml");
            return;
        }

        if (isLogado || isPublicPage || isInstitutionalPage || isSearchResource || isResource) {
            // Se estiver logado ou for página pública/recurso, segue o jogo!
            chain.doFilter(request, response);
        } else {
            redirecionar(req, res, path + "/login.xhtml");
        }
    }

    /** Redireciona; numa requisição AJAX do JSF, responde o XML que o PrimeFaces entende. */
    private void redirecionar(HttpServletRequest req, HttpServletResponse res, String destino) throws IOException {
        if ("partial/ajax".equals(req.getHeader("Faces-Request"))) {
            res.setContentType("text/xml");
            res.getWriter().printf("<?xml version=\"1.0\" encoding=\"UTF-8\"?><partial-response><redirect url=\"%s\"></redirect></partial-response>", destino);
        } else {
            res.sendRedirect(destino);
        }
    }

    private boolean isUsuarioAdmin(HttpSession session) {
        if (session == null) {
            return false;
        }

        Object usuario = session.getAttribute("usuarioLogado");
        return usuario instanceof UsuarioDTO dto && Perfil.ADMIN.equals(dto.getPerfil());
    }
}
