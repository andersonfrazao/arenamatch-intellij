package br.com.arenamatch.config;

import br.com.arenamatch.controller.AdminController;
import br.com.arenamatch.controller.AdminLiberacaoVendaController;
import br.com.arenamatch.controller.PartidaController;
import br.com.arenamatch.service.*;
import jakarta.servlet.Filter;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** ARENA-121: a conta ADMIN só administra e a conta de time só joga. */
class PerfilAcessoSecurityTest {
    private static final String TOKEN_ADMIN = "token-admin";
    private static final String TOKEN_TIME = "token-time";

    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;

    @BeforeEach void configurar() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(Configuracao.class);
        context.refresh();
        JwtService jwt = context.getBean(JwtService.class);
        when(jwt.validarToken(TOKEN_ADMIN)).thenReturn(Map.of("sub", "admin@arena.com", "perfil", "ADMIN"));
        when(jwt.validarToken(TOKEN_TIME)).thenReturn(Map.of("sub", "time@arena.com", "perfil", "REPRESENTANTE"));
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    @AfterEach void fechar() { context.close(); }

    @Test void adminNaoUsaEndpointsDeTime() throws Exception {
        mvc.perform(post("/api/partidas/desafiar").header("Authorization", "Bearer " + TOKEN_ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/partidas/7/aceitar").header("Authorization", "Bearer " + TOKEN_ADMIN))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/notificacoes/time/7").header("Authorization", "Bearer " + TOKEN_ADMIN))
                .andExpect(status().isForbidden());
        verifyNoInteractions(context.getBean(PartidaService.class));
    }

    @Test void adminUsaAAdministracao() throws Exception {
        mvc.perform(get("/api/admin/parametros").header("Authorization", "Bearer " + TOKEN_ADMIN))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/assinaturas/venda").header("Authorization", "Bearer " + TOKEN_ADMIN))
                .andExpect(status().isOk());
    }

    @Test void timeNaoUsaAAdministracao() throws Exception {
        mvc.perform(get("/api/admin/parametros").header("Authorization", "Bearer " + TOKEN_TIME))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/usuarios/2").header("Authorization", "Bearer " + TOKEN_TIME)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        // ARENA-119: abrir a venda e mexer nos pilotos é só do admin.
        mvc.perform(get("/api/admin/assinaturas/venda").header("Authorization", "Bearer " + TOKEN_TIME))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/assinaturas/venda").header("Authorization", "Bearer " + TOKEN_TIME)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"vendaHabilitada\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/assinaturas/venda/pilotos").header("Authorization", "Bearer " + TOKEN_TIME)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"usuarioId\":2}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/assinaturas/venda/pilotos/2").header("Authorization", "Bearer " + TOKEN_TIME))
                .andExpect(status().isForbidden());
        verifyNoInteractions(context.getBean(AdminUsuarioService.class));
        verifyNoInteractions(context.getBean(LiberacaoVendaService.class));
    }

    @Test void timeContinuaUsandoEndpointsDeTime() throws Exception {
        mvc.perform(post("/api/partidas/desafiar").header("Authorization", "Bearer " + TOKEN_TIME)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
    }

    @Test void semTokenContinuaNaoAutorizado() throws Exception {
        mvc.perform(get("/api/admin/parametros")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/partidas/desafiar").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Configuration @EnableWebMvc
    @Import({SecurityConfig.class, JwtAuthenticationFilter.class, PartidaController.class, AdminController.class,
            AdminLiberacaoVendaController.class})
    static class Configuracao {
        @Bean JwtService jwtService() { return mock(JwtService.class); }
        @Bean PartidaService partidaService() { return mock(PartidaService.class); }
        @Bean AdminUsuarioService adminUsuarioService() { return mock(AdminUsuarioService.class); }
        @Bean AdminParametroSistemaService adminParametroSistemaService() { return mock(AdminParametroSistemaService.class); }
        @Bean LiberacaoVendaService liberacaoVendaService() { return mock(LiberacaoVendaService.class); }
    }
}
