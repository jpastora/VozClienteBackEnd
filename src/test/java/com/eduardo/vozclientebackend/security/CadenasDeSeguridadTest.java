package com.eduardo.vozclientebackend.security;

import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.service.RegistroGoogleService;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Levanta la cadena de filtros real de SecurityConfig (sin base de datos) y comprueba su comportamiento HTTP.
 * Si esta prueba diera problemas de entorno, se puede borrar sin afectar a las demás.
 */
@SpringJUnitWebConfig(CadenasDeSeguridadTest.Contexto.class)
class CadenasDeSeguridadTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import(SecurityConfig.class)
    static class Contexto {

        @Bean
        RegistroGoogleService registroGoogleService() {
            return mock(RegistroGoogleService.class);
        }

        @Bean
        JwtService jwtService() {
            return new JwtService("secreto-de-pruebas-con-mas-de-32-caracteres", 30);
        }

        @Bean
        CookieSesionService cookieSesionService() {
            return mock(CookieSesionService.class);
        }

        @Bean
        CuentaRepository cuentaRepository() {
            return mock(CuentaRepository.class);
        }

        @Bean
        ClientRegistrationRepository clientRegistrationRepository() {
            return new InMemoryClientRegistrationRepository(
                CommonOAuth2Provider.GOOGLE.getBuilder("google").clientId("id").clientSecret("secreto").build());
        }
    }

    @Autowired
    private WebApplicationContext contexto;

    @Autowired
    private CookieSesionService cookieSesionService;

    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
    }

    @Test
    void salirResponde204YBorraLaCookieDeSesion() throws Exception {
        mvc.perform(post(SecurityConfig.RUTA_SALIR))
            .andExpect(result -> assertThat(result.getResponse().getStatus())
                .isEqualTo(HttpServletResponse.SC_NO_CONTENT));

        verify(cookieSesionService).borrar(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void lasRutasPublicasNoPidenSesionNiToken() throws Exception {
        mvc.perform(post("/api/auth/ingresar"))
            .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403));
        mvc.perform(get("/actuator/health"))
            .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403));
        mvc.perform(get("/api/salas/token-1"))
            .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403));
    }

    @Test
    void elIngresoConGoogleRedirigeAlProveedor() throws Exception {
        mvc.perform(get("/oauth2/authorization/google"))
            .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(302));
    }
}
