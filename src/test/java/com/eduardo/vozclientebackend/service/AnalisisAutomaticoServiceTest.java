package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.enums.EstadoAnalisis;
import com.eduardo.vozclientebackend.enums.EstadoTranscripcion;
import com.eduardo.vozclientebackend.models.Analisis;
import com.eduardo.vozclientebackend.models.Transcripcion;
import com.eduardo.vozclientebackend.repository.AnalisisRepository;
import com.eduardo.vozclientebackend.repository.TranscripcionRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas de la puesta en cola y de la recuperación de análisis automáticos. */
@ExtendWith(MockitoExtension.class)
class AnalisisAutomaticoServiceTest {

    @Mock private AnalisisService analisisService;
    @Mock private AnalisisRepository analisisRepository;
    @Mock private TranscripcionRepository transcripcionRepository;
    @Mock private ColaAnalisis cola;

    private AnalisisAutomaticoService servicio;

    @BeforeEach
    void preparar() {
        servicio = new AnalisisAutomaticoService(analisisService, analisisRepository, transcripcionRepository, cola);
        ReflectionTestUtils.setField(servicio, "autoHabilitado", true);
        ReflectionTestUtils.setField(servicio, "maxIntentos", 3);
        ReflectionTestUtils.setField(servicio, "esperaReintentoSegundos", 60L);
        lenient().when(cola.encolar(any(), any())).thenReturn(true);
    }

    /** Pide el análisis y devuelve el procesador que se le entregó a la cola, para ejecutarlo a mano. */
    private Consumer<Long> procesador() {
        servicio.solicitarAutomatico(5L);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Consumer<Long>> captor = ArgumentCaptor.forClass(Consumer.class);
        verify(cola).encolar(eq(5L), captor.capture());
        return captor.getValue();
    }

    private static Transcripcion transcripcion(EstadoTranscripcion estado, String texto) {
        Transcripcion t = new Transcripcion();
        t.setId(5L);
        t.setEstado(estado);
        t.setTexto(texto);
        return t;
    }

    private static Analisis analisis(Long transcripcionId, EstadoAnalisis estado, int intentos,
                                     OffsetDateTime actualizadoEn) {
        Analisis a = new Analisis();
        a.setTranscripcionId(transcripcionId);
        a.setEstado(estado);
        a.setIntentos((short) intentos);
        a.setActualizadoEn(actualizadoEn);
        return a;
    }

    // ---------- solicitar ----------

    @Test
    void solicitarAutomatico_deshabilitadoNoEncola() {
        ReflectionTestUtils.setField(servicio, "autoHabilitado", false);

        servicio.solicitarAutomatico(5L);

        verify(cola, never()).encolar(any(), any());
    }

    @Test
    void solicitarAutomatico_siLaColaFallaNoPropagaElError() {
        when(cola.encolar(any(), any())).thenThrow(new IllegalStateException("cola rota"));

        servicio.solicitarAutomatico(5L);
    }

    @Test
    void solicitarAutomatico_siLaColaLoRechazaNoHaceMas() {
        when(cola.encolar(any(), any())).thenReturn(false);

        servicio.solicitarAutomatico(5L);

        verify(cola).encolar(eq(5L), any());
    }

    // ---------- procesar (a través del procesador que recibe la cola) ----------

    @Test
    void procesar_ignoraTranscripcionesInexistentesIncompletasOSinTexto() {
        Consumer<Long> p = procesador();
        when(transcripcionRepository.findById(5L))
            .thenReturn(Optional.empty())
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.PENDIENTE, "t")))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.COMPLETADA, " ")))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.COMPLETADA, null)));

        p.accept(5L);
        p.accept(5L);
        p.accept(5L);
        p.accept(5L);

        verify(analisisService, never()).procesarAnalisis(any());
    }

    @Test
    void procesar_sinAnalisisPrevioLoEjecuta() {
        Consumer<Long> p = procesador();
        when(transcripcionRepository.findById(5L))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.COMPLETADA, "texto")));
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.empty());

        p.accept(5L);

        verify(analisisService).procesarAnalisis(5L);
    }

    @Test
    void procesar_noRepiteUnAnalisisCompletado() {
        Consumer<Long> p = procesador();
        when(transcripcionRepository.findById(5L))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.COMPLETADA, "texto")));
        when(analisisRepository.findByTranscripcionId(5L))
            .thenReturn(Optional.of(analisis(5L, EstadoAnalisis.COMPLETADA, 1, null)));

        p.accept(5L);

        verify(analisisService, never()).procesarAnalisis(any());
    }

    @Test
    void procesar_noSuperaElMaximoDeIntentos() {
        Consumer<Long> p = procesador();
        when(transcripcionRepository.findById(5L))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.COMPLETADA, "texto")));
        when(analisisRepository.findByTranscripcionId(5L))
            .thenReturn(Optional.of(analisis(5L, EstadoAnalisis.PENDIENTE, 3, null)));

        p.accept(5L);

        verify(analisisService, never()).procesarAnalisis(any());
    }

    @Test
    void procesar_unErrorRecienteEsperaAntesDeReintentar() {
        Consumer<Long> p = procesador();
        when(transcripcionRepository.findById(5L))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.COMPLETADA, "texto")));
        when(analisisRepository.findByTranscripcionId(5L))
            .thenReturn(Optional.of(analisis(5L, EstadoAnalisis.CON_ERROR, 1, OffsetDateTime.now())));

        p.accept(5L);

        verify(analisisService, never()).procesarAnalisis(any());
    }

    @Test
    void procesar_unErrorViejoOSinFechaSeReintenta() {
        Consumer<Long> p = procesador();
        when(transcripcionRepository.findById(5L))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.COMPLETADA, "texto")));
        when(analisisRepository.findByTranscripcionId(5L))
            .thenReturn(Optional.of(analisis(5L, EstadoAnalisis.CON_ERROR, 1, OffsetDateTime.now().minusMinutes(5))))
            .thenReturn(Optional.of(analisis(5L, EstadoAnalisis.CON_ERROR, 1, null)));

        p.accept(5L);
        p.accept(5L);

        verify(analisisService, org.mockito.Mockito.times(2)).procesarAnalisis(5L);
    }

    @Test
    void procesar_unaExcepcionDelAnalisisNoSePropaga() {
        Consumer<Long> p = procesador();
        when(transcripcionRepository.findById(5L))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.COMPLETADA, "texto")));
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.empty());
        when(analisisService.procesarAnalisis(5L)).thenThrow(new IllegalStateException("falla"));

        p.accept(5L);
    }

    // ---------- recuperación ----------

    @Test
    void recuperarAlArrancar_deshabilitadoNoHaceNada() {
        ReflectionTestUtils.setField(servicio, "autoHabilitado", false);

        servicio.recuperarAlArrancar();
        servicio.recuperarPendientes();

        verify(transcripcionRepository, never()).buscarIdsSinAnalisis(any());
    }

    @Test
    void recuperarPendientes_encolaTodoLoQueQuedoSinTerminar() {
        when(transcripcionRepository.buscarIdsSinAnalisis(EstadoTranscripcion.COMPLETADA)).thenReturn(List.of(1L));
        when(analisisRepository.findByEstado(EstadoAnalisis.PENDIENTE))
            .thenReturn(List.of(analisis(2L, EstadoAnalisis.PENDIENTE, 0, null)));
        when(analisisRepository.findByEstado(EstadoAnalisis.EN_PROCESO))
            .thenReturn(List.of(analisis(3L, EstadoAnalisis.EN_PROCESO, 1, null)));
        when(analisisRepository.findByEstado(EstadoAnalisis.CON_ERROR)).thenReturn(List.of(
            analisis(4L, EstadoAnalisis.CON_ERROR, 1, OffsetDateTime.now().minusMinutes(10)),
            analisis(5L, EstadoAnalisis.CON_ERROR, 1, OffsetDateTime.now()),
            analisis(6L, EstadoAnalisis.CON_ERROR, 3, null)));

        servicio.recuperarAlArrancar();

        verify(cola).encolar(eq(1L), any());
        verify(cola).encolar(eq(2L), any());
        verify(cola).encolar(eq(3L), any());
        verify(cola).encolar(eq(4L), any());
        verify(cola, never()).encolar(eq(5L), any());
        verify(cola, never()).encolar(eq(6L), any());
    }

    @Test
    void recuperarPendientes_siLaBaseFallaNoPropagaElError() {
        when(transcripcionRepository.buscarIdsSinAnalisis(any())).thenThrow(new IllegalStateException("bd caída"));

        servicio.recuperarPendientes();
    }
}
