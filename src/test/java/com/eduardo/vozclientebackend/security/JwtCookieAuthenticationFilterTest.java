package com.eduardo.vozclientebackend.security;

import com.eduardo.vozclientebackend.enums.EstadoCuenta;
import com.eduardo.vozclientebackend.enums.RolCuenta;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.service.UsuarioActualService;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.user.OAuth2User;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas del filtro que convierte la cookie de sesión en una autenticación. */
class JwtCookieAuthenticationFilterTest {

    private JwtService jwtService;
    private CuentaRepository cuentaRepository;
    private JwtCookieAuthenticationFilter filtro;
    private MockHttpServletRequest peticion;
    private MockHttpServletResponse respuesta;
    private MockFilterChain cadena;

    @BeforeEach
    void preparar() {
        SecurityContextHolder.clearContext();
        jwtService = mock(JwtService.class);
        cuentaRepository = mock(CuentaRepository.class);
        filtro = new JwtCookieAuthenticationFilter(jwtService, new CookieSesionService(false), cuentaRepository);
        peticion = new MockHttpServletRequest();
        respuesta = new MockHttpServletResponse();
        cadena = new MockFilterChain();
    }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private void conCookie(String token) {
        peticion.setCookies(new Cookie(CookieSesionService.NOMBRE_COOKIE, token));
    }

    private static JwtService.SesionToken sesion(String sujeto) {
        return new JwtService.SesionToken(sujeto, Instant.now(), Instant.now().plusSeconds(600));
    }

    private static Cuenta cuenta(EstadoCuenta estado, RolCuenta rol) {
        Cuenta c = new Cuenta();
        c.setId(5L);
        c.setCorreo("ana@empresa.com");
        c.setNombreCompleto("Ana Pérez");
        c.setRol(rol);
        c.setEstado(estado);
        c.setPerfilCompleto(true);
        return c;
    }

    @Test
    void sinCookieSigueLaCadenaSinAutenticar() throws Exception {
        filtro.doFilter(peticion, respuesta, cadena);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(cadena.getRequest()).isNotNull();
        verify(jwtService, never()).validar(any());
    }

    @Test
    void conUnaAutenticacionPreviaNoVuelveAValidar() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated("ya", null, java.util.List.of()));
        conCookie("token");

        filtro.doFilter(peticion, respuesta, cadena);

        verify(jwtService, never()).validar(any());
        assertThat(cadena.getRequest()).isNotNull();
    }

    @Test
    void conTokenInvalidoBorraLaCookie() throws Exception {
        conCookie("alterado");
        when(jwtService.validar("alterado")).thenReturn(Optional.empty());

        filtro.doFilter(peticion, respuesta, cadena);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(respuesta.getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        assertThat(cadena.getRequest()).isNotNull();
    }

    @Test
    void conUnSujetoQueNoEsUnIdBorraLaCookie() throws Exception {
        conCookie("viejo");
        when(jwtService.validar("viejo")).thenReturn(Optional.of(sesion("google-sub-abc")));

        filtro.doFilter(peticion, respuesta, cadena);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(respuesta.getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        verify(cuentaRepository, never()).findById(any());
    }

    @Test
    void conUnaCuentaQueYaNoExisteBorraLaCookie() throws Exception {
        conCookie("t");
        when(jwtService.validar("t")).thenReturn(Optional.of(sesion("5")));
        when(cuentaRepository.findById(5L)).thenReturn(Optional.empty());

        filtro.doFilter(peticion, respuesta, cadena);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(respuesta.getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
    }

    @Test
    void conUnaCuentaInactivaBorraLaCookie() throws Exception {
        conCookie("t");
        when(jwtService.validar("t")).thenReturn(Optional.of(sesion("5")));
        when(cuentaRepository.findById(5L)).thenReturn(Optional.of(cuenta(EstadoCuenta.INACTIVA, RolCuenta.REPRESENTANTE)));

        filtro.doFilter(peticion, respuesta, cadena);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(respuesta.getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
    }

    @Test
    void conUnaCuentaActivaDejaElRolYLosPermisosVigentes() throws Exception {
        conCookie("t");
        when(jwtService.validar("t")).thenReturn(Optional.of(sesion("5")));
        when(cuentaRepository.findById(5L)).thenReturn(Optional.of(cuenta(EstadoCuenta.ACTIVA, RolCuenta.REPRESENTANTE)));

        filtro.doFilter(peticion, respuesta, cadena);

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        assertThat(auth.isAuthenticated()).isTrue();
        OAuth2User principal = (OAuth2User) auth.getPrincipal();
        assertThat((Object) principal.getAttribute(UsuarioActualService.ATRIBUTO_CUENTA_ID)).isEqualTo(5L);
        assertThat((Object) principal.getAttribute("email")).isEqualTo("ana@empresa.com");
        assertThat((Object) principal.getAttribute("name")).isEqualTo("Ana Pérez");
        assertThat((Object) principal.getAttribute("sub")).isNull();
        assertThat(auth.getAuthorities()).extracting(Object::toString)
            .containsAll(PermisosPorRol.autoridades(RolCuenta.REPRESENTANTE).stream().map(Object::toString).toList())
            .hasSizeGreaterThan(1);
        assertThat(respuesta.getHeader(HttpHeaders.SET_COOKIE)).isNull();
    }

    @Test
    void conIngresoDeGoogleAgregaElSub() throws Exception {
        conCookie("t");
        Cuenta c = cuenta(EstadoCuenta.ACTIVA, RolCuenta.ADMINISTRADOR);
        c.setGoogleSub("sub-123");
        when(jwtService.validar("t")).thenReturn(Optional.of(sesion("5")));
        when(cuentaRepository.findById(5L)).thenReturn(Optional.of(c));

        filtro.doFilter(peticion, respuesta, cadena);

        OAuth2User principal = (OAuth2User) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        assertThat((Object) principal.getAttribute("sub")).isEqualTo("sub-123");
    }

    @Test
    void conContrasenaTemporalSoloEntregaElRol() throws Exception {
        conCookie("t");
        Cuenta c = cuenta(EstadoCuenta.ACTIVA, RolCuenta.CLIENTE_ADMINISTRADOR);
        c.setDebeCambiarContrasena(true);
        when(jwtService.validar("t")).thenReturn(Optional.of(sesion("5")));
        when(cuentaRepository.findById(5L)).thenReturn(Optional.of(c));

        filtro.doFilter(peticion, respuesta, cadena);

        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
            .extracting(Object::toString).containsExactly("ROLE_CLIENTE_ADMINISTRADOR");
    }

    @Test
    void conElPerfilIncompletoSoloEntregaElRol() throws Exception {
        conCookie("t");
        Cuenta c = cuenta(EstadoCuenta.ACTIVA, RolCuenta.CLIENTE_ADMINISTRADOR);
        c.setPerfilCompleto(false);
        when(jwtService.validar("t")).thenReturn(Optional.of(sesion("5")));
        when(cuentaRepository.findById(5L)).thenReturn(Optional.of(c));

        filtro.doFilter(peticion, respuesta, cadena);

        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
            .extracting(Object::toString).containsExactly("ROLE_CLIENTE_ADMINISTRADOR");
    }

    @Test
    void cuandoElTokenPasoLaMitadDeSuVidaEmiteUnoNuevo() throws Exception {
        conCookie("t");
        JwtService.SesionToken sesion = sesion("5");
        when(jwtService.validar("t")).thenReturn(Optional.of(sesion));
        when(jwtService.debeRenovarse(sesion)).thenReturn(true);
        when(jwtService.emitir(5L)).thenReturn("nuevo");
        when(jwtService.getDuracionInactividad()).thenReturn(Duration.ofMinutes(30));
        when(cuentaRepository.findById(5L)).thenReturn(Optional.of(cuenta(EstadoCuenta.ACTIVA, RolCuenta.REPRESENTANTE)));

        filtro.doFilter(peticion, respuesta, cadena);

        assertThat(respuesta.getHeader(HttpHeaders.SET_COOKIE)).contains("VC_SESION=nuevo").contains("Max-Age=1800");
    }
}
