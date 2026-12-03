package com.eduardo.vozclientebackend.controllers;

import com.eduardo.vozclientebackend.dto.CambiarContrasenaDTO;
import com.eduardo.vozclientebackend.dto.CompletarPerfilDTO;
import com.eduardo.vozclientebackend.dto.IngresoDTO;
import com.eduardo.vozclientebackend.dto.RecuperarContrasenaDTO;
import com.eduardo.vozclientebackend.dto.RegistroDTO;
import com.eduardo.vozclientebackend.dto.SesionDTO;
import com.eduardo.vozclientebackend.enums.RolCuenta;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.security.CookieSesionService;
import com.eduardo.vozclientebackend.security.JwtService;
import com.eduardo.vozclientebackend.service.CredencialesService;
import com.eduardo.vozclientebackend.service.RecuperacionContrasenaService;
import com.eduardo.vozclientebackend.service.UsuarioActualService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas del controlador de sesión: cada endpoint delega y arma la respuesta correcta. */
class AuthControllerTest {

    private UsuarioActualService usuarioActual;
    private CredencialesService credenciales;
    private RecuperacionContrasenaService recuperacion;
    private JwtService jwt;
    private AuthController controlador;
    private Cuenta cuenta;

    @BeforeEach
    void preparar() {
        usuarioActual = mock(UsuarioActualService.class);
        credenciales = mock(CredencialesService.class);
        recuperacion = mock(RecuperacionContrasenaService.class);
        jwt = mock(JwtService.class);
        controlador = new AuthController(usuarioActual, credenciales, recuperacion, jwt, new CookieSesionService(false));

        cuenta = new Cuenta();
        cuenta.setId(3L);
        cuenta.setNombreCompleto("Ana Pérez");
        cuenta.setCorreo("ana@empresa.com");
        cuenta.setRol(RolCuenta.CLIENTE_ADMINISTRADOR);
        cuenta.setEmpresaId(8L);
        cuenta.setDebeCambiarContrasena(true);
        cuenta.setPerfilCompleto(false);
    }

    private void esperarSesion(ResponseEntity<SesionDTO> r) {
        SesionDTO s = r.getBody();
        assertThat(s).isNotNull();
        assertThat(s.id()).isEqualTo(3L);
        assertThat(s.nombreCompleto()).isEqualTo("Ana Pérez");
        assertThat(s.correo()).isEqualTo("ana@empresa.com");
        assertThat(s.rol()).isEqualTo(RolCuenta.CLIENTE_ADMINISTRADOR);
        assertThat(s.empresaId()).isEqualTo(8L);
        assertThat(s.debeCambiarContrasena()).isTrue();
        assertThat(s.perfilCompleto()).isFalse();
    }

    @Test
    void yo_devuelveLaSesionDeLaCuentaActual() {
        when(usuarioActual.obtenerCuentaActual()).thenReturn(cuenta);

        ResponseEntity<SesionDTO> r = controlador.obtenerSesion();

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        esperarSesion(r);
    }

    @Test
    void ingresar_abreLaSesionConLaCookie() {
        IngresoDTO datos = new IngresoDTO("ana@empresa.com", "Clave1234");
        when(credenciales.ingresar(datos)).thenReturn(cuenta);
        when(jwt.emitir(3L)).thenReturn("jwt-3");
        when(jwt.getDuracionInactividad()).thenReturn(Duration.ofMinutes(30));
        MockHttpServletResponse http = new MockHttpServletResponse();

        ResponseEntity<SesionDTO> r = controlador.ingresar(datos, http);

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        esperarSesion(r);
        assertThat(http.getHeader(HttpHeaders.SET_COOKIE)).contains("VC_SESION=jwt-3");
    }

    @Test
    void registrar_respondeCreadoYAbreLaSesion() {
        RegistroDTO datos = new RegistroDTO("Ana Pérez", "ana@empresa.com", "Clave1234", "Mi Empresa");
        when(credenciales.registrar(datos)).thenReturn(cuenta);
        when(jwt.emitir(3L)).thenReturn("jwt-3");
        when(jwt.getDuracionInactividad()).thenReturn(Duration.ofMinutes(30));
        MockHttpServletResponse http = new MockHttpServletResponse();

        ResponseEntity<SesionDTO> r = controlador.registrar(datos, http);

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        esperarSesion(r);
        assertThat(http.getHeader(HttpHeaders.SET_COOKIE)).contains("VC_SESION=jwt-3");
    }

    @Test
    void recuperar_respondeAceptadoConElMensajeGenerico() {
        ResponseEntity<Map<String, String>> r = controlador.recuperar(new RecuperarContrasenaDTO("ana@empresa.com"));

        verify(recuperacion).solicitar("ana@empresa.com");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(r.getBody()).containsEntry("mensaje", RecuperacionContrasenaService.RESPUESTA);
    }

    @Test
    void completarPerfil_actualizaLaCuentaActual() {
        CompletarPerfilDTO datos = new CompletarPerfilDTO("Ana Pérez", "Mi Empresa");
        when(usuarioActual.obtenerCuentaActual()).thenReturn(cuenta);
        when(credenciales.completarPerfil(cuenta, datos)).thenReturn(cuenta);

        esperarSesion(controlador.completarPerfil(datos));
    }

    @Test
    void cambiarContrasena_actualizaLaCuentaActual() {
        CambiarContrasenaDTO datos = new CambiarContrasenaDTO("Vieja1234", "Nueva1234");
        when(usuarioActual.obtenerCuentaActual()).thenReturn(cuenta);
        when(credenciales.cambiarContrasena(cuenta, datos)).thenReturn(cuenta);

        esperarSesion(controlador.cambiarContrasena(datos));
    }
}
