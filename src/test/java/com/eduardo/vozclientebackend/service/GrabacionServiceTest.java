package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.FragmentoAckDTO;
import com.eduardo.vozclientebackend.dto.GrabacionDTO;
import com.eduardo.vozclientebackend.enums.CanalGrabacion;
import com.eduardo.vozclientebackend.enums.EstadoEntrevista;
import com.eduardo.vozclientebackend.enums.EstadoGrabacion;
import com.eduardo.vozclientebackend.exceptions.FragmentoFueraDeOrdenException;
import com.eduardo.vozclientebackend.exceptions.GrabacionEstadoInvalidoException;
import com.eduardo.vozclientebackend.mappers.GrabacionMapper;
import com.eduardo.vozclientebackend.models.Entrevista;
import com.eduardo.vozclientebackend.models.Grabacion;
import com.eduardo.vozclientebackend.repository.EntrevistaRepository;
import com.eduardo.vozclientebackend.repository.GrabacionRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas de la recepción por fragmentos y el cierre de grabaciones, usando una carpeta temporal real. */
@ExtendWith(MockitoExtension.class)
class GrabacionServiceTest {

    @TempDir Path carpeta;

    @Mock private GrabacionRepository grabacionRepository;
    @Mock private EntrevistaRepository entrevistaRepository;
    @Mock private EntrevistaService entrevistaService;
    @Mock private TranscripcionService transcripcionService;

    private final GrabacionMapper mapper = Mappers.getMapper(GrabacionMapper.class);
    private GrabacionService servicio;

    @BeforeEach
    void preparar() {
        servicio = new GrabacionService(grabacionRepository, entrevistaRepository, entrevistaService, mapper,
            transcripcionService);
        ReflectionTestUtils.setField(servicio, "baseStoragePath", carpeta.toString());
        lenient().when(grabacionRepository.save(any(Grabacion.class))).thenAnswer(i -> i.getArgument(0));
    }

    /** Grabación ya iniciada con sus dos archivos vacíos dentro de la carpeta temporal. */
    private Grabacion grabando(Long entrevistaId) throws Exception {
        Path cliente = carpeta.resolve("cliente_" + entrevistaId + ".webm");
        Path rep = carpeta.resolve("rep_" + entrevistaId + ".webm");
        Files.write(cliente, new byte[0]);
        Files.write(rep, new byte[0]);
        Grabacion g = new Grabacion();
        g.setId(100L + entrevistaId);
        g.setEntrevistaId(entrevistaId);
        g.setRutaCanalCliente(cliente.toString());
        g.setRutaCanalRepresentante(rep.toString());
        g.setEstado(EstadoGrabacion.GRABANDO);
        g.setTamanoBytes(0L);
        g.setTieneAudioCliente(true);
        g.setCreadoEn(OffsetDateTime.now().minusMinutes(10));
        g.setUltimoFragmentoEn(OffsetDateTime.now().minusMinutes(5));
        return g;
    }

    private void bloqueada(Grabacion g) {
        when(grabacionRepository.findByEntrevistaIdParaActualizar(g.getEntrevistaId())).thenReturn(Optional.of(g));
    }

    private static MockMultipartFile fragmento(String texto) {
        return new MockMultipartFile("fragmento", "f.webm", "video/webm", texto.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256(String texto) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(texto.getBytes(StandardCharsets.UTF_8)));
    }

    // ---------- init ----------

    @Test
    void init_creaLaCarpetaDeAlmacenamiento() {
        Path nueva = carpeta.resolve("sub/grabaciones");
        ReflectionTestUtils.setField(servicio, "baseStoragePath", nueva.toString());

        servicio.init();

        assertThat(nueva).isDirectory();
    }

    @Test
    void init_siNoPuedeCrearLaCarpetaFalla() throws Exception {
        Path archivo = carpeta.resolve("archivo.txt");
        Files.write(archivo, new byte[0]);
        ReflectionTestUtils.setField(servicio, "baseStoragePath", archivo.resolve("dentro").toString());

        assertThatThrownBy(() -> servicio.init()).isInstanceOf(RuntimeException.class);
    }

    // ---------- iniciar ----------

    @Test
    void iniciarGrabacion_conEntrevistaInexistenteFalla() {
        when(entrevistaRepository.existsById(1L)).thenReturn(false);

        assertThatThrownBy(() -> servicio.iniciarGrabacion(1L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void iniciarGrabacion_creaLosDosArchivosYLaDejaGrabando() {
        when(entrevistaRepository.existsById(1L)).thenReturn(true);
        when(grabacionRepository.findByEntrevistaIdParaActualizar(1L)).thenReturn(Optional.empty());

        GrabacionDTO dto = servicio.iniciarGrabacion(1L);

        assertThat(dto.estado()).isEqualTo(EstadoGrabacion.GRABANDO);
        assertThat(carpeta.resolve("entrevista_1_cliente.webm")).exists();
        assertThat(carpeta.resolve("entrevista_1_representante.webm")).exists();
    }

    @Test
    void iniciarGrabacion_esIdempotenteSiYaEstabaGrabando() throws Exception {
        Grabacion g = grabando(1L);
        when(entrevistaRepository.existsById(1L)).thenReturn(true);
        bloqueada(g);

        assertThat(servicio.iniciarGrabacion(1L).estado()).isEqualTo(EstadoGrabacion.GRABANDO);
        verify(grabacionRepository, never()).save(any());
    }

    @Test
    void iniciarGrabacion_siYaTerminoNoPermiteOtra() throws Exception {
        Grabacion g = grabando(1L);
        g.setEstado(EstadoGrabacion.COMPLETADA);
        when(entrevistaRepository.existsById(1L)).thenReturn(true);
        bloqueada(g);

        assertThatThrownBy(() -> servicio.iniciarGrabacion(1L)).isInstanceOf(GrabacionEstadoInvalidoException.class);
    }

    // ---------- fragmentos ----------

    @Test
    void recibirFragmento_validaSecuenciaYContenido() {
        assertThatThrownBy(() -> servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, -1, fragmento("a"), null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 0, null, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 0, fragmento(""), null))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void recibirFragmento_sinGrabacionIniciadaFalla() {
        when(grabacionRepository.findByEntrevistaIdParaActualizar(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 0, fragmento("a"), null))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void recibirFragmento_siLaGrabacionYaCerroFalla() throws Exception {
        Grabacion g = grabando(1L);
        g.setEstado(EstadoGrabacion.COMPLETADA);
        bloqueada(g);

        assertThatThrownBy(() -> servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 0, fragmento("a"), null))
            .isInstanceOf(GrabacionEstadoInvalidoException.class);
    }

    @Test
    void recibirFragmento_anexaEnOrdenEnElCanalDelCliente() throws Exception {
        Grabacion g = grabando(1L);
        bloqueada(g);

        FragmentoAckDTO ack0 = servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 0, fragmento("hola"), null);
        FragmentoAckDTO ack1 = servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 1, fragmento("mundo"), null);

        assertThat(ack0.ultimaSecuencia()).isZero();
        assertThat(ack1.ultimaSecuencia()).isEqualTo(1);
        assertThat(ack1.bytesConfirmados()).isEqualTo(9L);
        assertThat(Files.readString(Path.of(g.getRutaCanalCliente()))).isEqualTo("holamundo");
        assertThat(g.getTamanoBytes()).isEqualTo(9L);
    }

    @Test
    void recibirFragmento_guardaElCanalDelRepresentanteAparte() throws Exception {
        Grabacion g = grabando(1L);
        bloqueada(g);

        FragmentoAckDTO ack = servicio.recibirFragmento(1L, CanalGrabacion.REPRESENTANTE, 0, fragmento("rep"), null);

        assertThat(ack.canal()).isEqualTo(CanalGrabacion.REPRESENTANTE);
        assertThat(g.getBytesCanalRepresentante()).isEqualTo(3L);
        assertThat(g.getUltimaSecuenciaRepresentante()).isZero();
        assertThat(g.getTamanoBytes()).isZero();
        assertThat(Files.readString(Path.of(g.getRutaCanalRepresentante()))).isEqualTo("rep");
    }

    @Test
    void recibirFragmento_unReenvioSeConfirmaSinVolverAEscribir() throws Exception {
        Grabacion g = grabando(1L);
        bloqueada(g);
        servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 0, fragmento("hola"), null);

        FragmentoAckDTO ack = servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 0, fragmento("hola"), null);

        assertThat(ack.bytesConfirmados()).isEqualTo(4L);
        assertThat(Files.readString(Path.of(g.getRutaCanalCliente()))).isEqualTo("hola");
    }

    @Test
    void recibirFragmento_conSaltoDeSecuenciaPideElQueFalta() throws Exception {
        Grabacion g = grabando(1L);
        bloqueada(g);

        assertThatThrownBy(() -> servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 3, fragmento("a"), null))
            .isInstanceOfSatisfying(FragmentoFueraDeOrdenException.class,
                ex -> assertThat(ex.getSecuenciaEsperada()).isZero());
    }

    @Test
    void recibirFragmento_verificaLaHuellaCuandoViene() throws Exception {
        Grabacion g = grabando(1L);
        bloqueada(g);

        servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 0, fragmento("hola"), sha256("hola").toUpperCase());
        assertThatThrownBy(() -> servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 1, fragmento("x"), "abc"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("dañado");
    }

    @Test
    void recibirFragmento_unaHuellaEnBlancoSeIgnora() throws Exception {
        Grabacion g = grabando(1L);
        bloqueada(g);

        assertThat(servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 0, fragmento("a"), "  ").bytesConfirmados())
            .isEqualTo(1L);
    }

    @Test
    void recibirFragmento_rechazaLoQueSuperaLos200MB() throws Exception {
        Grabacion g = grabando(1L);
        g.setTamanoBytes(209_715_199L);
        bloqueada(g);

        assertThatThrownBy(() -> servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 0, fragmento("ab"), null))
            .isInstanceOf(GrabacionEstadoInvalidoException.class)
            .hasMessageContaining("200 MB");
    }

    // ---------- cierre ----------

    @Test
    void finalizarGrabacion_conAudioQuedaCompletadaConHuellaYPideTranscripcion() throws Exception {
        Grabacion g = grabando(1L);
        Files.writeString(Path.of(g.getRutaCanalCliente()), "contenido");
        bloqueada(g);

        GrabacionDTO dto = servicio.finalizarGrabacion(1L, 45, true, false);

        assertThat(dto.estado()).isEqualTo(EstadoGrabacion.COMPLETADA);
        assertThat(g.getHashSha256()).isEqualTo(sha256("contenido"));
        assertThat(g.getDuracionSegundos()).isEqualTo(45);
        assertThat(g.getTamanoBytes()).isEqualTo(9L);
        verify(transcripcionService).solicitarAutomatica(g.getId());
    }

    @Test
    void finalizarGrabacion_sinBytesQuedaSinContenidoYNoTranscribe() throws Exception {
        Grabacion g = grabando(1L);
        bloqueada(g);

        servicio.finalizarGrabacion(1L, null, null, null);

        assertThat(g.getEstado()).isEqualTo(EstadoGrabacion.SIN_CONTENIDO);
        assertThat(g.getTieneAudioCliente()).isFalse();
        assertThat(g.getHashSha256()).isNull();
        assertThat(g.getDuracionSegundos()).isZero();
        verify(transcripcionService, never()).solicitarAutomatica(any());
    }

    @Test
    void finalizarGrabacion_esIdempotenteSiYaEstabaCerrada() throws Exception {
        Grabacion g = grabando(1L);
        g.setEstado(EstadoGrabacion.COMPLETADA);
        bloqueada(g);

        assertThat(servicio.finalizarGrabacion(1L, 5, true, false).estado()).isEqualTo(EstadoGrabacion.COMPLETADA);
        verify(grabacionRepository, never()).save(any());
    }

    @Test
    void finalizarGrabacion_marcaParcialSiSeIndica() throws Exception {
        Grabacion g = grabando(1L);
        Files.writeString(Path.of(g.getRutaCanalCliente()), "x");
        bloqueada(g);

        servicio.finalizarGrabacion(1L, 3, false, true);

        assertThat(g.getEsParcial()).isTrue();
        assertThat(g.getTieneAudioCliente()).isFalse();
    }

    // ---------- inactividad ----------

    @Test
    void entrevistasConGrabacionInactiva_devuelveLasEntrevistas() throws Exception {
        when(grabacionRepository.findByEstadoAndUltimoFragmentoEnBefore(any(), any()))
            .thenReturn(List.of(grabando(1L), grabando(2L)));

        assertThat(servicio.entrevistasConGrabacionInactiva(Duration.ofMinutes(2))).containsExactly(1L, 2L);
    }

    @Test
    void cerrarPorInactividad_siYaEstabaCerradaNoHaceNada() throws Exception {
        Grabacion g = grabando(1L);
        g.setEstado(EstadoGrabacion.COMPLETADA);
        bloqueada(g);

        servicio.cerrarPorInactividad(1L);

        verify(grabacionRepository, never()).save(any());
    }

    @Test
    void cerrarPorInactividad_laCierraComoParcialYMarcaFalloSiLaEntrevistaSeguiaEnCurso() throws Exception {
        Grabacion g = grabando(1L);
        Files.writeString(Path.of(g.getRutaCanalCliente()), "algo");
        bloqueada(g);
        Entrevista e = new Entrevista();
        e.setEstado(EstadoEntrevista.EN_CURSO);
        when(entrevistaRepository.findById(1L)).thenReturn(Optional.of(e));

        servicio.cerrarPorInactividad(1L);

        assertThat(g.getEsParcial()).isTrue();
        assertThat(g.getEstado()).isEqualTo(EstadoGrabacion.COMPLETADA);
        assertThat(g.getDuracionSegundos()).isBetween(299, 301);
        verify(entrevistaService).reportarFallo(1L);
    }

    @Test
    void cerrarPorInactividad_conEntrevistaYaFinalizadaNoLaToca() throws Exception {
        Grabacion g = grabando(1L);
        g.setUltimoFragmentoEn(null);
        bloqueada(g);
        Entrevista e = new Entrevista();
        e.setEstado(EstadoEntrevista.FINALIZADA);
        when(entrevistaRepository.findById(1L)).thenReturn(Optional.of(e));

        servicio.cerrarPorInactividad(1L);

        assertThat(g.getEstado()).isEqualTo(EstadoGrabacion.SIN_CONTENIDO);
        verify(entrevistaService, never()).reportarFallo(any());
    }

    // ---------- subida completa ----------

    @Test
    void crearYGuardarGrabacionWebm_conArchivoVacioFalla() {
        assertThatThrownBy(() -> servicio.crearYGuardarGrabacionWebm(1L, null, 5, true, false))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.crearYGuardarGrabacionWebm(1L, fragmento(""), 5, true, false))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void crearYGuardarGrabacionWebm_siYaTieneGrabacionCerradaFalla() throws Exception {
        Grabacion g = grabando(1L);
        g.setEstado(EstadoGrabacion.COMPLETADA);
        when(grabacionRepository.findByEntrevistaIdParaActualizar(1L)).thenReturn(Optional.of(g));

        assertThatThrownBy(() -> servicio.crearYGuardarGrabacionWebm(1L, fragmento("a"), 5, true, false))
            .isInstanceOf(GrabacionEstadoInvalidoException.class);
    }

    @Test
    void crearYGuardarGrabacionWebm_nuevaGuardaElArchivoYPideTranscripcion() {
        when(grabacionRepository.findByEntrevistaIdParaActualizar(1L)).thenReturn(Optional.empty());

        GrabacionDTO dto = servicio.crearYGuardarGrabacionWebm(1L, fragmento("audio"), 12, true, false);

        assertThat(dto.estado()).isEqualTo(EstadoGrabacion.COMPLETADA);
        assertThat(dto.tamanoBytes()).isEqualTo(5L);
        verify(transcripcionService).solicitarAutomatica(any());
    }

    @Test
    void crearYGuardarGrabacionWebm_reemplazaElCanalSiEstabaGrabando() throws Exception {
        Grabacion g = grabando(1L);
        when(grabacionRepository.findByEntrevistaIdParaActualizar(1L)).thenReturn(Optional.of(g));

        servicio.crearYGuardarGrabacionWebm(1L, fragmento("completo"), 7, true, true);

        assertThat(Files.readString(Path.of(g.getRutaCanalCliente()))).isEqualTo("completo");
        assertThat(g.getEstado()).isEqualTo(EstadoGrabacion.COMPLETADA);
        assertThat(g.getEsParcial()).isTrue();
    }

    // ---------- consulta ----------

    @Test
    void obtenerPorEntrevistaId_devuelveOFalla() throws Exception {
        when(grabacionRepository.findByEntrevistaId(1L)).thenReturn(Optional.of(grabando(1L)));
        when(grabacionRepository.findByEntrevistaId(2L)).thenReturn(Optional.empty());

        assertThat(servicio.obtenerPorEntrevistaId(1L).entrevistaId()).isEqualTo(1L);
        assertThatThrownBy(() -> servicio.obtenerPorEntrevistaId(2L)).hasMessageContaining("no encontrada");
    }
}
