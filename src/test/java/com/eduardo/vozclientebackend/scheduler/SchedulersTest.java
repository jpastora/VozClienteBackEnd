package com.eduardo.vozclientebackend.scheduler;

import com.eduardo.vozclientebackend.service.EntrevistaService;
import com.eduardo.vozclientebackend.service.GrabacionService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas de las tareas programadas de limpieza. */
@ExtendWith(MockitoExtension.class)
class SchedulersTest {

    @Mock private EntrevistaService entrevistaService;
    @Mock private GrabacionService grabacionService;

    @Test
    void entrevistaScheduler_cierraLasHuerfanasDeMasDeSieteDias() {
        EntrevistaScheduler scheduler = new EntrevistaScheduler(entrevistaService);

        scheduler.limpiarAlIniciarServidor();
        scheduler.limpiarEntrevistasZombies();

        verify(entrevistaService, org.mockito.Mockito.times(2)).cerrarEntrevistasHuerfanas(10080);
    }

    @Test
    void grabacionScheduler_cierraCadaGrabacionInactiva() {
        GrabacionScheduler scheduler = new GrabacionScheduler(grabacionService);
        ReflectionTestUtils.setField(scheduler, "inactividadSegundos", 60L);
        when(grabacionService.entrevistasConGrabacionInactiva(Duration.ofSeconds(60))).thenReturn(List.of(1L, 2L));

        scheduler.alIniciarServidor();

        verify(grabacionService).cerrarPorInactividad(1L);
        verify(grabacionService).cerrarPorInactividad(2L);
    }

    @Test
    void grabacionScheduler_unFalloNoImpideCerrarLasDemas() {
        GrabacionScheduler scheduler = new GrabacionScheduler(grabacionService);
        ReflectionTestUtils.setField(scheduler, "inactividadSegundos", 30L);
        when(grabacionService.entrevistasConGrabacionInactiva(Duration.ofSeconds(30))).thenReturn(List.of(1L, 2L));
        doThrow(new IllegalStateException("falla")).when(grabacionService).cerrarPorInactividad(1L);

        scheduler.cerrarGrabacionesInactivas();

        verify(grabacionService).cerrarPorInactividad(2L);
    }

    @Test
    void grabacionScheduler_sinInactivasNoCierraNada() {
        GrabacionScheduler scheduler = new GrabacionScheduler(grabacionService);
        ReflectionTestUtils.setField(scheduler, "inactividadSegundos", 60L);
        when(grabacionService.entrevistasConGrabacionInactiva(Duration.ofSeconds(60))).thenReturn(List.of());

        scheduler.cerrarGrabacionesInactivas();

        verify(grabacionService, never()).cerrarPorInactividad(anyLong());
    }
}
