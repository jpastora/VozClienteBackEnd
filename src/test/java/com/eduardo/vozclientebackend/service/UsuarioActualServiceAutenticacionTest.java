package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.repository.EmpresaRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Cómo se identifica la cuenta con sesión: por id de cuenta, por sub de Google o con error 401. */
class UsuarioActualServiceAutenticacionTest {

    private CuentaRepository cuentaRepository;
    private UsuarioActualService servicio;

    @BeforeEach
    void preparar() {
        cuentaRepository = mock(CuentaRepository.class);
        servicio = new UsuarioActualService(cuentaRepository, mock(EmpresaRepository.class));
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private static void autenticar(Object principal) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, "n/a", AuthorityUtils.createAuthorityList("ROLE_X")));
    }

    private static DefaultOAuth2User oauth(Map<String, Object> atributos, String clave) {
        return new DefaultOAuth2User(AuthorityUtils.createAuthorityList("ROLE_X"), atributos, clave);
    }

    private static void esperar401(Runnable r) {
        assertThatThrownBy(r::run).isInstanceOfSatisfying(ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void sinAutenticacionResponde401() {
        esperar401(servicio::obtenerCuentaActual);
    }

    @Test
    void conUnaAutenticacionNoConfirmadaResponde401() {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("x", "y"));
        SecurityContextHolder.getContext().getAuthentication().setAuthenticated(false);

        esperar401(servicio::obtenerCuentaActual);
    }

    @Test
    void conUnUsuarioAnonimoResponde401() {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
            "clave", "anonimo", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

        esperar401(servicio::obtenerCuentaActual);
    }

    @Test
    void conIdDeCuentaBuscaPorId() {
        Cuenta c = new Cuenta();
        c.setId(7L);
        when(cuentaRepository.findById(7L)).thenReturn(Optional.of(c));
        autenticar(oauth(Map.of("cuentaId", 7L), "cuentaId"));

        assertThat(servicio.obtenerCuentaActual()).isSameAs(c);
    }

    @Test
    void conIdDeCuentaQueYaNoExisteResponde401() {
        when(cuentaRepository.findById(7L)).thenReturn(Optional.empty());
        autenticar(oauth(Map.of("cuentaId", 7L), "cuentaId"));

        esperar401(servicio::obtenerCuentaActual);
    }

    @Test
    void conSubDeGoogleBuscaPorEseSub() {
        Cuenta c = new Cuenta();
        c.setId(8L);
        when(cuentaRepository.findByGoogleSub("sub-1")).thenReturn(Optional.of(c));
        autenticar(oauth(Map.of("sub", "sub-1"), "sub"));

        assertThat(servicio.obtenerCuentaActual()).isSameAs(c);
    }

    @Test
    void conSubSinCuentaRegistradaResponde401() {
        when(cuentaRepository.findByGoogleSub("sub-9")).thenReturn(Optional.empty());
        autenticar(oauth(Map.of("sub", "sub-9"), "sub"));

        esperar401(servicio::obtenerCuentaActual);
    }

    @Test
    void sinIdNiSubResponde401() {
        autenticar(oauth(Map.of("otro", "valor"), "otro"));

        esperar401(servicio::obtenerCuentaActual);
    }

    @Test
    void conUnPrincipalQueNoEsOAuth2Responde401() {
        autenticar("usuario-simple");

        esperar401(servicio::obtenerCuentaActual);
    }
}
