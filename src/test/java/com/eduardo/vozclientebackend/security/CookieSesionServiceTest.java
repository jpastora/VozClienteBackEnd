package com.eduardo.vozclientebackend.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.http.Cookie;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/** Pruebas de la cookie que transporta la sesión. */
class CookieSesionServiceTest {

    @Test
    void escribir_creaUnaCookieHttpOnlyLaxConElToken() {
        MockHttpServletResponse respuesta = new MockHttpServletResponse();

        new CookieSesionService(false).escribir(respuesta, "jwt-123", Duration.ofHours(1));

        String cabecera = respuesta.getHeader(HttpHeaders.SET_COOKIE);
        assertThat(cabecera).contains("VC_SESION=jwt-123").contains("HttpOnly").contains("SameSite=Lax")
            .contains("Path=/").contains("Max-Age=3600").doesNotContain("Secure");
    }

    @Test
    void escribir_conHttpsMarcaLaCookieComoSegura() {
        MockHttpServletResponse respuesta = new MockHttpServletResponse();

        new CookieSesionService(true).escribir(respuesta, "jwt", Duration.ofMinutes(5));

        assertThat(respuesta.getHeader(HttpHeaders.SET_COOKIE)).contains("Secure");
    }

    @Test
    void borrar_envia_una_cookie_vencida() {
        MockHttpServletResponse respuesta = new MockHttpServletResponse();

        new CookieSesionService(false).borrar(respuesta);

        assertThat(respuesta.getHeader(HttpHeaders.SET_COOKIE)).contains("VC_SESION=").contains("Max-Age=0");
    }

    @Test
    void leer_devuelveElTokenDeLaCookieDeSesion() {
        MockHttpServletRequest peticion = new MockHttpServletRequest();
        peticion.setCookies(new Cookie("otra", "x"), new Cookie("VC_SESION", "jwt-123"));

        assertThat(new CookieSesionService(false).leer(peticion)).contains("jwt-123");
    }

    @Test
    void leer_sinCookiesOCookieVaciaDevuelveVacio() {
        CookieSesionService servicio = new CookieSesionService(false);
        MockHttpServletRequest sinCookies = new MockHttpServletRequest();
        MockHttpServletRequest vacia = new MockHttpServletRequest();
        vacia.setCookies(new Cookie("VC_SESION", " "));
        MockHttpServletRequest otra = new MockHttpServletRequest();
        otra.setCookies(new Cookie("otra", "x"));

        assertThat(servicio.leer(sinCookies)).isEmpty();
        assertThat(servicio.leer(vacia)).isEmpty();
        assertThat(servicio.leer(otra)).isEmpty();
    }
}
