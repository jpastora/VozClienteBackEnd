package com.eduardo.vozclientebackend.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** La cadena del perfil dev-test deja pasar todo y no exige CSRF. */
@SpringJUnitWebConfig(CadenaDevTestTest.Contexto.class)
@ActiveProfiles("dev-test")
class CadenaDevTestTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import(DevTestSecurityConfig.class)
    static class Contexto {
    }

    @Autowired
    private WebApplicationContext contexto;

    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
    }

    @Test
    void cualquierPeticionPasaLaSeguridadSinSesionNiCsrf() throws Exception {
        mvc.perform(get("/api/lo-que-sea"))
            .andExpect(r -> assertThat(r.getResponse().getStatus()).isNotIn(401, 403));
        mvc.perform(post("/api/lo-que-sea"))
            .andExpect(r -> assertThat(r.getResponse().getStatus()).isNotIn(401, 403));
    }
}
