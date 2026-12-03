package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.enums.EstadoCuenta;
import com.eduardo.vozclientebackend.enums.RolCuenta;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.repository.CuentaRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** El correo de recuperación sale solo después de confirmar la transacción; y limpieza del límite. */
class RecuperacionContrasenaAdicionalTest {

    private static final Instant AHORA = Instant.parse("2026-12-01T15:00:00Z");

    private CuentaRepository cuentaRepository;
    private CorreoService correoService;
    private List<Runnable> pendientes;
    private RecuperacionContrasenaService servicio;

    @BeforeEach
    void preparar() {
        cuentaRepository = mock(CuentaRepository.class);
        correoService = mock(CorreoService.class);
        pendientes = new ArrayList<>();
        Executor ejecutor = pendientes::add;
        Clock reloj = Clock.fixed(AHORA, ZoneOffset.UTC);
        servicio = new RecuperacionContrasenaService(cuentaRepository,
            new ContrasenaTemporalService(new BCryptPasswordEncoder(4), reloj), correoService, reloj, ejecutor);

        Cuenta c = new Cuenta();
        c.setId(5L);
        c.setCorreo("ana@x.com");
        c.setNombreCompleto("Ana");
        c.setRol(RolCuenta.REPRESENTANTE);
        c.setEstado(EstadoCuenta.ACTIVA);
        when(cuentaRepository.buscarPorCorreo("ana@x.com")).thenReturn(Optional.of(c));
    }

    @AfterEach
    void limpiar() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void dentroDeUnaTransaccionElCorreoSaleSoloAlConfirmar() {
        when(correoService.enviarRecuperacionContrasena(anyString(), anyString(), anyString(), any())).thenReturn(true);
        TransactionSynchronizationManager.initSynchronization();

        servicio.solicitar("ana@x.com");

        assertThat(pendientes).isEmpty();
        List<TransactionSynchronization> sincronizaciones = TransactionSynchronizationManager.getSynchronizations();
        assertThat(sincronizaciones).hasSize(1);

        sincronizaciones.get(0).afterCommit();
        assertThat(pendientes).hasSize(1);
        verify(correoService, never()).enviarRecuperacionContrasena(anyString(), anyString(), anyString(), any());

        pendientes.get(0).run();
        verify(correoService).enviarRecuperacionContrasena(anyString(), anyString(), anyString(), any());
    }

    @Test
    void siElEnvioFallaSoloSeRegistraYNoSePropaga() {
        when(correoService.enviarRecuperacionContrasena(anyString(), anyString(), anyString(), any())).thenReturn(false);

        servicio.solicitar("ana@x.com");

        assertThat(pendientes).hasSize(1);
        pendientes.get(0).run();
        verify(correoService).enviarRecuperacionContrasena(anyString(), anyString(), anyString(), any());
    }

    @Test
    void sinCorreoNuloNoHaceNada() {
        servicio.solicitar(null);

        verify(cuentaRepository, never()).buscarPorCorreo(anyString());
        assertThat(pendientes).isEmpty();
    }

    @Test
    void laVentanaSeVaciaConElTiempo() {
        Instant[] ahora = {AHORA};
        Clock reloj = new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return ahora[0];
            }
        };
        RecuperacionContrasenaService s = new RecuperacionContrasenaService(cuentaRepository,
            new ContrasenaTemporalService(new BCryptPasswordEncoder(4), reloj), correoService, reloj, pendientes::add);

        for (int i = 0; i < RecuperacionContrasenaService.MAXIMO_SOLICITUDES; i++) {
            assertThat(s.permitir("a@x.com")).isTrue();
        }
        assertThat(s.permitir("a@x.com")).isFalse();

        ahora[0] = AHORA.plus(RecuperacionContrasenaService.VENTANA).plusSeconds(1);
        assertThat(s.permitir("a@x.com")).isTrue();
    }

    @Test
    void conMuchosCorreosDistintosSeLimpianLosRegistrosVencidos() {
        for (int i = 0; i < 10_002; i++) {
            servicio.permitir("persona" + i + "@x.com");
        }

        assertThat(servicio.permitir("persona0@x.com")).isTrue();
    }
}
