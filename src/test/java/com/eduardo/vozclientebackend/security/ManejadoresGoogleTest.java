package com.eduardo.vozclientebackend.security;

import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.service.RegistroGoogleService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Pruebas de los manejadores que cierran el ingreso con Google. */
class ManejadoresGoogleTest {

    private static final String FRONT = "http://front.test";

    private RegistroGoogleService registro;
    private JwtService jwtService;
    private GoogleLoginSuccessHandler exito;
    private MockHttpServletRequest peticion;
    private MockHttpServletResponse respuesta;

    @BeforeEach
    void preparar() {
        registro = mock(RegistroGoogleService.class);
        jwtService = mock(JwtService.class);
        exito = new GoogleLoginSuccessHandler(registro, jwtService, new CookieSesionService(false), FRONT);
        peticion = new MockHttpServletRequest();
        respuesta = new MockHttpServletResponse();
    }

    private static UsernamePasswordAuthenticationToken google(Map<String, Object> atributos) {
        DefaultOAuth2User usuario = new DefaultOAuth2User(
            List.of(new SimpleGrantedAuthority("ROLE_USER")), atributos, "email");
        return UsernamePasswordAuthenticationToken.authenticated(usuario, null, usuario.getAuthorities());
    }

    private static Map<String, Object> atributos(Object emailVerificado) {
        Map<String, Object> a = new HashMap<>();
        a.put("sub", "sub-1");
        a.put("email", "ana@empresa.com");
        a.put("name", "Ana Pérez");
        a.put("email_verified", emailVerificado);
        return a;
    }

    @Test
    void ingresoCorrectoEscribeLaCookieYRedirigeALaApp() throws Exception {
        Cuenta cuenta = new Cuenta();
        cuenta.setId(9L);
        when(registro.registrarIngreso("sub-1", "ana@empresa.com", "Ana Pérez", true)).thenReturn(cuenta);
        when(jwtService.emitir(9L)).thenReturn("jwt-9");
        when(jwtService.getDuracionInactividad()).thenReturn(Duration.ofMinutes(30));
        MockHttpSession http = new MockHttpSession();
        peticion.setSession(http);

        exito.onAuthenticationSuccess(peticion, respuesta, google(atributos(Boolean.TRUE)));

        assertThat(respuesta.getRedirectedUrl()).isEqualTo(FRONT + "/app");
        assertThat(respuesta.getHeader(HttpHeaders.SET_COOKIE)).contains("VC_SESION=jwt-9");
        assertThat(http.isInvalid()).isTrue();
    }

    @Test
    void aceptaElCorreoVerificadoComoTexto() throws Exception {
        Cuenta cuenta = new Cuenta();
        cuenta.setId(9L);
        when(registro.registrarIngreso(anyString(), anyString(), anyString(), eq(true))).thenReturn(cuenta);
        when(jwtService.emitir(9L)).thenReturn("jwt");
        when(jwtService.getDuracionInactividad()).thenReturn(Duration.ofMinutes(1));

        exito.onAuthenticationSuccess(peticion, respuesta, google(atributos("TRUE")));

        assertThat(respuesta.getRedirectedUrl()).isEqualTo(FRONT + "/app");
    }

    @Test
    void conAtributosFaltantesPasaNulosAlServicio() throws Exception {
        Map<String, Object> a = new HashMap<>();
        a.put("email", "ana@empresa.com");
        when(registro.registrarIngreso(eq(null), eq("ana@empresa.com"), eq(null), anyBoolean()))
            .thenThrow(new IngresoRechazadoException(IngresoRechazadoException.Motivo.DATOS_INCOMPLETOS));

        exito.onAuthenticationSuccess(peticion, respuesta, google(a));

        assertThat(respuesta.getRedirectedUrl()).isEqualTo(FRONT + "/auth?error=datos_incompletos");
    }

    @Test
    void siElIngresoSeRechazaBorraLaCookieYRedirigeConElMotivo() throws Exception {
        when(registro.registrarIngreso(anyString(), anyString(), anyString(), eq(false)))
            .thenThrow(new IngresoRechazadoException(IngresoRechazadoException.Motivo.CORREO_NO_VERIFICADO));

        exito.onAuthenticationSuccess(peticion, respuesta, google(atributos(Boolean.FALSE)));

        assertThat(respuesta.getRedirectedUrl()).isEqualTo(FRONT + "/auth?error=correo_no_verificado");
        assertThat(respuesta.getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
    }

    @Test
    void sinUsuarioDeGoogleRedirigeADatosIncompletos() throws Exception {
        UsernamePasswordAuthenticationToken otra =
            UsernamePasswordAuthenticationToken.authenticated("alguien", null, List.of());

        exito.onAuthenticationSuccess(peticion, respuesta, otra);

        assertThat(respuesta.getRedirectedUrl()).isEqualTo(FRONT + "/auth?error=datos_incompletos");
    }

    @Test
    void elFalloPorConsentimientoCanceladoTieneSuPropioCodigo() throws Exception {
        GoogleLoginFailureHandler fallo = new GoogleLoginFailureHandler(FRONT);

        fallo.onAuthenticationFailure(peticion, respuesta,
            new OAuth2AuthenticationException(new OAuth2Error("access_denied")));

        assertThat(respuesta.getRedirectedUrl()).isEqualTo(FRONT + "/auth?error=consentimiento_cancelado");
    }

    @Test
    void cualquierOtroFalloSeAvisaComoGoogleNoDisponible() throws Exception {
        GoogleLoginFailureHandler fallo = new GoogleLoginFailureHandler(FRONT);

        fallo.onAuthenticationFailure(peticion, respuesta,
            new OAuth2AuthenticationException(new OAuth2Error("server_error")));
        assertThat(respuesta.getRedirectedUrl()).isEqualTo(FRONT + "/auth?error=google_no_disponible");

        MockHttpServletResponse otra = new MockHttpServletResponse();
        fallo.onAuthenticationFailure(peticion, otra, new BadCredentialsException("x"));
        assertThat(otra.getRedirectedUrl()).isEqualTo(FRONT + "/auth?error=google_no_disponible");
    }

    @Test
    void losMotivosDeRechazoTienenCodigoUnico() {
        assertThat(IngresoRechazadoException.Motivo.values())
            .extracting(IngresoRechazadoException.Motivo::getCodigo).doesNotHaveDuplicates();
        assertThat(new IngresoRechazadoException(IngresoRechazadoException.Motivo.CUENTA_INACTIVA).getMessage())
            .isEqualTo("cuenta_inactiva");
    }
}
