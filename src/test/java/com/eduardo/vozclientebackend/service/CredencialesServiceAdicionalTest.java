package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.CambiarContrasenaDTO;
import com.eduardo.vozclientebackend.dto.CompletarPerfilDTO;
import com.eduardo.vozclientebackend.dto.IngresoDTO;
import com.eduardo.vozclientebackend.dto.RegistroDTO;
import com.eduardo.vozclientebackend.enums.EstadoCuenta;
import com.eduardo.vozclientebackend.enums.RolCuenta;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.models.Empresa;
import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.repository.EmpresaRepository;
import com.eduardo.vozclientebackend.security.LimiteIntentosIngreso;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Completa las pruebas de CredencialesService: registro con empresa, perfil, cambio de contraseña y temporal vencida. */
class CredencialesServiceAdicionalTest {

    private static final Instant AHORA = Instant.parse("2026-12-01T15:00:00Z");

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private CuentaRepository cuentaRepository;
    private EmpresaRepository empresaRepository;
    private CredencialesService servicio;

    @BeforeEach
    void preparar() {
        cuentaRepository = mock(CuentaRepository.class);
        empresaRepository = mock(EmpresaRepository.class);
        Clock reloj = Clock.fixed(AHORA, ZoneOffset.UTC);
        servicio = new CredencialesService(cuentaRepository, empresaRepository, encoder,
            new LimiteIntentosIngreso(reloj), reloj);
        when(cuentaRepository.save(any(Cuenta.class))).thenAnswer(i -> i.getArgument(0));
        when(empresaRepository.save(any(Empresa.class))).thenAnswer(i -> {
            Empresa e = i.getArgument(0);
            e.setId(40L);
            return e;
        });
    }

    private static void esperar(Throwable e, HttpStatus estado) {
        assertThat(e).isInstanceOfSatisfying(ResponseStatusException.class,
            r -> assertThat(r.getStatusCode()).isEqualTo(estado));
    }

    private Cuenta cuenta(String contrasena) {
        Cuenta c = new Cuenta();
        c.setId(5L);
        c.setEmpresaId(40L);
        c.setCorreo("ana@x.com");
        c.setNombreCompleto("Ana");
        c.setRol(RolCuenta.CLIENTE_ADMINISTRADOR);
        c.setEstado(EstadoCuenta.ACTIVA);
        c.setContrasenaHash(contrasena == null ? null : encoder.encode(contrasena));
        return c;
    }

    // ---- ingresar ----

    @Test
    void ingresar_conContrasenaTemporalVencidaResponde401() {
        Cuenta c = cuenta("Clave2026");
        c.setDebeCambiarContrasena(true);
        c.setContrasenaTemporalVenceEn(OffsetDateTime.parse("2026-11-30T10:00:00Z"));
        when(cuentaRepository.buscarPorCorreo("ana@x.com")).thenReturn(Optional.of(c));

        assertThatThrownBy(() -> servicio.ingresar(new IngresoDTO("ana@x.com", "Clave2026")))
            .satisfies(e -> esperar(e, HttpStatus.UNAUTHORIZED))
            .hasMessageContaining("venció");
        verify(cuentaRepository, never()).save(any());
    }

    @Test
    void ingresar_conContrasenaTemporalVigenteDejaEntrar() {
        Cuenta c = cuenta("Clave2026");
        c.setDebeCambiarContrasena(true);
        c.setContrasenaTemporalVenceEn(OffsetDateTime.parse("2026-12-02T10:00:00Z"));
        when(cuentaRepository.buscarPorCorreo("ana@x.com")).thenReturn(Optional.of(c));

        assertThat(servicio.ingresar(new IngresoDTO("ana@x.com", "Clave2026")).getId()).isEqualTo(5L);
    }

    // ---- registrar ----

    @Test
    void registrar_conNombreDeEmpresaLaCreaConEseNombre() {
        servicio.registrar(new RegistroDTO(" Ana Vargas ", " Ana@X.com ", "Clave2026", "  Mi Empresa  "));

        ArgumentCaptor<Empresa> empresa = ArgumentCaptor.forClass(Empresa.class);
        verify(empresaRepository).save(empresa.capture());
        assertThat(empresa.getValue().getNombre()).isEqualTo("Mi Empresa");
        ArgumentCaptor<Cuenta> cuenta = ArgumentCaptor.forClass(Cuenta.class);
        verify(cuentaRepository).save(cuenta.capture());
        assertThat(cuenta.getValue().getEmpresaId()).isEqualTo(40L);
        assertThat(cuenta.getValue().getCorreo()).isEqualTo("ana@x.com");
        assertThat(cuenta.getValue().getNombreCompleto()).isEqualTo("Ana Vargas");
        assertThat(cuenta.getValue().getRol()).isEqualTo(RolCuenta.CLIENTE_ADMINISTRADOR);
        assertThat(cuenta.getValue().getEstado()).isEqualTo(EstadoCuenta.ACTIVA);
    }

    @Test
    void registrar_sinNombreDeEmpresaUsaElDeLaPersona() {
        servicio.registrar(new RegistroDTO("Ana Vargas", "ana@x.com", "Clave2026", "   "));

        ArgumentCaptor<Empresa> empresa = ArgumentCaptor.forClass(Empresa.class);
        verify(empresaRepository).save(empresa.capture());
        assertThat(empresa.getValue().getNombre()).isEqualTo("Empresa de Ana Vargas");
    }

    @Test
    void registrar_conEmpresaYaExistenteResponde409() {
        when(empresaRepository.existsByNombreIgnoreCase("Mi Empresa")).thenReturn(true);

        assertThatThrownBy(() -> servicio.registrar(new RegistroDTO("Ana Vargas", "ana@x.com", "Clave2026", "Mi Empresa")))
            .satisfies(e -> esperar(e, HttpStatus.CONFLICT));
        verify(empresaRepository, never()).save(any());
    }

    @Test
    void registrar_unNombreDeEmpresaMuyLargoSeRecortaA150() {
        servicio.registrar(new RegistroDTO("Ana Vargas", "ana@x.com", "Clave2026", "E".repeat(200)));

        ArgumentCaptor<Empresa> empresa = ArgumentCaptor.forClass(Empresa.class);
        verify(empresaRepository).save(empresa.capture());
        assertThat(empresa.getValue().getNombre()).hasSize(150);
    }

    // ---- completar perfil ----

    @Test
    void completarPerfil_actualizaLaEmpresaYElNombre() {
        Cuenta c = cuenta(null);
        c.setPerfilCompleto(false);
        Empresa e = new Empresa();
        e.setId(40L);
        e.setNombre("Empresa de Ana");
        when(empresaRepository.findById(40L)).thenReturn(Optional.of(e));

        Cuenta resultado = servicio.completarPerfil(c, new CompletarPerfilDTO(" Ana Vargas ", " Nueva SA "));

        assertThat(resultado.isPerfilCompleto()).isTrue();
        assertThat(resultado.getNombreCompleto()).isEqualTo("Ana Vargas");
        assertThat(e.getNombre()).isEqualTo("Nueva SA");
        verify(empresaRepository).save(e);
    }

    @Test
    void completarPerfil_conElMismoNombreDeSuEmpresaNoValidaDuplicados() {
        Cuenta c = cuenta(null);
        c.setPerfilCompleto(false);
        Empresa e = new Empresa();
        e.setId(40L);
        e.setNombre("Nueva SA");
        when(empresaRepository.findById(40L)).thenReturn(Optional.of(e));

        assertThat(servicio.completarPerfil(c, new CompletarPerfilDTO("Ana", "nueva sa")).isPerfilCompleto()).isTrue();
        verify(empresaRepository, never()).existsByNombreIgnoreCase("nueva sa");
    }

    @Test
    void completarPerfil_siElPerfilYaEstaCompletoResponde409() {
        Cuenta c = cuenta(null);
        c.setPerfilCompleto(true);

        assertThatThrownBy(() -> servicio.completarPerfil(c, new CompletarPerfilDTO("Ana", "X")))
            .satisfies(e -> esperar(e, HttpStatus.CONFLICT));
    }

    @Test
    void completarPerfil_conEmpresaInexistenteResponde404() {
        Cuenta c = cuenta(null);
        c.setPerfilCompleto(false);
        when(empresaRepository.findById(40L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.completarPerfil(c, new CompletarPerfilDTO("Ana", "X")))
            .satisfies(e -> esperar(e, HttpStatus.NOT_FOUND));
    }

    @Test
    void completarPerfil_conNombreDeEmpresaDeOtraResponde409() {
        Cuenta c = cuenta(null);
        c.setPerfilCompleto(false);
        Empresa e = new Empresa();
        e.setId(40L);
        e.setNombre("Empresa de Ana");
        when(empresaRepository.findById(40L)).thenReturn(Optional.of(e));
        when(empresaRepository.existsByNombreIgnoreCase("Otra SA")).thenReturn(true);

        assertThatThrownBy(() -> servicio.completarPerfil(c, new CompletarPerfilDTO("Ana", "Otra SA")))
            .satisfies(ex -> esperar(ex, HttpStatus.CONFLICT));
        verify(empresaRepository, never()).save(any());
    }

    // ---- cambiar contraseña ----

    @Test
    void cambiarContrasena_guardaLaNuevaYLimpiaLaTemporal() {
        Cuenta c = cuenta("Clave2026");
        c.setDebeCambiarContrasena(true);
        c.setContrasenaTemporalVenceEn(OffsetDateTime.parse("2026-12-02T10:00:00Z"));

        Cuenta resultado = servicio.cambiarContrasena(c, new CambiarContrasenaDTO("Clave2026", "NuevaClave9"));

        assertThat(encoder.matches("NuevaClave9", resultado.getContrasenaHash())).isTrue();
        assertThat(resultado.isDebeCambiarContrasena()).isFalse();
        assertThat(resultado.getContrasenaTemporalVenceEn()).isNull();
    }

    @Test
    void cambiarContrasena_conActualIncorrectaOSinContrasenaResponde401() {
        assertThatThrownBy(() -> servicio.cambiarContrasena(cuenta("Clave2026"),
            new CambiarContrasenaDTO("Equivocada1", "NuevaClave9"))).satisfies(e -> esperar(e, HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> servicio.cambiarContrasena(cuenta(null),
            new CambiarContrasenaDTO("Clave2026", "NuevaClave9"))).satisfies(e -> esperar(e, HttpStatus.UNAUTHORIZED));
        verify(cuentaRepository, never()).save(any());
    }

    @Test
    void cambiarContrasena_laNuevaDebeCumplirLaPoliticaYSerDistinta() {
        assertThatThrownBy(() -> servicio.cambiarContrasena(cuenta("Clave2026"),
            new CambiarContrasenaDTO("Clave2026", "corta"))).satisfies(e -> esperar(e, HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> servicio.cambiarContrasena(cuenta("Clave2026"),
            new CambiarContrasenaDTO("Clave2026", "Clave2026"))).satisfies(e -> esperar(e, HttpStatus.BAD_REQUEST));
    }
}
