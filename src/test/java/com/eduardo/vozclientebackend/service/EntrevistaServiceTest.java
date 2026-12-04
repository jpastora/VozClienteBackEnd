package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.EntrevistaDTO;
import com.eduardo.vozclientebackend.dto.EntrevistaListadoDTO;
import com.eduardo.vozclientebackend.enums.EstadoAnalisis;
import com.eduardo.vozclientebackend.enums.EstadoEntrevista;
import com.eduardo.vozclientebackend.enums.EstadoTranscripcion;
import com.eduardo.vozclientebackend.mappers.EntrevistaMapper;
import com.eduardo.vozclientebackend.models.Analisis;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.models.Entrevista;
import com.eduardo.vozclientebackend.models.Grabacion;
import com.eduardo.vozclientebackend.models.Producto;
import com.eduardo.vozclientebackend.models.Sala;
import com.eduardo.vozclientebackend.models.Transcripcion;
import com.eduardo.vozclientebackend.repository.AnalisisRepository;
import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.repository.EntrevistaRepository;
import com.eduardo.vozclientebackend.repository.GrabacionRepository;
import com.eduardo.vozclientebackend.repository.ProductoRepository;
import com.eduardo.vozclientebackend.repository.SalaRepository;
import com.eduardo.vozclientebackend.repository.TranscripcionRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas del ciclo de vida de las entrevistas y de sus listados. */
@ExtendWith(MockitoExtension.class)
class EntrevistaServiceTest {

    private static final Long EMPRESA = 7L;

    @Mock private EntrevistaRepository entrevistaRepository;
    @Mock private UsuarioActualService usuarioActualService;
    @Mock private ProductoRepository productoRepository;
    @Mock private GrabacionRepository grabacionRepository;
    @Mock private TranscripcionRepository transcripcionRepository;
    @Mock private AnalisisRepository analisisRepository;
    @Mock private SalaRepository salaRepository;
    @Mock private CuentaRepository cuentaRepository;

    private final EntrevistaMapper mapper = Mappers.getMapper(EntrevistaMapper.class);
    private EntrevistaService servicio;

    @BeforeEach
    void preparar() {
        servicio = new EntrevistaService(entrevistaRepository, mapper, usuarioActualService, productoRepository,
            grabacionRepository, transcripcionRepository, analisisRepository, salaRepository, cuentaRepository);
        lenient().when(usuarioActualService.empresaEfectiva()).thenReturn(EMPRESA);
        lenient().when(entrevistaRepository.save(any(Entrevista.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static Entrevista entrevista(Long id, EstadoEntrevista estado, OffsetDateTime inicio) {
        Entrevista e = new Entrevista();
        e.setId(id);
        e.setSalaId(10L + id);
        e.setRepresentanteId(20L + id);
        e.setEstado(estado);
        e.setInicioEn(inicio);
        return e;
    }

    // ---------- iniciar ----------

    @Test
    void iniciarEntrevista_exigeSalaYRepresentanteExistentes() {
        EntrevistaDTO sinSala = new EntrevistaDTO(null, null, 2L, null, null, null, null);
        assertThatThrownBy(() -> servicio.iniciarEntrevista(sinSala)).hasMessageContaining("sala");

        when(salaRepository.existsById(5L)).thenReturn(false);
        assertThatThrownBy(() -> servicio.iniciarEntrevista(new EntrevistaDTO(null, 5L, 2L, null, null, null, null)))
            .hasMessageContaining("sala");

        when(salaRepository.existsById(6L)).thenReturn(true);
        assertThatThrownBy(() -> servicio.iniciarEntrevista(new EntrevistaDTO(null, 6L, null, null, null, null, null)))
            .hasMessageContaining("representante");

        when(cuentaRepository.existsById(2L)).thenReturn(false);
        assertThatThrownBy(() -> servicio.iniciarEntrevista(new EntrevistaDTO(null, 6L, 2L, null, null, null, null)))
            .hasMessageContaining("representante");
    }

    @Test
    void iniciarEntrevista_quedaEnCursoSinFinNiDuracion() {
        when(salaRepository.existsById(5L)).thenReturn(true);
        when(cuentaRepository.existsById(2L)).thenReturn(true);

        EntrevistaDTO dto = servicio.iniciarEntrevista(
            new EntrevistaDTO(null, 5L, 2L, EstadoEntrevista.FINALIZADA, null, OffsetDateTime.now(), 99));

        assertThat(dto.estado()).isEqualTo(EstadoEntrevista.EN_CURSO);
        assertThat(dto.inicioEn()).isNotNull();
        assertThat(dto.finEn()).isNull();
        assertThat(dto.duracionSegundos()).isNull();
    }

    // ---------- finalizar / fallo ----------

    @Test
    void finalizarEntrevista_calculaLaDuracion() {
        Entrevista e = entrevista(1L, EstadoEntrevista.EN_CURSO, OffsetDateTime.now().minusSeconds(120));
        when(entrevistaRepository.findById(1L)).thenReturn(Optional.of(e));

        EntrevistaDTO dto = servicio.finalizarEntrevista(1L);

        assertThat(dto.estado()).isEqualTo(EstadoEntrevista.FINALIZADA);
        assertThat(dto.duracionSegundos()).isBetween(119, 125);
        assertThat(dto.finEn()).isNotNull();
    }

    @Test
    void finalizarEntrevista_soloSiEstaEnCurso() {
        when(entrevistaRepository.findById(1L))
            .thenReturn(Optional.of(entrevista(1L, EstadoEntrevista.FINALIZADA, OffsetDateTime.now())));

        assertThatThrownBy(() -> servicio.finalizarEntrevista(1L)).hasMessageContaining("en curso");
    }

    @Test
    void finalizarEntrevista_inexistenteFalla() {
        when(entrevistaRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.finalizarEntrevista(1L)).hasMessageContaining("no encontrada");
    }

    @Test
    void reportarFallo_laMarcaFallidaConSuDuracion() {
        Entrevista e = entrevista(1L, EstadoEntrevista.EN_CURSO, OffsetDateTime.now().minusSeconds(30));
        when(entrevistaRepository.findById(1L)).thenReturn(Optional.of(e));

        EntrevistaDTO dto = servicio.reportarFallo(1L);

        assertThat(dto.estado()).isEqualTo(EstadoEntrevista.FALLIDA);
        assertThat(dto.duracionSegundos()).isBetween(29, 35);
    }

    // ---------- huérfanas ----------

    @Test
    void cerrarEntrevistasHuerfanas_lasMarcaFallidasYGuarda() {
        Entrevista e = entrevista(1L, EstadoEntrevista.EN_CURSO, OffsetDateTime.now().minusHours(3));
        when(entrevistaRepository.findByEstadoAndInicioEnBefore(eq(EstadoEntrevista.EN_CURSO), any()))
            .thenReturn(List.of(e));

        servicio.cerrarEntrevistasHuerfanas(60);

        assertThat(e.getEstado()).isEqualTo(EstadoEntrevista.FALLIDA);
        assertThat(e.getDuracionSegundos()).isGreaterThan(10_000);
        verify(entrevistaRepository).saveAll(List.of(e));
    }

    @Test
    void cerrarEntrevistasHuerfanas_sinHuerfanasNoGuardaNada() {
        when(entrevistaRepository.findByEstadoAndInicioEnBefore(eq(EstadoEntrevista.EN_CURSO), any()))
            .thenReturn(List.of());

        servicio.cerrarEntrevistasHuerfanas(60);

        verify(entrevistaRepository, never()).saveAll(any());
    }

    // ---------- consultas simples ----------

    @Test
    void obtenerPorIdSalaYRepresentante() {
        Entrevista e = entrevista(1L, EstadoEntrevista.EN_CURSO, OffsetDateTime.now());
        when(entrevistaRepository.findById(1L)).thenReturn(Optional.of(e));
        when(entrevistaRepository.findBySalaId(11L)).thenReturn(List.of(e));
        when(entrevistaRepository.findByRepresentanteId(21L)).thenReturn(List.of(e));

        assertThat(servicio.obtenerPorId(1L).id()).isEqualTo(1L);
        assertThat(servicio.obtenerPorSala(11L)).hasSize(1);
        assertThat(servicio.obtenerPorRepresentante(21L)).hasSize(1);
    }

    // ---------- listarEntrevistas ----------

    @Test
    void listarEntrevistas_conPaginaNegativaEsPeticionIncorrecta() {
        assertThatThrownBy(() -> servicio.listarEntrevistas(-1, null, null))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void listarEntrevistas_conEstadoInvalidoEsPeticionIncorrecta() {
        assertThatThrownBy(() -> servicio.listarEntrevistas(0, null, "raro"))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void listarEntrevistas_filtraPorEstadoYProducto() {
        Entrevista e = entrevista(1L, EstadoEntrevista.FINALIZADA, OffsetDateTime.now());
        when(entrevistaRepository.buscarEntrevistas(eq(EMPRESA), eq(3L), eq(EstadoEntrevista.FINALIZADA),
            any(Pageable.class))).thenReturn(new PageImpl<>(List.of(e)));

        Page<EntrevistaDTO> pagina = servicio.listarEntrevistas(1, 3L, " finalizada ");

        assertThat(pagina.getContent()).hasSize(1);
        ArgumentCaptor<Pageable> pag = ArgumentCaptor.forClass(Pageable.class);
        verify(entrevistaRepository).buscarEntrevistas(eq(EMPRESA), eq(3L), eq(EstadoEntrevista.FINALIZADA),
            pag.capture());
        assertThat(pag.getValue().getPageNumber()).isEqualTo(1);
    }

    @Test
    void listarEntrevistas_sinFiltros() {
        when(entrevistaRepository.buscarEntrevistas(eq(EMPRESA), eq(null), eq(null), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of()));

        assertThat(servicio.listarEntrevistas(0, null, " ").getContent()).isEmpty();
    }

    // ---------- listarEntrevistasDetalladas ----------

    @Test
    void listarDetalladas_validaPaginaYEstado() {
        assertThatThrownBy(() -> servicio.listarEntrevistasDetalladas(-1, null, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.listarEntrevistasDetalladas(0, null, "raro"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void listarDetalladas_paginaVaciaDevuelveVacio() {
        when(entrevistaRepository.buscarEntrevistas(eq(EMPRESA), eq(null), eq(null), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of()));

        assertThat(servicio.listarEntrevistasDetalladas(0, null, null).getContent()).isEmpty();
    }

    @Test
    void listarDetalladas_armaLaFilaConTodosLosDatosRelacionados() {
        Entrevista e = entrevista(1L, EstadoEntrevista.FINALIZADA, OffsetDateTime.now().minusMinutes(5));
        e.setFinEn(OffsetDateTime.now());
        e.setDuracionSegundos(300);
        when(entrevistaRepository.buscarEntrevistas(eq(EMPRESA), eq(null), eq(null), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(e)));

        Sala sala = new Sala();
        sala.setId(11L);
        sala.setProductoId(4L);
        sala.setNombreConsumidor("Ana");
        when(salaRepository.findAllById(List.of(11L))).thenReturn(List.of(sala));

        Producto producto = new Producto();
        producto.setId(4L);
        producto.setNombre("Taladro");
        when(productoRepository.findAllById(List.of(4L))).thenReturn(List.of(producto));

        Cuenta rep = new Cuenta();
        rep.setId(21L);
        rep.setNombreCompleto("Rita Rep");
        when(cuentaRepository.findAllById(List.of(21L))).thenReturn(List.of(rep));

        Grabacion grabacion = new Grabacion();
        grabacion.setId(30L);
        grabacion.setEntrevistaId(1L);
        when(grabacionRepository.findByEntrevistaIdIn(List.of(1L))).thenReturn(List.of(grabacion));

        Transcripcion tr = new Transcripcion();
        tr.setId(40L);
        tr.setGrabacionId(30L);
        tr.setEstado(EstadoTranscripcion.CON_ERROR);
        when(transcripcionRepository.findByGrabacionIdIn(List.of(30L))).thenReturn(List.of(tr));

        Analisis an = new Analisis();
        an.setId(50L);
        an.setTranscripcionId(40L);
        an.setEstado(EstadoAnalisis.PENDIENTE);
        when(analisisRepository.findByTranscripcionIdIn(List.of(40L))).thenReturn(List.of(an));

        EntrevistaListadoDTO fila = servicio.listarEntrevistasDetalladas(0, null, null).getContent().get(0);

        assertThat(fila.productoNombre()).isEqualTo("Taladro");
        assertThat(fila.consumidorNombre()).isEqualTo("Ana");
        assertThat(fila.representanteNombre()).isEqualTo("Rita Rep");
        assertThat(fila.grabacionId()).isEqualTo(30L);
        assertThat(fila.transcripcionId()).isEqualTo(40L);
        assertThat(fila.estadoTranscripcion()).isEqualTo(EstadoTranscripcion.CON_ERROR);
        assertThat(fila.analisisId()).isEqualTo(50L);
        assertThat(fila.estadoAnalisis()).isEqualTo(EstadoAnalisis.PENDIENTE);
        assertThat(fila.puedeReintentar()).isTrue();
    }

    @Test
    void listarDetalladas_sinGrabacionNiSalaDejaLosCamposNulos() {
        Entrevista e = entrevista(1L, EstadoEntrevista.EN_CURSO, OffsetDateTime.now());
        when(entrevistaRepository.buscarEntrevistas(eq(EMPRESA), eq(null), eq(null), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(e)));
        when(salaRepository.findAllById(any())).thenReturn(List.of());
        when(productoRepository.findAllById(any())).thenReturn(List.of());
        when(cuentaRepository.findAllById(any())).thenReturn(List.of());
        when(grabacionRepository.findByEntrevistaIdIn(any())).thenReturn(List.of());

        EntrevistaListadoDTO fila = servicio.listarEntrevistasDetalladas(0, null, null).getContent().get(0);

        assertThat(fila.productoId()).isNull();
        assertThat(fila.productoNombre()).isNull();
        assertThat(fila.representanteNombre()).isNull();
        assertThat(fila.grabacionId()).isNull();
        assertThat(fila.transcripcionId()).isNull();
        assertThat(fila.analisisId()).isNull();
        assertThat(fila.puedeReintentar()).isFalse();
        verify(transcripcionRepository, never()).findByGrabacionIdIn(any());
        verify(analisisRepository, never()).findByTranscripcionIdIn(any());
    }
}
