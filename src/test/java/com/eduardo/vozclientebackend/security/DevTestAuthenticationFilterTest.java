package com.eduardo.vozclientebackend.security;

import jakarta.servlet.FilterChain;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Pruebas del filtro de identidad fija que solo se usa con el perfil dev-test. */
class DevTestAuthenticationFilterTest {

    @Test
    void duranteLaCadenaHayUnAdministradorConTodosLosPermisosYAlTerminarSeLimpia() throws Exception {
        AtomicReference<Authentication> vista = new AtomicReference<>();
        FilterChain cadena = (req, res) -> vista.set(SecurityContextHolder.getContext().getAuthentication());

        new DevTestAuthenticationFilter().doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), cadena);

        assertThat(vista.get()).isNotNull();
        assertThat(vista.get().getAuthorities()).extracting(Object::toString)
            .contains("ROLE_ADMINISTRADOR").containsAll(PermisosPorRol.todos());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void siLaCadenaFallaIgualLimpiaElContexto() {
        FilterChain cadena = (req, res) -> {
            throw new IllegalStateException("falla");
        };

        try {
            new DevTestAuthenticationFilter().doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), cadena);
        } catch (Exception esperada) {
            assertThat(esperada).isInstanceOf(IllegalStateException.class);
        }

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
