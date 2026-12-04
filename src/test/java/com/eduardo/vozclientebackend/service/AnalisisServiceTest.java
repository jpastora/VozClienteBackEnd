package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.AnalisisDTO;
import com.eduardo.vozclientebackend.dto.MencionCompetenciaDTO;
import com.eduardo.vozclientebackend.enums.EstadoAnalisis;
import com.eduardo.vozclientebackend.enums.EstadoTranscripcion;
import com.eduardo.vozclientebackend.enums.IntencionAnalisis;
import com.eduardo.vozclientebackend.enums.SentimientoAnalisis;
import com.eduardo.vozclientebackend.mappers.AnalisisMapper;
import com.eduardo.vozclientebackend.mappers.MencionCompetenciaMapper;
import com.eduardo.vozclientebackend.models.Analisis;
import com.eduardo.vozclientebackend.models.MencionCompetencia;
import com.eduardo.vozclientebackend.models.Transcripcion;
import com.eduardo.vozclientebackend.repository.AnalisisRepository;
import com.eduardo.vozclientebackend.repository.MencionCompetenciaRepository;
import com.eduardo.vozclientebackend.repository.TranscripcionRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas del análisis automático de la transcripción con el modelo de IA simulado. */
@ExtendWith(MockitoExtension.class)
class AnalisisServiceTest {

    @Mock private TranscripcionRepository transcripcionRepository;
    @Mock private AnalisisRepository analisisRepository;
    @Mock private MencionCompetenciaRepository mencionesRepository;

    private ChatClient.CallResponseSpec respuesta;
    private AnalisisService servicio;
    private MencionCompetenciaMapper mencionMapper;

    @BeforeEach
    void preparar() throws Exception {
        ChatClient.Builder builder = Mockito.mock(ChatClient.Builder.class);
        ChatClient chatClient = Mockito.mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec peticion =
            Mockito.mock(ChatClient.ChatClientRequestSpec.class, Mockito.RETURNS_SELF);
        respuesta = Mockito.mock(ChatClient.CallResponseSpec.class);
        lenient().when(builder.build()).thenReturn(chatClient);
        lenient().when(chatClient.prompt()).thenReturn(peticion);
        lenient().when(peticion.call()).thenReturn(respuesta);

        AnalisisMapper analisisMapper = Mappers.getMapper(AnalisisMapper.class);
        mencionMapper = Mappers.getMapper(MencionCompetenciaMapper.class);
        for (Field campo : analisisMapper.getClass().getDeclaredFields()) {
            if (campo.getType().isAssignableFrom(mencionMapper.getClass())) {
                campo.setAccessible(true);
                campo.set(analisisMapper, mencionMapper);
            }
        }

        servicio = new AnalisisService(builder, transcripcionRepository, analisisRepository, mencionesRepository,
            analisisMapper, mencionMapper);

        lenient().when(analisisRepository.save(any(Analisis.class))).thenAnswer(i -> {
            Analisis a = i.getArgument(0);
            if (a.getId() == null) {
                a.setId(77L);
            }
            return a;
        });
    }

    private static Transcripcion transcripcion(EstadoTranscripcion estado, String texto) {
        Transcripcion t = new Transcripcion();
        t.setId(5L);
        t.setEstado(estado);
        t.setTexto(texto);
        return t;
    }

    private void transcripcionLista() {
        when(transcripcionRepository.findByIdParaActualizar(5L))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.COMPLETADA, "Hola, uso la marca X")));
    }

    private void ia(AnalisisService.RespuestaAnalisisIA r) {
        when(respuesta.entity(AnalisisService.RespuestaAnalisisIA.class)).thenReturn(r);
    }

    private static AnalisisService.RespuestaAnalisisIA ok(List<AnalisisService.MencionIA> menciones) {
        return new AnalisisService.RespuestaAnalisisIA(
            IntencionAnalisis.RECOMPRARIA, SentimientoAnalisis.POSITIVO, "me gustó", menciones);
    }

    // ---------- validaciones previas ----------

    @Test
    void procesarAnalisis_sinTranscripcionFalla() {
        when(transcripcionRepository.findByIdParaActualizar(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.procesarAnalisis(5L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void procesarAnalisis_exigeTranscripcionCompletadaYConTexto() {
        when(transcripcionRepository.findByIdParaActualizar(5L))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.PENDIENTE, "texto")))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.COMPLETADA, "  ")))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.COMPLETADA, null)));

        assertThatThrownBy(() -> servicio.procesarAnalisis(5L)).hasMessageContaining("completada");
        assertThatThrownBy(() -> servicio.procesarAnalisis(5L)).hasMessageContaining("texto");
        assertThatThrownBy(() -> servicio.procesarAnalisis(5L)).hasMessageContaining("texto");
    }

    @Test
    void procesarAnalisis_siYaEstabaCompletadoDevuelveElExistenteSinLlamarALaIA() {
        transcripcionLista();
        Analisis existente = new Analisis();
        existente.setId(1L);
        existente.setTranscripcionId(5L);
        existente.setEstado(EstadoAnalisis.COMPLETADA);
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.of(existente));

        AnalisisDTO dto = servicio.procesarAnalisis(5L);

        assertThat(dto.id()).isEqualTo(1L);
        verify(analisisRepository, never()).save(any());
    }

    // ---------- flujo correcto ----------

    @Test
    void procesarAnalisis_guardaElResultadoYLasMenciones() {
        transcripcionLista();
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.empty());
        ia(ok(List.of(new AnalisisService.MencionIA("Competidor", (short) 2, "lo compara"))));

        AnalisisDTO dto = servicio.procesarAnalisis(5L);

        assertThat(dto.estado()).isEqualTo(EstadoAnalisis.COMPLETADA);
        assertThat(dto.intencion()).isEqualTo(IntencionAnalisis.RECOMPRARIA);
        assertThat(dto.sentimiento()).isEqualTo(SentimientoAnalisis.POSITIVO);
        assertThat(dto.tieneMenciones()).isTrue();
        assertThat(dto.proveedorIa()).isEqualTo("Google Gemini");
        assertThat(dto.intentos()).isEqualTo((short) 1);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<MencionCompetencia>> captor = ArgumentCaptor.forClass(List.class);
        verify(mencionesRepository).saveAll(captor.capture());
        assertThat(captor.getValue()).hasSize(1);
        assertThat(captor.getValue().get(0).getCompetidor()).isEqualTo("Competidor");
        assertThat(captor.getValue().get(0).getAnalisisId()).isEqualTo(77L);
    }

    @Test
    void procesarAnalisis_sinMencionesNoGuardaNada() {
        transcripcionLista();
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.empty());
        ia(ok(List.of()));

        AnalisisDTO dto = servicio.procesarAnalisis(5L);

        assertThat(dto.tieneMenciones()).isFalse();
        verify(mencionesRepository, never()).saveAll(any());
    }

    @Test
    void procesarAnalisis_conMencionesNulasEsValido() {
        transcripcionLista();
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.empty());
        ia(ok(null));

        assertThat(servicio.procesarAnalisis(5L).tieneMenciones()).isFalse();
    }

    @Test
    void procesarAnalisis_recortaFragmentoYContextoLargos() {
        transcripcionLista();
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.empty());
        ia(new AnalisisService.RespuestaAnalisisIA(IntencionAnalisis.NEUTRAL, SentimientoAnalisis.NEUTRO,
            "f".repeat(1500), List.of(new AnalisisService.MencionIA("Otra", (short) 1, "c".repeat(800)))));

        AnalisisDTO dto = servicio.procesarAnalisis(5L);

        assertThat(dto.fragmentoApoyo()).hasSize(1000).endsWith("...");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<MencionCompetencia>> captor = ArgumentCaptor.forClass(List.class);
        verify(mencionesRepository).saveAll(captor.capture());
        assertThat(captor.getValue().get(0).getContexto()).hasSize(500).endsWith("...");
    }

    @Test
    void procesarAnalisis_enUnReintentoBorraLasMencionesPrevias() {
        transcripcionLista();
        Analisis previo = new Analisis();
        previo.setId(9L);
        previo.setTranscripcionId(5L);
        previo.setEstado(EstadoAnalisis.CON_ERROR);
        previo.setIntentos((short) 1);
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.of(previo));
        MencionCompetencia vieja = new MencionCompetencia();
        when(mencionesRepository.findByAnalisisId(9L)).thenReturn(List.of(vieja));
        ia(ok(List.of()));

        AnalisisDTO dto = servicio.procesarAnalisis(5L);

        assertThat(dto.intentos()).isEqualTo((short) 2);
        verify(mencionesRepository).deleteAll(List.of(vieja));
    }

    // ---------- fallos de la IA ----------

    @Test
    void procesarAnalisis_conRespuestaIncompletaQuedaConError() {
        transcripcionLista();
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.empty());
        ia(new AnalisisService.RespuestaAnalisisIA(null, SentimientoAnalisis.NEUTRO, "x", List.of()));

        AnalisisDTO dto = servicio.procesarAnalisis(5L);

        assertThat(dto.estado()).isEqualTo(EstadoAnalisis.CON_ERROR);
        assertThat(dto.mensajeError()).contains("incompleto");
    }

    @Test
    void procesarAnalisis_conRespuestaNulaQuedaConError() {
        transcripcionLista();
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.empty());
        ia(null);

        assertThat(servicio.procesarAnalisis(5L).estado()).isEqualTo(EstadoAnalisis.CON_ERROR);
    }

    @Test
    void procesarAnalisis_conMencionInvalidaQuedaConError() {
        transcripcionLista();
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.empty());
        ia(ok(List.of(new AnalisisService.MencionIA(" ", (short) 1, "x"))));
        assertThat(servicio.procesarAnalisis(5L).mensajeError()).contains("mención");
    }

    @Test
    void procesarAnalisis_validaFrecuenciaYLargoDelCompetidor() {
        when(transcripcionRepository.findByIdParaActualizar(5L))
            .thenReturn(Optional.of(transcripcion(EstadoTranscripcion.COMPLETADA, "texto")));
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.empty());
        when(respuesta.entity(AnalisisService.RespuestaAnalisisIA.class))
            .thenReturn(ok(List.of(new AnalisisService.MencionIA("A", (short) 0, "x"))))
            .thenReturn(ok(List.of(new AnalisisService.MencionIA("A", null, "x"))))
            .thenReturn(ok(List.of(new AnalisisService.MencionIA("a".repeat(101), (short) 1, "x"))))
            .thenReturn(ok(java.util.Collections.singletonList(null)));

        for (int i = 0; i < 4; i++) {
            assertThat(servicio.procesarAnalisis(5L).estado()).isEqualTo(EstadoAnalisis.CON_ERROR);
        }
    }

    @Test
    void procesarAnalisis_siLaIALanzaUnaExcepcionRecortaElMensaje() {
        transcripcionLista();
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.empty());
        when(respuesta.entity(AnalisisService.RespuestaAnalisisIA.class))
            .thenThrow(new RuntimeException("e".repeat(700)));

        AnalisisDTO dto = servicio.procesarAnalisis(5L);

        assertThat(dto.estado()).isEqualTo(EstadoAnalisis.CON_ERROR);
        assertThat(dto.mensajeError()).hasSize(500).endsWith("...");
    }

    @Test
    void procesarAnalisis_siLaIALanzaUnaExcepcionSinMensajeSeGuardaNulo() {
        transcripcionLista();
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.empty());
        when(respuesta.entity(AnalisisService.RespuestaAnalisisIA.class)).thenThrow(new RuntimeException());

        assertThat(servicio.procesarAnalisis(5L).mensajeError()).isNull();
    }

    // ---------- consultas ----------

    @Test
    void obtenerAnalisis_devuelveOFalla() {
        Analisis a = new Analisis();
        a.setId(1L);
        a.setTranscripcionId(5L);
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.of(a));
        when(analisisRepository.findByTranscripcionId(6L)).thenReturn(Optional.empty());

        assertThat(servicio.obtenerAnalisis(5L).id()).isEqualTo(1L);
        assertThatThrownBy(() -> servicio.obtenerAnalisis(6L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void obtenerMencionesPorTranscripcion_devuelveLasDelAnalisis() {
        MencionCompetencia m = new MencionCompetencia();
        m.setId(1L);
        m.setCompetidor("X");
        m.setFrecuencia((short) 3);
        Analisis a = new Analisis();
        a.setMenciones(List.of(m));
        when(analisisRepository.findByTranscripcionId(5L)).thenReturn(Optional.of(a));
        when(analisisRepository.findByTranscripcionId(6L)).thenReturn(Optional.empty());

        List<MencionCompetenciaDTO> dtos = servicio.obtenerMencionesPorTranscripcion(5L);

        assertThat(dtos).extracting(MencionCompetenciaDTO::competidor).containsExactly("X");
        assertThatThrownBy(() -> servicio.obtenerMencionesPorTranscripcion(6L))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
