package br.com.arenamatch.service;

import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.Perfil;
import br.com.arenamatch.repository.UsuarioRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Identidade vinda do JWT: o backend nunca confia em id de usuário enviado pelo cliente (ARENA-112). */
@Service
public class UsuarioAutenticadoService {

    private final UsuarioRepository usuarioRepository;

    public UsuarioAutenticadoService(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    public Usuario exigirUsuario() {
        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();
        String email = autenticacao != null && autenticacao.getPrincipal() != null
                ? String.valueOf(autenticacao.getPrincipal()) : null;
        return usuarioRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuário autenticado não encontrado."));
    }

    /** E-mail do JWT, ou null quando a requisição é anônima (rotas públicas). */
    public String emailOpcional() {
        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacao == null || autenticacao.getPrincipal() == null || "anonymousUser".equals(autenticacao.getPrincipal())) {
            return null;
        }
        return String.valueOf(autenticacao.getPrincipal());
    }

    public Usuario exigirAdmin() {
        Usuario usuario = exigirUsuario();
        if (usuario.getPerfil() != Perfil.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Acesso não autorizado.");
        }
        return usuario;
    }
}
