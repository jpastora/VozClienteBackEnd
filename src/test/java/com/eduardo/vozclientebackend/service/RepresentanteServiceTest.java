package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.ActualizarRepresentanteDTO;
import com.eduardo.vozclientebackend.dto.CrearRepresentanteDTO;
import com.eduardo.vozclientebackend.dto.CuentaDTO;
import com.eduardo.vozclientebackend.enums.EstadoCuenta;
import com.eduardo.vozclientebackend.enums.RolCuenta;
import com.eduardo.vozclientebackend.mappers.CuentaMapper;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.repository.CuentaRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas de la gestión de representantes de una empresa. */
@ExtendWith(MockitoExtension.class)
class RepresentanteServiceTest {

    private static final Long EMPRESA = 7L;

    @Mock private CuentaRepository cuentaRepository;
    @Mock private UsuarioActualService usuarioActualService;
    @Mock private ContrasenaTemporalService contrasenaTemporalService;
    @Mock private CorreoService correoService;

    private final CuentaMapper mapper = Mappers.getMapper(CuentaMapper.class);
    private RepresentanteService servicio;

    @BeforeEach
    void preparar() {
        servicio = new RepresentanteService(cuentaRepository, mapper, usuarioActualService,
            contrasenaTemporalService, correoService);
        lenient().when(usuarioActualService.obtenerCuentaActual())
            .thenReturn(cuenta(1L, RolCuenta.CLIENTE_ADMINISTRADOR, EstadoCuenta.ACTIVA));
        lenient().when(usuarioActualService.empresaEfectiva()).thenReturn(EMPRESA);
        lenient().when(cuentaRepository.saveAndFlush(any(Cuenta.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static Cuenta cuenta(Long id, RolCuenta rol, EstadoCuenta estado) {
        Cuenta c = new Cuenta();
        c.setId(id);
        c.setRol(rol);
        c.setEstado(estado);
        c.setEmpresaId(EMPRESA);
        c.setNombreCompleto("Nombre " + id);
        c.setCorreo("c" + id + "@x.com");
        c.setVersion(1);
        return c;
    }

    private void existeRepresentante(Cuenta rep) {
        when(cuentaRepository.findByIdAndEmpresaIdAndRol(rep.getId(), EMPRESA, RolCuenta.REPRESENTANTE))
            .thenReturn(Optional.of(rep));
    }

    private static void assertEstado(Throwable t, HttpStatus esperado) {
        assertThat(t).isInstanceOf(ResponseStatusException.class);
        assertThat(((ResponseStatusException) t).getStatusCode()).isEqualTo(esperado);
    }

    // ---------- permisos ----------

    @Test
    void cualquierOperacion_conCuentaNoActivaEsProhibida() {
        when(usuarioActualService.obtenerCuentaActual())
            .thenReturn(cuenta(1L, RolCuenta.CLIENTE_ADMINISTRADOR, EstadoCuenta.PENDIENTE));

        assertThatThrownBy(() -> servicio.listarRepresentantes())
            .satisfies(t -> assertEstado(t, HttpStatus.FORBIDDEN));
    }

    @Test
    void cualquierOperacion_conRolRepresentanteEsProhibida() {
        when(usuarioActualService.obtenerCuentaActual())
            .thenReturn(cuenta(1L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA));

        assertThatThrownBy(() -> servicio.obtenerRepresentante(3L))
            .satisfies(t -> assertEstado(t, HttpStatus.FORBIDDEN));
    }

    @Test
    void elAdministradorDeLaPlataformaTambienPuedeListar() {
        when(usuarioActualService.obtenerCuentaActual())
            .thenReturn(cuenta(1L, RolCuenta.ADMINISTRADOR, EstadoCuenta.ACTIVA));
        when(cuentaRepository.findByEmpresaIdAndRolOrderByNombreCompletoAsc(EMPRESA, RolCuenta.REPRESENTANTE))
            .thenReturn(List.of(cuenta(2L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA)));

        assertThat(servicio.listarRepresentantes()).hasSize(1);
    }

    // ---------- crear ----------

    @Test
    void crearRepresentante_conContrasenaTemporalEnviaElCorreo() {
        when(contrasenaTemporalService.asignar(any(Cuenta.class))).thenReturn("Temp#1234");
        when(correoService.enviarContrasenaTemporal(anyString(), anyString(), anyString(), any())).thenReturn(true);

        CuentaDTO creado = servicio.crearRepresentante(new CrearRepresentanteDTO("  Ana Pérez ", " ANA@X.COM "));

        ArgumentCaptor<Cuenta> captor = ArgumentCaptor.forClass(Cuenta.class);
        verify(cuentaRepository).saveAndFlush(captor.capture());
        Cuenta guardada = captor.getValue();
        assertThat(guardada.getCorreo()).isEqualTo("ana@x.com");
        assertThat(guardada.getNombreCompleto()).isEqualTo("Ana Pérez");
        assertThat(guardada.getRol()).isEqualTo(RolCuenta.REPRESENTANTE);
        assertThat(guardada.getEstado()).isEqualTo(EstadoCuenta.PENDIENTE);
        assertThat(guardada.getEmpresaId()).isEqualTo(EMPRESA);
        assertThat(guardada.getGoogleSub()).isNull();
        assertThat(creado.correoEnviado()).isTrue();
    }

    @Test
    void crearRepresentante_conGoogleNoGeneraContrasenaNiCorreo() {
        CuentaDTO creado = servicio.crearRepresentante(new CrearRepresentanteDTO("Ana", "ana@x.com", true));

        verify(contrasenaTemporalService, never()).asignar(any());
        verify(correoService, never()).enviarContrasenaTemporal(any(), any(), any(), any());
        assertThat(creado.correoEnviado()).isNull();
    }

    @Test
    void crearRepresentante_conCorreoYaRegistradoEsConflicto() {
        when(cuentaRepository.existsByCorreoIgnoreCase("ana@x.com")).thenReturn(true);

        assertThatThrownBy(() -> servicio.crearRepresentante(new CrearRepresentanteDTO("Ana", "ana@x.com")))
            .satisfies(t -> assertEstado(t, HttpStatus.CONFLICT));
        verify(cuentaRepository, never()).saveAndFlush(any());
    }

    @Test
    void crearRepresentante_siLaBaseRechazaElGuardadoEsConflicto() {
        when(contrasenaTemporalService.asignar(any(Cuenta.class))).thenReturn("Temp#1234");
        when(cuentaRepository.saveAndFlush(any(Cuenta.class))).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> servicio.crearRepresentante(new CrearRepresentanteDTO("Ana", "ana@x.com")))
            .satisfies(t -> assertEstado(t, HttpStatus.CONFLICT));
    }

    // ---------- consultar ----------

    @Test
    void obtenerRepresentante_devuelveElDeLaEmpresa() {
        existeRepresentante(cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA));

        assertThat(servicio.obtenerRepresentante(3L).id()).isEqualTo(3L);
    }

    @Test
    void obtenerRepresentante_inexistenteEsNoEncontrado() {
        when(cuentaRepository.findByIdAndEmpresaIdAndRol(3L, EMPRESA, RolCuenta.REPRESENTANTE))
            .thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.obtenerRepresentante(3L))
            .satisfies(t -> assertEstado(t, HttpStatus.NOT_FOUND));
    }

    // ---------- reenviar contraseña ----------

    @Test
    void reenviarContrasenaTemporal_generaYEnvia() {
        Cuenta rep = cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.PENDIENTE);
        existeRepresentante(rep);
        when(contrasenaTemporalService.asignar(rep)).thenReturn("Nueva#1");
        when(correoService.enviarContrasenaTemporal(anyString(), anyString(), anyString(), any())).thenReturn(false);

        CuentaDTO dto = servicio.reenviarContrasenaTemporal(3L);

        assertThat(dto.correoEnviado()).isFalse();
        assertThat(rep.getActualizadoEn()).isNotNull();
    }

    @Test
    void reenviarContrasenaTemporal_aUnDesactivadoEsConflicto() {
        existeRepresentante(cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.INACTIVA));

        assertThatThrownBy(() -> servicio.reenviarContrasenaTemporal(3L))
            .satisfies(t -> assertEstado(t, HttpStatus.CONFLICT));
    }

    @Test
    void reenviarContrasenaTemporal_inexistenteEsNoEncontrado() {
        when(cuentaRepository.findByIdAndEmpresaIdAndRol(3L, EMPRESA, RolCuenta.REPRESENTANTE))
            .thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.reenviarContrasenaTemporal(3L))
            .satisfies(t -> assertEstado(t, HttpStatus.NOT_FOUND));
    }

    // ---------- activar / desactivar ----------

    @Test
    void activarRepresentante_sinIngresosPreviosQuedaPendiente() {
        Cuenta rep = cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.INACTIVA);
        existeRepresentante(rep);

        CuentaDTO dto = servicio.activarRepresentante(3L);

        assertThat(dto.estado()).isEqualTo(EstadoCuenta.PENDIENTE);
    }

    @Test
    void activarRepresentante_conIngresosPreviosQuedaActivo() {
        Cuenta rep = cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.INACTIVA);
        rep.setUltimoIngresoEn(OffsetDateTime.now().minusDays(2));
        existeRepresentante(rep);

        assertThat(servicio.activarRepresentante(3L).estado()).isEqualTo(EstadoCuenta.ACTIVA);
    }

    @Test
    void activarRepresentante_yaActivoEsConflicto() {
        existeRepresentante(cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA));

        assertThatThrownBy(() -> servicio.activarRepresentante(3L))
            .satisfies(t -> assertEstado(t, HttpStatus.CONFLICT));
    }

    @Test
    void activarRepresentante_inexistenteEsNoEncontrado() {
        when(cuentaRepository.findByIdAndEmpresaIdAndRol(3L, EMPRESA, RolCuenta.REPRESENTANTE))
            .thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.activarRepresentante(3L))
            .satisfies(t -> assertEstado(t, HttpStatus.NOT_FOUND));
    }

    @Test
    void desactivarRepresentante_loDejaInactivo() {
        existeRepresentante(cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA));

        assertThat(servicio.desactivarRepresentante(3L).estado()).isEqualTo(EstadoCuenta.INACTIVA);
    }

    @Test
    void desactivarRepresentante_yaDesactivadoEsConflicto() {
        existeRepresentante(cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.INACTIVA));

        assertThatThrownBy(() -> servicio.desactivarRepresentante(3L))
            .satisfies(t -> assertEstado(t, HttpStatus.CONFLICT));
    }

    @Test
    void desactivarRepresentante_inexistenteEsNoEncontrado() {
        when(cuentaRepository.findByIdAndEmpresaIdAndRol(3L, EMPRESA, RolCuenta.REPRESENTANTE))
            .thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.desactivarRepresentante(3L))
            .satisfies(t -> assertEstado(t, HttpStatus.NOT_FOUND));
    }

    // ---------- actualizar ----------

    @Test
    void actualizarRepresentante_sinNingunCampoEsPeticionIncorrecta() {
        assertThatThrownBy(() -> servicio.actualizarRepresentante(3L, new ActualizarRepresentanteDTO(null, null, 1)))
            .satisfies(t -> assertEstado(t, HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> servicio.actualizarRepresentante(3L, null))
            .satisfies(t -> assertEstado(t, HttpStatus.BAD_REQUEST));
    }

    @Test
    void actualizarRepresentante_inexistenteEsNoEncontrado() {
        when(cuentaRepository.findByIdAndEmpresaIdAndRol(3L, EMPRESA, RolCuenta.REPRESENTANTE))
            .thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.actualizarRepresentante(3L, new ActualizarRepresentanteDTO("Ana", null, 1)))
            .satisfies(t -> assertEstado(t, HttpStatus.NOT_FOUND));
    }

    @Test
    void actualizarRepresentante_conVersionDistintaEsConflicto() {
        existeRepresentante(cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA));

        assertThatThrownBy(() -> servicio.actualizarRepresentante(3L, new ActualizarRepresentanteDTO("Ana", null, 9)))
            .satisfies(t -> assertEstado(t, HttpStatus.CONFLICT));
    }

    @Test
    void actualizarRepresentante_cambiaElNombre() {
        Cuenta rep = cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA);
        existeRepresentante(rep);

        CuentaDTO dto = servicio.actualizarRepresentante(3L, new ActualizarRepresentanteDTO("  Nuevo Nombre ", null, 1));

        assertThat(dto.nombreCompleto()).isEqualTo("Nuevo Nombre");
        assertThat(rep.getActualizadoEn()).isNotNull();
    }

    @Test
    void actualizarRepresentante_validaLargoDelNombre() {
        existeRepresentante(cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA));

        assertThatThrownBy(() -> servicio.actualizarRepresentante(3L, new ActualizarRepresentanteDTO(" A ", null, 1)))
            .satisfies(t -> assertEstado(t, HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> servicio.actualizarRepresentante(3L,
            new ActualizarRepresentanteDTO("x".repeat(101), null, 1)))
            .satisfies(t -> assertEstado(t, HttpStatus.BAD_REQUEST));
    }

    @Test
    void actualizarRepresentante_validaElCorreo() {
        existeRepresentante(cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA));

        assertThatThrownBy(() -> servicio.actualizarRepresentante(3L, new ActualizarRepresentanteDTO(null, "   ", 1)))
            .satisfies(t -> assertEstado(t, HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> servicio.actualizarRepresentante(3L,
            new ActualizarRepresentanteDTO(null, "a".repeat(250) + "@x.com", 1)))
            .satisfies(t -> assertEstado(t, HttpStatus.BAD_REQUEST));
    }

    @Test
    void actualizarRepresentante_conCorreoDeOtraCuentaEsConflicto() {
        existeRepresentante(cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA));
        when(cuentaRepository.existsByCorreoIgnoreCase("otro@x.com")).thenReturn(true);

        assertThatThrownBy(() -> servicio.actualizarRepresentante(3L,
            new ActualizarRepresentanteDTO(null, "OTRO@x.com", 1)))
            .satisfies(t -> assertEstado(t, HttpStatus.CONFLICT));
    }

    @Test
    void actualizarRepresentante_sinCambiosNoGuarda() {
        Cuenta rep = cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA);
        existeRepresentante(rep);

        CuentaDTO dto = servicio.actualizarRepresentante(3L,
            new ActualizarRepresentanteDTO(rep.getNombreCompleto(), rep.getCorreo(), 1));

        assertThat(dto.id()).isEqualTo(3L);
        verify(cuentaRepository, never()).saveAndFlush(any());
    }

    @Test
    void actualizarRepresentante_cambiarCorreoDeUnPendienteConClaveTemporalLaRegeneraYLaEnvia() {
        Cuenta rep = cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.PENDIENTE);
        rep.setContrasenaHash("hash");
        rep.setDebeCambiarContrasena(true);
        existeRepresentante(rep);
        when(contrasenaTemporalService.asignar(rep)).thenReturn("Temp#2");
        when(correoService.enviarContrasenaTemporal(anyString(), anyString(), anyString(), any())).thenReturn(true);

        CuentaDTO dto = servicio.actualizarRepresentante(3L,
            new ActualizarRepresentanteDTO(null, "nuevo@x.com", 1));

        assertThat(dto.correo()).isEqualTo("nuevo@x.com");
        assertThat(dto.correoEnviado()).isTrue();
    }

    @Test
    void actualizarRepresentante_cambiarCorreoDeUnActivoNoEnviaNada() {
        Cuenta rep = cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA);
        existeRepresentante(rep);

        CuentaDTO dto = servicio.actualizarRepresentante(3L,
            new ActualizarRepresentanteDTO(null, "nuevo@x.com", 1));

        assertThat(dto.correo()).isEqualTo("nuevo@x.com");
        verify(correoService, never()).enviarContrasenaTemporal(any(), any(), any(), any());
    }

    @Test
    void actualizarRepresentante_siLaBaseRechazaElGuardadoEsConflicto() {
        existeRepresentante(cuenta(3L, RolCuenta.REPRESENTANTE, EstadoCuenta.ACTIVA));
        when(cuentaRepository.saveAndFlush(any(Cuenta.class))).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> servicio.actualizarRepresentante(3L,
            new ActualizarRepresentanteDTO("Otro Nombre", null, 1)))
            .satisfies(t -> assertEstado(t, HttpStatus.CONFLICT));
    }
}
