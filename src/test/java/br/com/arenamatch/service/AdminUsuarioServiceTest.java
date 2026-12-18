package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.arenamatch.dto.AdminUsuarioEdicaoDTO;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.Perfil;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import br.com.arenamatch.enums.StatusUsuario;
import br.com.arenamatch.repository.UsuarioRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

/** ARENA-121: o perfil não muda pela tela administrativa. */
class AdminUsuarioServiceTest {

    private final UsuarioRepository usuarioRepository = mock(UsuarioRepository.class);
    private final AdminUsuarioService service = new AdminUsuarioService(usuarioRepository, new AdminUsuarioMapper());

    private Usuario time;

    @BeforeEach
    void configurar() {
        Usuario admin = usuario(1L, "admin@arena.com", Perfil.ADMIN);
        time = usuario(2L, "time@arena.com", Perfil.REPRESENTANTE);
        when(usuarioRepository.findByEmail("admin@arena.com")).thenReturn(Optional.of(admin));
        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(time));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin@arena.com", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    @AfterEach
    void limpar() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void recusaPromoverUmTimeAAdministrador() {
        AdminUsuarioEdicaoDTO dto = edicao(Perfil.ADMIN);

        ResponseStatusException erro = assertThrows(ResponseStatusException.class, () -> service.atualizarUsuario(dto));

        assertEquals(400, erro.getStatusCode().value());
        assertEquals(Perfil.REPRESENTANTE, time.getPerfil());
        verify(usuarioRepository, never()).save(any(Usuario.class));
    }

    @Test
    void salvaOsDemaisCamposMantendoOPerfil() {
        AdminUsuarioEdicaoDTO salvo = service.atualizarUsuario(edicao(Perfil.REPRESENTANTE));

        assertEquals(Perfil.REPRESENTANTE, salvo.getPerfil());
        assertEquals(StatusUsuario.INATIVO, time.getStatusUsuario());
        assertEquals(PlanoAssinatura.TRIAL, time.getPlanoAssinatura());
    }

    @Test
    void recusaAlterarPlanoPelaTelaAdministrativa() {
        AdminUsuarioEdicaoDTO dto = edicao(Perfil.REPRESENTANTE);
        dto.setPlanoAssinatura(PlanoAssinatura.PRO);
        dto.setStatusPagamento(StatusPagamento.PAGO);

        ResponseStatusException erro = assertThrows(ResponseStatusException.class, () -> service.atualizarUsuario(dto));

        assertEquals(400, erro.getStatusCode().value());
        assertEquals(PlanoAssinatura.TRIAL, time.getPlanoAssinatura());
        verify(usuarioRepository, never()).save(any(Usuario.class));
    }

    @Test
    void recusaAlterarDataDeExpiracao() {
        AdminUsuarioEdicaoDTO dto = edicao(Perfil.REPRESENTANTE);
        dto.setDataExpiracao("31/12/2099 23:59");

        ResponseStatusException erro = assertThrows(ResponseStatusException.class, () -> service.atualizarUsuario(dto));

        assertEquals(400, erro.getStatusCode().value());
    }

    @Test
    void perfilAusenteNaoAlteraOPerfil() {
        service.atualizarUsuario(edicao(null));

        assertEquals(Perfil.REPRESENTANTE, time.getPerfil());
    }

    private static Usuario usuario(Long id, String email, Perfil perfil) {
        Usuario usuario = new Usuario();
        usuario.setId(id);
        usuario.setNome("Usuario " + id);
        usuario.setEmail(email);
        usuario.setPerfil(perfil);
        usuario.setStatusUsuario(StatusUsuario.ATIVO);
        usuario.setPlanoAssinatura(PlanoAssinatura.TRIAL);
        usuario.setStatusPagamento(StatusPagamento.TRIAL);
        return usuario;
    }

    private static AdminUsuarioEdicaoDTO edicao(Perfil perfil) {
        AdminUsuarioEdicaoDTO dto = new AdminUsuarioEdicaoDTO();
        dto.setId(2L);
        dto.setPerfil(perfil);
        dto.setStatusUsuario(StatusUsuario.INATIVO);
        dto.setPlanoAssinatura(PlanoAssinatura.TRIAL);
        dto.setStatusPagamento(StatusPagamento.TRIAL);
        return dto;
    }
}
