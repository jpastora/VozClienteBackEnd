package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.TranscripcionDTO;
import com.eduardo.vozclientebackend.enums.EstadoGrabacion;
import com.eduardo.vozclientebackend.enums.EstadoTranscripcion;
import com.eduardo.vozclientebackend.exceptions.GrabacionEstadoInvalidoException;
import com.eduardo.vozclientebackend.mappers.TranscripcionMapper;
import com.eduardo.vozclientebackend.models.Grabacion;
import com.eduardo.vozclientebackend.models.Transcripcion;
import com.eduardo.vozclientebackend.repository.GrabacionRepository;
import com.eduardo.vozclientebackend.repository.TranscripcionRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.restclient.RestTemplateBuilder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas de la transcripción con la API de Whisper simulada. */
@ExtendWith(MockitoExtension.class)
class TranscripcionServiceTest {

    private static final String URL = "http://whisper.test/transcribir";

    @TempDir Path carpeta;

    @Mock private TranscripcionRepository transcripcionRepository;
    @Mock private GrabacionRepository grabacionRepository;
    @Mock private ColaTranscripcion cola;
    @Mock private AnalisisAutomaticoService analisisAutomaticoService;
    @Mock private PlatformTransactionManager transactionManager;
    @Mock private RestTemplate restTemplate;

    private final TranscripcionMapper mapper = Mappers.getMapper(TranscripcionMapper.class);
    private TranscripcionService servicio;

    @BeforeEach
    void preparar() {
        servicio = new TranscripcionService(transcripcionRepository, grabacionRepository, mapper,
            new RestTemplateBuilder(), cola, analisisAutomaticoService, transactionManager);
        ReflectionTestUtils.setField(servicio, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(servicio, "whisperApiUrl", URL);
        ReflectionTestUtils.setField(servicio, "autoHabilitada", true);
        ReflectionTestUtils.setField(servicio, "maxIntentos", 3);
        ReflectionTestUtils.setField(servicio, "esperaReintentoSegundos", 30L);
        lenient().when(transcripcionRepository.save(any(Transcripcion.class))).thenAnswer(i -> {
            Transcripcion t = i.getArgument(0);
            if (t.getId() == null) {
                t.setId(50L);
            }
            return t;
        });
    }

    @AfterEach
    void limpiarSincronizacion() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private static Transcripcion transcripcion(Long id, Long grabacionId, EstadoTranscripcion estado, int intentos) {
        Transcripcion t = new Transcripcion();
        t.setId(id);
        t.setGrabacionId(grabacionId);
        t.setEstado(estado);
        t.setIntentos(intentos);
        return t;
    }

    private Grabacion grabacionConAudio() throws Exception {
        Path audio = carpeta.resolve("audio.webm");
        Files.writeString(audio, "audio");
        Grabacion g = new Grabacion();
        g.setId(30L);
        g.setRutaCanalCliente(audio.toString());
        g.setEstado(EstadoGrabacion.COMPLETADA);
        return g;
    }

    private void listaParaProcesar(Transcripcion t, Grabacion g) {
        when(transcripcionRepository.findById(t.getId())).thenReturn(Optional.of(t));
        when(grabacionRepository.findById(t.getGrabacionId())).thenReturn(Optional.of(g));
    }

    private void whisperResponde(ResponseEntity<String> r) {
        when(restTemplate.postForEntity(eq(URL), any(), eq(String.class))).thenReturn(r);
    }

    // ---------- solicitar ----------

    @Test
    void solicitarTranscripcion_conGrabacionInexistenteFalla() {
        when(grabacionRepository.findById(30L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.solicitarTranscripcion(30L)).hasMessageContaining("no encontrada");
    }

    @Test
    void solicitarTranscripcion_conGrabacionEnCursoFalla() {
        Grabacion g = new Grabacion();
        g.setEstado(EstadoGrabacion.GRABANDO);
        when(grabacionRepository.findById(30L)).thenReturn(Optional.of(g));

        assertThatThrownBy(() -> servicio.solicitarTranscripcion(30L))
            .isInstanceOf(GrabacionEstadoInvalidoException.class);
    }

    @Test
    void solicitarTranscripcion_nuevaQuedaPendienteYSeEncola() {
        Grabacion g = new Grabacion();
        g.setEstado(EstadoGrabacion.COMPLETADA);
        when(grabacionRepository.findById(30L)).thenReturn(Optional.of(g));
        when(transcripcionRepository.findByGrabacionId(30L)).thenReturn(Optional.empty());

        TranscripcionDTO dto = servicio.solicitarTranscripcion(30L);

        assertThat(dto.estado()).isEqualTo(EstadoTranscripcion.PENDIENTE);
        assertThat(dto.intentos()).isZero();
        verify(cola).encolar(eq(50L), any());
    }

    @Test
    void solicitarTranscripcion_desdeUnErrorReiniciaLosIntentos() {
        Grabacion g = new Grabacion();
        g.setEstado(EstadoGrabacion.COMPLETADA);
        Transcripcion previa = transcripcion(8L, 30L, EstadoTranscripcion.CON_ERROR, 3);
        previa.setMensajeError("falló");
        when(grabacionRepository.findById(30L)).thenReturn(Optional.of(g));
        when(transcripcionRepository.findByGrabacionId(30L)).thenReturn(Optional.of(previa));

        TranscripcionDTO dto = servicio.solicitarTranscripcion(30L);

        assertThat(dto.intentos()).isZero();
        assertThat(dto.mensajeError()).isNull();
        assertThat(dto.estado()).isEqualTo(EstadoTranscripcion.PENDIENTE);
    }

    @Test
    void solicitarTranscripcion_siYaEstaEnProcesoOCompletadaFalla() {
        Grabacion g = new Grabacion();
        g.setEstado(EstadoGrabacion.COMPLETADA);
        when(grabacionRepository.findById(30L)).thenReturn(Optional.of(g));
        when(transcripcionRepository.findByGrabacionId(30L))
            .thenReturn(Optional.of(transcripcion(8L, 30L, EstadoTranscripcion.EN_PROCESO, 1)))
            .thenReturn(Optional.of(transcripcion(8L, 30L, EstadoTranscripcion.COMPLETADA, 1)));

        assertThatThrownBy(() -> servicio.solicitarTranscripcion(30L)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> servicio.solicitarTranscripcion(30L)).isInstanceOf(IllegalStateException.class);
    }

    // ---------- automática ----------

    @Test
    void solicitarAutomatica_deshabilitadaNoHaceNada() {
        ReflectionTestUtils.setField(servicio, "autoHabilitada", false);

        servicio.solicitarAutomatica(30L);

        verify(transcripcionRepository, never()).existsByGrabacionId(any());
    }

    @Test
    void solicitarAutomatica_sinTransaccionCreaYEncolaDeInmediato() {
        when(transcripcionRepository.existsByGrabacionId(30L)).thenReturn(false);

        servicio.solicitarAutomatica(30L);

        verify(transcripcionRepository).save(any(Transcripcion.class));
        verify(cola).encolar(eq(50L), any());
    }

    @Test
    void solicitarAutomatica_siYaExisteTranscripcionNoLaPisa() {
        when(transcripcionRepository.existsByGrabacionId(30L)).thenReturn(true);

        servicio.solicitarAutomatica(30L);

        verify(transcripcionRepository, never()).save(any());
        verify(cola, never()).encolar(any(), any());
    }

    @Test
    void solicitarAutomatica_conTransaccionEnCursoEsperaAlCommit() {
        when(transcripcionRepository.existsByGrabacionId(30L)).thenReturn(false);
        TransactionSynchronizationManager.initSynchronization();

        servicio.solicitarAutomatica(30L);
        verify(cola, never()).encolar(any(), any());

        for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) {
            s.afterCommit();
        }
        verify(cola).encolar(eq(50L), any());
    }

    @Test
    void solicitarAutomatica_loQueFalleNoSePropaga() {
        when(transcripcionRepository.existsByGrabacionId(30L))
            .thenThrow(new DataIntegrityViolationException("simultánea"))
            .thenThrow(new IllegalStateException("otra falla"));

        servicio.solicitarAutomatica(30L);
        servicio.solicitarAutomatica(30L);

        verify(cola, never()).encolar(any(), any());
    }

    // ---------- recuperación ----------

    @Test
    void recuperarGrabacionesSinTranscripcion_encolaLasQueDevuelveLaConsulta() {
        doReturn(List.of(2L)).when(grabacionRepository).buscarIdsSinTranscripcion(any());
        servicio.recuperarGrabacionesSinTranscripcion();

        verify(grabacionRepository).buscarIdsSinTranscripcion(EstadoGrabacion.COMPLETADA);
        verify(cola).encolar(eq(50L), any());
    }

    @Test
    void recuperarGrabacionesSinTranscripcion_deshabilitadaOConFalla() {
        when(grabacionRepository.buscarIdsSinTranscripcion(any())).thenThrow(new IllegalStateException("bd"));
        servicio.recuperarGrabacionesSinTranscripcion();

        ReflectionTestUtils.setField(servicio, "autoHabilitada", false);
        servicio.recuperarGrabacionesSinTranscripcion();

        verify(grabacionRepository, times(1)).buscarIdsSinTranscripcion(any());
    }

    @Test
    void recuperarPendientes_devuelveLasInterrumpidasAPendienteYReencolaEnOrden() {
        Transcripcion interrumpida = transcripcion(2L, 20L, EstadoTranscripcion.EN_PROCESO, 1);
        Transcripcion otra = transcripcion(3L, 30L, EstadoTranscripcion.PENDIENTE, 0);
        when(transcripcionRepository.findByEstado(EstadoTranscripcion.EN_PROCESO)).thenReturn(List.of(interrumpida));
        when(transcripcionRepository.findByEstado(EstadoTranscripcion.PENDIENTE))
            .thenReturn(List.of(otra, interrumpida));

        servicio.recuperarPendientes();

        assertThat(interrumpida.getEstado()).isEqualTo(EstadoTranscripcion.PENDIENTE);
        org.mockito.InOrder orden = org.mockito.Mockito.inOrder(cola);
        orden.verify(cola).encolar(eq(2L), any());
        orden.verify(cola).encolar(eq(3L), any());
    }

    @Test
    void recuperarPendientes_siLaBaseFallaNoPropagaElError() {
        when(transcripcionRepository.findByEstado(any())).thenThrow(new IllegalStateException("bd"));

        servicio.recuperarPendientes();
    }

    // ---------- procesar ----------

    @Test
    void procesar_ignoraInexistentesYLasQueNoEstanPendientes() {
        when(transcripcionRepository.findById(1L)).thenReturn(Optional.empty());
        when(transcripcionRepository.findById(2L))
            .thenReturn(Optional.of(transcripcion(2L, 20L, EstadoTranscripcion.COMPLETADA, 1)));

        servicio.procesar(1L);
        servicio.procesar(2L);

        verify(restTemplate, never()).postForEntity(any(String.class), any(), any(Class.class));
    }

    @Test
    void procesar_conTextoQuedaCompletadaYPideElAnalisis() throws Exception {
        Transcripcion t = transcripcion(2L, 30L, EstadoTranscripcion.PENDIENTE, 0);
        listaParaProcesar(t, grabacionConAudio());
        whisperResponde(ResponseEntity.ok("{\"texto\":\" Hola mundo \",\"idioma\":\"es\",\"probabilidadIdioma\":0.98}"));

        servicio.procesar(2L);

        assertThat(t.getEstado()).isEqualTo(EstadoTranscripcion.COMPLETADA);
        assertThat(t.getTexto()).isEqualTo("Hola mundo");
        assertThat(t.getIdiomaDetectado()).isEqualTo("es");
        assertThat(t.getProbabilidadIdioma().doubleValue()).isEqualTo(0.98);
        assertThat(t.getIntentos()).isEqualTo(1);
        verify(analisisAutomaticoService).solicitarAutomatico(2L);
    }

    @Test
    void procesar_sinTextoQuedaSinContenidoYNoPideAnalisis() throws Exception {
        Transcripcion t = transcripcion(2L, 30L, EstadoTranscripcion.PENDIENTE, 0);
        listaParaProcesar(t, grabacionConAudio());
        whisperResponde(ResponseEntity.ok("{\"texto\":\"  \"}"));

        servicio.procesar(2L);

        assertThat(t.getEstado()).isEqualTo(EstadoTranscripcion.SIN_CONTENIDO);
        assertThat(t.getTexto()).isNull();
        assertThat(t.getIdiomaDetectado()).isEqualTo("es");
        verify(analisisAutomaticoService, never()).solicitarAutomatico(any());
    }

    @Test
    void procesar_conRespuestaInvalidaQuedaConError() throws Exception {
        Transcripcion t = transcripcion(2L, 30L, EstadoTranscripcion.PENDIENTE, 0);
        listaParaProcesar(t, grabacionConAudio());
        whisperResponde(ResponseEntity.status(HttpStatus.ACCEPTED).build());

        servicio.procesar(2L);

        assertThat(t.getEstado()).isEqualTo(EstadoTranscripcion.CON_ERROR);
        assertThat(t.getMensajeError()).contains("inválida");
    }

    @Test
    void procesar_sinGrabacionOSinRutaOSinArchivoQuedaConError() throws Exception {
        Transcripcion sinGrabacion = transcripcion(1L, 31L, EstadoTranscripcion.PENDIENTE, 0);
        when(transcripcionRepository.findById(1L)).thenReturn(Optional.of(sinGrabacion));
        when(grabacionRepository.findById(31L)).thenReturn(Optional.empty());

        Transcripcion sinRuta = transcripcion(2L, 32L, EstadoTranscripcion.PENDIENTE, 0);
        Grabacion gSinRuta = new Grabacion();
        listaParaProcesar(sinRuta, gSinRuta);

        Transcripcion sinArchivo = transcripcion(3L, 33L, EstadoTranscripcion.PENDIENTE, 0);
        Grabacion gSinArchivo = new Grabacion();
        gSinArchivo.setRutaCanalCliente(carpeta.resolve("no-existe.webm").toString());
        listaParaProcesar(sinArchivo, gSinArchivo);

        servicio.procesar(1L);
        servicio.procesar(2L);
        servicio.procesar(3L);

        assertThat(sinGrabacion.getMensajeError()).contains("no encontrada");
        assertThat(sinRuta.getMensajeError()).contains("ruta");
        assertThat(sinArchivo.getMensajeError()).contains("no existe");
        assertThat(List.of(sinGrabacion, sinRuta, sinArchivo))
            .allMatch(t -> t.getEstado() == EstadoTranscripcion.CON_ERROR);
    }

    @Test
    void procesar_unErrorDeCliente4xxNoSeReintenta() throws Exception {
        Transcripcion t = transcripcion(2L, 30L, EstadoTranscripcion.PENDIENTE, 0);
        listaParaProcesar(t, grabacionConAudio());
        when(restTemplate.postForEntity(eq(URL), any(), eq(String.class)))
            .thenThrow(new HttpClientErrorException(HttpStatus.BAD_REQUEST, "archivo inválido"));

        servicio.procesar(2L);

        assertThat(t.getEstado()).isEqualTo(EstadoTranscripcion.CON_ERROR);
        verify(cola, never()).encolarDespues(any(), any(), any());
    }

    @Test
    void procesar_unError5xxSeReintentaConEsperaCreciente() throws Exception {
        Transcripcion t = transcripcion(2L, 30L, EstadoTranscripcion.PENDIENTE, 1);
        listaParaProcesar(t, grabacionConAudio());
        when(restTemplate.postForEntity(eq(URL), any(), eq(String.class)))
            .thenThrow(new HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE));

        servicio.procesar(2L);

        assertThat(t.getEstado()).isEqualTo(EstadoTranscripcion.PENDIENTE);
        assertThat(t.getMensajeError()).contains("Intento 2 de 3").contains("60 s");
        verify(cola).encolarDespues(eq(2L), eq(Duration.ofSeconds(60)), any());
    }

    @Test
    void procesar_el429TambienEsTransitorio() throws Exception {
        Transcripcion t = transcripcion(2L, 30L, EstadoTranscripcion.PENDIENTE, 0);
        listaParaProcesar(t, grabacionConAudio());
        when(restTemplate.postForEntity(eq(URL), any(), eq(String.class)))
            .thenThrow(new HttpClientErrorException(HttpStatus.TOO_MANY_REQUESTS));

        servicio.procesar(2L);

        assertThat(t.getEstado()).isEqualTo(EstadoTranscripcion.PENDIENTE);
        verify(cola).encolarDespues(eq(2L), eq(Duration.ofSeconds(30)), any());
    }

    @Test
    void procesar_alAgotarLosIntentosQuedaConError() throws Exception {
        Transcripcion t = transcripcion(2L, 30L, EstadoTranscripcion.PENDIENTE, 2);
        listaParaProcesar(t, grabacionConAudio());
        when(restTemplate.postForEntity(eq(URL), any(), eq(String.class)))
            .thenThrow(new ResourceAccessException("sin conexión"));

        servicio.procesar(2L);

        assertThat(t.getEstado()).isEqualTo(EstadoTranscripcion.CON_ERROR);
        assertThat(t.getMensajeError()).contains("se agotaron los 3 intentos");
        verify(cola, never()).encolarDespues(any(), any(), any());
    }

    @Test
    void procesar_sinConexionReintentaMientrasQuedenIntentos() throws Exception {
        Transcripcion t = transcripcion(2L, 30L, EstadoTranscripcion.PENDIENTE, 0);
        listaParaProcesar(t, grabacionConAudio());
        when(restTemplate.postForEntity(eq(URL), any(), eq(String.class)))
            .thenThrow(new ResourceAccessException("sin conexión"));

        servicio.procesar(2L);

        assertThat(t.getEstado()).isEqualTo(EstadoTranscripcion.PENDIENTE);
        assertThat(t.getMensajeError()).contains("No se pudo conectar");
    }

    @Test
    void procesar_unErrorInesperadoQuedaConErrorYRecortaElMensaje() throws Exception {
        Transcripcion t = transcripcion(2L, 30L, EstadoTranscripcion.PENDIENTE, 0);
        listaParaProcesar(t, grabacionConAudio());
        when(restTemplate.postForEntity(eq(URL), any(), eq(String.class)))
            .thenThrow(new IllegalStateException("x".repeat(900)));

        servicio.procesar(2L);

        assertThat(t.getEstado()).isEqualTo(EstadoTranscripcion.CON_ERROR);
        assertThat(t.getMensajeError()).hasSize(500).endsWith("…");
    }

    @Test
    void procesar_unJsonRotoQuedaConError() throws Exception {
        Transcripcion t = transcripcion(2L, 30L, EstadoTranscripcion.PENDIENTE, 0);
        listaParaProcesar(t, grabacionConAudio());
        whisperResponde(ResponseEntity.ok("no es json {"));

        servicio.procesar(2L);

        assertThat(t.getEstado()).isEqualTo(EstadoTranscripcion.CON_ERROR);
    }

    // ---------- consultas ----------

    @Test
    void obtenerPorIdYPorGrabacion() {
        when(transcripcionRepository.findById(2L))
            .thenReturn(Optional.of(transcripcion(2L, 30L, EstadoTranscripcion.COMPLETADA, 1)));
        when(transcripcionRepository.findById(3L)).thenReturn(Optional.empty());
        when(transcripcionRepository.findByGrabacionId(30L))
            .thenReturn(Optional.of(transcripcion(2L, 30L, EstadoTranscripcion.COMPLETADA, 1)));
        when(transcripcionRepository.findByGrabacionId(31L)).thenReturn(Optional.empty());

        assertThat(servicio.obtenerPorId(2L).grabacionId()).isEqualTo(30L);
        assertThat(servicio.obtenerPorGrabacionId(30L).id()).isEqualTo(2L);
        assertThatThrownBy(() -> servicio.obtenerPorId(3L)).hasMessageContaining("no encontrada");
        assertThatThrownBy(() -> servicio.obtenerPorGrabacionId(31L)).hasMessageContaining("no encontrada");
    }
}
