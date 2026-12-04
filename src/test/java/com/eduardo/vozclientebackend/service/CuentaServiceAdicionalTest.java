package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.CrearCuentaDTO;
import com.eduardo.vozclientebackend.dto.CuentaGlobalDTO;
import com.eduardo.vozclientebackend.dto.EditarCuentaDTO;
import com.eduardo.vozclientebackend.enums.EstadoCuenta;
import com.eduardo.vozclientebackend.enums.RolCuenta;
import com.eduardo.vozclientebackend.models.CambioRol;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.models.Empresa;
import com.eduardo.vozclientebackend.repository.CambioRolRepository;
import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.repository.EmpresaRepository;
import com.eduardo.vozclientebackend.repository.ProductoRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Completa las pruebas de CuentaService: listado, edición, historial y alta con Google. */
class CuentaServiceAdicionalTest {

    private CuentaRepository cuentaRepository;
    private CambioRolRepository cambioRolRepository;
    private EmpresaRepository empresaRepository;
    private ProductoRepository productoRepository;
    private UsuarioActualService usuarioActualService;
    private CorreoService correoService;
    private CuentaService servicio;
    private Cuenta admin;

    @BeforeEach
    void preparar() {
        cuentaRepository = mock(CuentaRepository.class);
        cambioRolRepository = mock(CambioRolRepository.class);
        empresaRepository = mock(EmpresaRepository.class);
        productoRepository = mock(ProductoRepository.class);
        usuarioActualService = mock(UsuarioActualService.class);
        correoService = mock(CorreoService.class);
        Clock reloj = Clock.fixed(Instant.parse("2026-12-01T15:00:00Z"), ZoneOffset.UTC);
        servicio = new CuentaService(cuentaRepository, cambioRolRepository, empresaRepository, productoRepository,
            usuarioActualService, new ContrasenaTemporalService(new BCryptPasswordEncoder(4), reloj),
            correoService, reloj);

        admin = cuenta(1L, RolCuenta.ADMINISTRADOR, null, EstadoCuenta.ACTIVA, 1);
        when(usuarioActualService.obtenerCuentaActual()).thenReturn(admin);
        when(cuentaRepository.saveAndFlush(any(Cuenta.class))).thenAnswer(i -> i.getArgument(0));
        when(empresaRepository.findAll()).thenReturn(List.of(empresa(10L, "Acme"), empresa(20L, "Beta")));
        when(empresaRepository.existsById(10L)).thenReturn(true);
        when(empresaRepository.existsById(20L)).thenReturn(true);
        when(empresaRepository.existsById(99L)).thenReturn(false);
    }

    private static Empresa empresa(Long id, String nombre) {
        Empresa e = new Empresa();
        e.setId(id);
        e.setNombre(nombre);
        return e;
    }

    private static Cuenta cuenta(Long id, RolCuenta rol, Long empresaId, EstadoCuenta estado, Integer version) {
        Cuenta c = new Cuenta();
        c.setId(id);
        c.setRol(rol);
        c.setEmpresaId(empresaId);
        c.setEstado(estado);
        c.setVersion(version);
        c.setNombreCompleto("Persona " + id);
        c.setCorreo("p" + id + "@x.com");
        return c;
    }

    private static void esperar(Throwable e, HttpStatus estado) {
        assertThat(e).isInstanceOfSatisfying(ResponseStatusException.class,
            r -> assertThat(r.getStatusCode()).isEqualTo(estado));
    }

    // ---- alta con Google ----

    @Test
    void crearCuenta_conGoogleNoGeneraContrasenaNiEnviaCorreo() {
        CuentaGlobalDTO dto = servicio.crearCuenta(
            new CrearCuentaDTO("Rep Nuevo", "rep@x.com", RolCuenta.REPRESENTANTE, 10L, true));

        assertThat(dto.empresaId()).isEqualTo(10L);
        assertThat(dto.empresaNombre()).isEqualTo("Acme");
        assertThat(dto.estado()).isEqualTo(EstadoCuenta.PENDIENTE);
        assertThat(dto.correoEnviado()).isNull();
        verify(correoService, never()).enviarContrasenaTemporal(anyString(), anyString(), anyString(), any());
    }

    @Test
    void crearCuenta_siLaBaseRechazaElGuardadoEsConflicto() {
        when(cuentaRepository.saveAndFlush(any(Cuenta.class))).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> servicio.crearCuenta(
            new CrearCuentaDTO("Rep Nuevo", "rep@x.com", RolCuenta.REPRESENTANTE, 10L, true)))
            .satisfies(e -> esperar(e, HttpStatus.CONFLICT));
    }

    // ---- listar ----

    @Test
    void listarCuentas_sinFiltroDevuelveTodasConElNombreDeLaEmpresa() {
        Cuenta a = cuenta(2L, RolCuenta.REPRESENTANTE, 10L, EstadoCuenta.ACTIVA, 1);
        Cuenta b = cuenta(3L, RolCuenta.CLIENTE_ADMINISTRADOR, 20L, EstadoCuenta.ACTIVA, 1);
        when(cuentaRepository.findAll(any(Sort.class))).thenReturn(List.of(admin, a, b));

        List<CuentaGlobalDTO> lista = servicio.listarCuentas(null);

        assertThat(lista).hasSize(3);
        assertThat(lista.get(0).empresaNombre()).isNull();
        assertThat(lista.get(1).empresaNombre()).isEqualTo("Acme");
        assertThat(lista.get(2).empresaNombre()).isEqualTo("Beta");
    }

    @Test
    void listarCuentas_conEmpresaFiltraPorEsaEmpresa() {
        Cuenta a = cuenta(2L, RolCuenta.REPRESENTANTE, 10L, EstadoCuenta.ACTIVA, 1);
        Cuenta b = cuenta(3L, RolCuenta.CLIENTE_ADMINISTRADOR, 20L, EstadoCuenta.ACTIVA, 1);
        when(cuentaRepository.findAll(any(Sort.class))).thenReturn(List.of(admin, a, b));

        assertThat(servicio.listarCuentas(20L)).extracting(CuentaGlobalDTO::id).containsExactly(3L);
    }

    @Test
    void listarCuentas_sinSerAdministradorEsProhibido() {
        when(usuarioActualService.obtenerCuentaActual())
            .thenReturn(cuenta(5L, RolCuenta.REPRESENTANTE, 10L, EstadoCuenta.ACTIVA, 1));

        assertThatThrownBy(() -> servicio.listarCuentas(null)).satisfies(e -> esperar(e, HttpStatus.FORBIDDEN));
    }

    // ---- editar ----

    private EditarCuentaDTO edicion(String nombre, String correo, Long empresaId, Integer version) {
        return new EditarCuentaDTO(nombre, correo, empresaId, version);
    }

    @Test
    void editarCuenta_cambiaNombreCorreoYEmpresa() {
        Cuenta rep = cuenta(2L, RolCuenta.CLIENTE_ADMINISTRADOR, 10L, EstadoCuenta.ACTIVA, 4);
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(rep));
        when(cuentaRepository.existsByCorreoIgnoreCase("nuevo@x.com")).thenReturn(false);

        CuentaGlobalDTO dto = servicio.editarCuenta(2L, edicion("  Nombre Nuevo ", " Nuevo@X.com ", 20L, 4));

        assertThat(dto.nombreCompleto()).isEqualTo("Nombre Nuevo");
        assertThat(dto.correo()).isEqualTo("nuevo@x.com");
        assertThat(dto.empresaId()).isEqualTo(20L);
        assertThat(dto.empresaNombre()).isEqualTo("Beta");
    }

    @Test
    void editarCuenta_sinCambiarElCorreoNoLoValida() {
        Cuenta rep = cuenta(2L, RolCuenta.CLIENTE_ADMINISTRADOR, 10L, EstadoCuenta.ACTIVA, 4);
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(rep));

        CuentaGlobalDTO dto = servicio.editarCuenta(2L, edicion("Otro Nombre", "P2@X.com", 10L, 4));

        assertThat(dto.correo()).isEqualTo("p2@x.com");
        verify(cuentaRepository, never()).existsByCorreoIgnoreCase(anyString());
    }

    @Test
    void editarCuenta_conVersionVieja_responde409() {
        when(cuentaRepository.findById(2L))
            .thenReturn(Optional.of(cuenta(2L, RolCuenta.REPRESENTANTE, 10L, EstadoCuenta.ACTIVA, 4)));

        assertThatThrownBy(() -> servicio.editarCuenta(2L, edicion("Nombre", "p2@x.com", 10L, 3)))
            .satisfies(e -> esperar(e, HttpStatus.CONFLICT));
    }

    @Test
    void editarCuenta_inexistente_responde404() {
        when(cuentaRepository.findById(2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.editarCuenta(2L, edicion("Nombre", "p2@x.com", 10L, 4)))
            .satisfies(e -> esperar(e, HttpStatus.NOT_FOUND));
    }

    @Test
    void editarCuenta_deUnaCuentaDeGoogleNoPermiteCambiarElCorreo() {
        Cuenta rep = cuenta(2L, RolCuenta.REPRESENTANTE, 10L, EstadoCuenta.ACTIVA, 4);
        rep.setGoogleSub("sub-1");
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(rep));

        assertThatThrownBy(() -> servicio.editarCuenta(2L, edicion("Nombre", "otro@x.com", 10L, 4)))
            .satisfies(e -> esperar(e, HttpStatus.CONFLICT));
    }

    @Test
    void editarCuenta_conUnCorreoYaUsadoResponde409() {
        when(cuentaRepository.findById(2L))
            .thenReturn(Optional.of(cuenta(2L, RolCuenta.REPRESENTANTE, 10L, EstadoCuenta.ACTIVA, 4)));
        when(cuentaRepository.existsByCorreoIgnoreCase("ocupado@x.com")).thenReturn(true);

        assertThatThrownBy(() -> servicio.editarCuenta(2L, edicion("Nombre", "ocupado@x.com", 10L, 4)))
            .satisfies(e -> esperar(e, HttpStatus.CONFLICT));
    }

    @Test
    void editarCuenta_deUnAdministradorIgnoraLaEmpresa() {
        Cuenta otro = cuenta(2L, RolCuenta.ADMINISTRADOR, null, EstadoCuenta.ACTIVA, 4);
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(otro));

        CuentaGlobalDTO dto = servicio.editarCuenta(2L, edicion("Nombre Admin", "p2@x.com", null, 4));

        assertThat(dto.empresaId()).isNull();
        assertThat(dto.nombreCompleto()).isEqualTo("Nombre Admin");
    }

    @Test
    void editarCuenta_exigeUnaEmpresaQueExista() {
        when(cuentaRepository.findById(2L))
            .thenReturn(Optional.of(cuenta(2L, RolCuenta.CLIENTE_ADMINISTRADOR, 10L, EstadoCuenta.ACTIVA, 4)));

        assertThatThrownBy(() -> servicio.editarCuenta(2L, edicion("Nombre", "p2@x.com", null, 4)))
            .satisfies(e -> esperar(e, HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> servicio.editarCuenta(2L, edicion("Nombre", "p2@x.com", 99L, 4)))
            .satisfies(e -> esperar(e, HttpStatus.NOT_FOUND));
    }

    @Test
    void editarCuenta_unRepresentanteConProductosNoPuedeCambiarDeEmpresa() {
        Cuenta rep = cuenta(2L, RolCuenta.REPRESENTANTE, 10L, EstadoCuenta.ACTIVA, 4);
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(rep));
        when(productoRepository.countByRepresentanteId(2L)).thenReturn(3L);

        assertThatThrownBy(() -> servicio.editarCuenta(2L, edicion("Nombre", "p2@x.com", 20L, 4)))
            .satisfies(e -> {
                esperar(e, HttpStatus.CONFLICT);
                assertThat(((ResponseStatusException) e).getReason()).contains("3 producto");
            });
    }

    @Test
    void editarCuenta_unRepresentanteSinProductosSiPuedeCambiarDeEmpresa() {
        Cuenta rep = cuenta(2L, RolCuenta.REPRESENTANTE, 10L, EstadoCuenta.ACTIVA, 4);
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(rep));
        when(productoRepository.countByRepresentanteId(2L)).thenReturn(0L);

        assertThat(servicio.editarCuenta(2L, edicion("Nombre", "p2@x.com", 20L, 4)).empresaId()).isEqualTo(20L);
    }

    @Test
    void editarCuenta_siLaBaseRechazaElGuardadoEsConflicto() {
        when(cuentaRepository.findById(2L))
            .thenReturn(Optional.of(cuenta(2L, RolCuenta.CLIENTE_ADMINISTRADOR, 10L, EstadoCuenta.ACTIVA, 4)));
        when(cuentaRepository.saveAndFlush(any(Cuenta.class))).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> servicio.editarCuenta(2L, edicion("Nombre", "p2@x.com", 10L, 4)))
            .satisfies(e -> esperar(e, HttpStatus.CONFLICT));
    }

    // ---- historial ----

    @Test
    void obtenerHistorial_devuelveLosCambiosDeRolDeLaCuenta() {
        when(cuentaRepository.findById(2L))
            .thenReturn(Optional.of(cuenta(2L, RolCuenta.REPRESENTANTE, 10L, EstadoCuenta.ACTIVA, 1)));
        CambioRol c = new CambioRol();
        c.setId(7L);
        c.setCuentaId(2L);
        c.setAutorId(1L);
        c.setRolAnterior("REPRESENTANTE");
        c.setRolNuevo("CLIENTE_ADMINISTRADOR");
        c.setCreadoEn(OffsetDateTime.parse("2026-12-01T10:00:00Z"));
        when(cambioRolRepository.findByCuentaIdOrderByCreadoEnDesc(2L)).thenReturn(List.of(c));

        assertThat(servicio.obtenerHistorial(2L)).singleElement().satisfies(h -> {
            assertThat(h.id()).isEqualTo(7L);
            assertThat(h.rolAnterior()).isEqualTo("REPRESENTANTE");
            assertThat(h.rolNuevo()).isEqualTo("CLIENTE_ADMINISTRADOR");
            assertThat(h.autorId()).isEqualTo(1L);
        });
    }

    @Test
    void obtenerHistorial_deUnaCuentaInexistenteResponde404() {
        when(cuentaRepository.findById(2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.obtenerHistorial(2L)).satisfies(e -> esperar(e, HttpStatus.NOT_FOUND));
    }

    @Test
    void cualquierOperacionConUnaCuentaNoActivaEsProhibida() {
        when(usuarioActualService.obtenerCuentaActual())
            .thenReturn(cuenta(1L, RolCuenta.ADMINISTRADOR, null, EstadoCuenta.INACTIVA, 1));

        assertThatThrownBy(() -> servicio.obtenerHistorial(2L)).satisfies(e -> esperar(e, HttpStatus.FORBIDDEN));
    }
}
