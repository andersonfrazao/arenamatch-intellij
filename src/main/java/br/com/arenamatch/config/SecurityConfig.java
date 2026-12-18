package br.com.arenamatch.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/",
                    "/*.xhtml",
                    "/css/**",
                    "/jakarta.faces.resource/**",
                    "/javax.faces.resource/**",
                    "/ws-arenamatch/**",
                    "/api/autenticacao/login",
                    "/api/autenticacao/recuperar-senha/**",
                    "/api/autenticacao/ativacao/**",
                    "/api/autenticacao/admin/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html",
                    "/v3/api-docs/**"
                ).permitAll()
                .requestMatchers(HttpMethod.POST,
                    "/api/cadastro",
                    "/api/cadastro/validacoes/responsavel",
                    "/api/cadastro/validacoes/time",
                    "/api/cadastro/validacoes/finalizacao",
                    "/api/cadastro/disponibilidades",
                    "/api/cadastro/escudo",
                    // ARENA-113: webhook do Mercado Pago (validado por assinatura HMAC no Service).
                    "/api/pagamentos/webhooks/mercadopago"
                ).permitAll()
                .requestMatchers(HttpMethod.GET,
                    "/api/cadastro/endereco/cep",
                    "/api/cadastro/endereco/coordenadas",
                    // ARENA-115: preços da página de planos.
                    "/api/assinaturas/ofertas"
                ).permitAll()
                // ARENA-121: a conta ADMIN só administra e a conta de time só joga.
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/**").hasRole("REPRESENTANTE")
                .anyRequest().permitAll()
            )
            .exceptionHandling(exception -> exception
                .authenticationEntryPoint((request, response, authException) ->
                    response.sendError(HttpStatus.UNAUTHORIZED.value(), "Token JWT ausente ou invalido."))
            )
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
