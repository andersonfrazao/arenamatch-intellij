package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import br.com.arenamatch.repository.UsuarioRepository;

@ExtendWith(MockitoExtension.class)
class AssinaturaServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    private AssinaturaService assinaturaService;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        assinaturaService = new AssinaturaService(usuarioRepository);
    }

    @Test
    void deveConverterTrialExpiradoParaBasico() {
        Usuario usuario = new Usuario();
        usuario.setPlanoAssinatura(PlanoAssinatura.TRIAL);
        usuario.setStatusPagamento(StatusPagamento.TRIAL);
        usuario.setDataExpiracao(LocalDateTime.now().minusMinutes(1));

        when(usuarioRepository.save(usuario)).thenReturn(usuario);

        Usuario atualizado = assinaturaService.atualizarTrialExpirado(usuario);

        assertSame(usuario, atualizado);
        assertEquals(PlanoAssinatura.BASICO, atualizado.getPlanoAssinatura());
        assertEquals(StatusPagamento.EXPIRADO, atualizado.getStatusPagamento());
        verify(usuarioRepository).save(usuario);
    }

    @Test
    void planoPagoSoDaAcessoComDataFutura() {
        Usuario usuario = new Usuario();
        usuario.setPlanoAssinatura(PlanoAssinatura.PRO);
        usuario.setStatusPagamento(StatusPagamento.PAGO);
        assertFalse(assinaturaService.temAcessoCompleto(usuario));

        usuario.setDataExpiracao(LocalDateTime.now().plusDays(1));
        assertTrue(assinaturaService.temAcessoCompleto(usuario));

        usuario.setStatusPagamento(StatusPagamento.ATRASADO);
        assertTrue(assinaturaService.temAcessoCompleto(usuario));
    }
}
