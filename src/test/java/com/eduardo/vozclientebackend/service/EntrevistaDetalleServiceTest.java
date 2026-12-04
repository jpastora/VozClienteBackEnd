package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.EntrevistaDetalleDTO;
import com.eduardo.vozclientebackend.enums.EstadoAnalisis;
import com.eduardo.vozclientebackend.enums.EstadoEntrevista;
import com.eduardo.vozclientebackend.enums.EstadoTranscripcion;
import com.eduardo.vozclientebackend.enums.IntencionAnalisis;
import com.eduardo.vozclientebackend.enums.SentimientoAnalisis;
import com.eduardo.vozclientebackend.models.Analisis;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.models.Entrevista;
import com.eduardo.vozclientebackend.models.FragmentoTranscripcion;
import com.eduardo.vozclientebackend.models.Grabacion;
import com.eduardo.vozclientebackend.models.MencionCompetencia;
import com.eduardo.vozclientebackend.models.Producto;
import com.eduardo.vozclientebackend.models.Sala;
import com.eduardo.vozclientebackend.models.Transcripcion;
import com.eduardo.vozclientebackend.repository.AnalisisRepository;
import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.repository.EntrevistaRepository;
import com.eduardo.vozclientebackend.repository.FragmentoTranscripcionRepository;
import com.eduardo.vozclientebackend.repository.GrabacionRepository;
import com.eduardo.vozclientebackend.repository.MencionCompetenciaRepository;
import com.eduardo.vozclientebackend.repository.ProductoRepository;
import com.eduardo.vozclientebackend.repository.SalaRepository;
import com.eduardo.vozclientebackend.repository.TranscripcionRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Pruebas del detalle de una entrevista: arma el resultado según lo que exista (grabación, transcripción, análisis). */
class EntrevistaDetalleServiceTest {

    private static final long EMPRESA = 7L;

    private EntrevistaRepository entrevistaRepository;
    private SalaRepository salaRepository;
    private ProductoRepository productoRepository;
    private CuentaRepository cuentaRepository;
    private GrabacionRepository grabacionRepository;
    private TranscripcionRepository transcripcionRepository;
    private AnalisisRepository analisisRepository;
    private FragmentoTranscripcionRepository fragmentoRepository;
    private MencionCompetenciaRepository mencionRepository;
    private UsuarioActualService usuarioActualService;
    private EntrevistaDetalleService servicio;

    private Entrevista entrevista;

    @BeforeEach
    void preparar() {
        entrevistaRepository = mock(EntrevistaRepository.class);
        salaRepository = mock(SalaRepository.class);
        productoRepository = mock(ProductoRepository.class);
        cuentaRepository = mock(CuentaRepository.class);
        grabacionRepository = mock(GrabacionRepository.class);
        transcripcionRepository = mock(TranscripcionRepository.class);
        analisisRepository = mock(AnalisisRepository.class);
        fragmentoRepository = mock(FragmentoTranscripcionRepository.class);
        mencionRepository = mock(MencionCompetenciaRepository.class);
        usuarioActualService = mock(UsuarioActualService.class);
        servicio = new EntrevistaDetalleService(entrevistaRepository, salaRepository, productoRepository,
            cuentaRepository, grabacionRepository, transcripcionRepository, analisisRepository, fragmentoRepository,
            mencionRepository, usuarioActualService);

        when(usuarioActualService.empresaEfectiva()).thenReturn(EMPRESA);

        entrevista = new Entrevista();
        entrevista.setId(1L);
        entrevista.setSalaId(2L);
        entrevista.setRepresentanteId(3L);
        entrevista.setEstado(EstadoEntrevista.FINALIZADA);
        entrevista.setInicioEn(OffsetDateTime.parse("2026-12-01T10:00:00Z"));
        entrevista.setFinEn(OffsetDateTime.parse("2026-12-01T10:30:00Z"));
        entrevista.setDuracionSegundos(1800);
        when(entrevistaRepository.findById(1L)).thenReturn(Optional.of(entrevista));

        Sala sala = new Sala();
        sala.setId(2L);
        sala.setProductoId(4L);
        sala.setNombreConsumidor("Carlos");
        when(salaRepository.findById(2L)).thenReturn(Optional.of(sala));

        Producto producto = new Producto();
        producto.setId(4L);
        producto.setEmpresaId(EMPRESA);
        producto.setNombre("Café");
        when(productoRepository.findById(4L)).thenReturn(Optional.of(producto));

        Cuenta representante = new Cuenta();
        representante.setId(3L);
        representante.setNombreCompleto("Ana Pérez");
        when(cuentaRepository.findById(3L)).thenReturn(Optional.of(representante));

        when(grabacionRepository.findByEntrevistaId(1L)).thenReturn(Optional.empty());
    }

    private void conGrabacion() {
        Grabacion g = new Grabacion();
        g.setId(5L);
        when(grabacionRepository.findByEntrevistaId(1L)).thenReturn(Optional.of(g));
        when(transcripcionRepository.findByGrabacionId(5L)).thenReturn(Optional.empty());
    }

    private Transcripcion conTranscripcion() {
        conGrabacion();
        Transcripcion t = new Transcripcion();
        t.setId(6L);
        t.setEstado(EstadoTranscripcion.COMPLETADA);
        t.setTexto("hola mundo");
        t.setIdiomaDetectado("es");
        t.setProbabilidadIdioma(new BigDecimal("0.98"));
        when(transcripcionRepository.findByGrabacionId(5L)).thenReturn(Optional.of(t));
        FragmentoTranscripcion f = new FragmentoTranscripcion();
        f.setId(8L);
        f.setTranscripcionId(6L);
        f.setSegundoInicio(BigDecimal.ZERO);
        f.setSegundoFin(BigDecimal.ONE);
        f.setTexto("hola");
        when(fragmentoRepository.findByTranscripcionIdOrderBySegundoInicioAsc(6L)).thenReturn(List.of(f));
        when(analisisRepository.findByTranscripcionId(6L)).thenReturn(Optional.empty());
        return t;
    }

    @Test
    void sinGrabacionDevuelveLosDatosBasicosYTodoLoDemasVacio() {
        EntrevistaDetalleDTO dto = servicio.obtenerDetalle(1L);

        assertThat(dto.id()).isEqualTo(1L);
        assertThat(dto.salaId()).isEqualTo(2L);
        assertThat(dto.productoId()).isEqualTo(4L);
        assertThat(dto.productoNombre()).isEqualTo("Café");
        assertThat(dto.consumidorNombre()).isEqualTo("Carlos");
        assertThat(dto.representanteId()).isEqualTo(3L);
        assertThat(dto.representanteNombre()).isEqualTo("Ana Pérez");
        assertThat(dto.estado()).isEqualTo(EstadoEntrevista.FINALIZADA);
        assertThat(dto.duracionSegundos()).isEqualTo(1800);
        assertThat(dto.grabacionId()).isNull();
        assertThat(dto.transcripcionId()).isNull();
        assertThat(dto.estadoTranscripcion()).isNull();
        assertThat(dto.textoTranscripcion()).isNull();
        assertThat(dto.fragmentos()).isEmpty();
        assertThat(dto.analisis()).isNull();
    }

    @Test
    void conGrabacionSinTranscripcionSoloTraeElIdDeLaGrabacion() {
        conGrabacion();

        EntrevistaDetalleDTO dto = servicio.obtenerDetalle(1L);

        assertThat(dto.grabacionId()).isEqualTo(5L);
        assertThat(dto.transcripcionId()).isNull();
        assertThat(dto.fragmentos()).isEmpty();
        assertThat(dto.analisis()).isNull();
    }

    @Test
    void conTranscripcionTraeTextoIdiomaYFragmentosEnOrden() {
        conTranscripcion();

        EntrevistaDetalleDTO dto = servicio.obtenerDetalle(1L);

        assertThat(dto.transcripcionId()).isEqualTo(6L);
        assertThat(dto.estadoTranscripcion()).isEqualTo(EstadoTranscripcion.COMPLETADA);
        assertThat(dto.textoTranscripcion()).isEqualTo("hola mundo");
        assertThat(dto.idiomaDetectado()).isEqualTo("es");
        assertThat(dto.probabilidadIdioma()).isEqualByComparingTo("0.98");
        assertThat(dto.fragmentos()).hasSize(1);
        assertThat(dto.fragmentos().get(0).texto()).isEqualTo("hola");
        assertThat(dto.analisis()).isNull();
    }

    @Test
    void conAnalisisTraeLaIntencionYLosCompetidores() {
        conTranscripcion();
        Analisis a = new Analisis();
        a.setId(9L);
        a.setEstado(EstadoAnalisis.COMPLETADA);
        a.setIntencion(IntencionAnalisis.RECHAZA);
        a.setSentimiento(SentimientoAnalisis.NEGATIVO);
        a.setFragmentoApoyo("no me interesa");
        a.setTieneMenciones(true);
        when(analisisRepository.findByTranscripcionId(6L)).thenReturn(Optional.of(a));
        MencionCompetencia m = new MencionCompetencia();
        m.setId(10L);
        m.setAnalisisId(9L);
        m.setCompetidor("Acme");
        m.setFrecuencia((short) 3);
        m.setContexto("prefiere Acme");
        when(mencionRepository.findByAnalisisIdOrderByFrecuenciaDesc(9L)).thenReturn(List.of(m));

        EntrevistaDetalleDTO dto = servicio.obtenerDetalle(1L);

        assertThat(dto.analisis()).isNotNull();
        assertThat(dto.analisis().id()).isEqualTo(9L);
        assertThat(dto.analisis().estado()).isEqualTo(EstadoAnalisis.COMPLETADA);
        assertThat(dto.analisis().intencion()).isEqualTo(IntencionAnalisis.RECHAZA);
        assertThat(dto.analisis().sentimiento()).isEqualTo(SentimientoAnalisis.NEGATIVO);
        assertThat(dto.analisis().fragmentoApoyo()).isEqualTo("no me interesa");
        assertThat(dto.analisis().tieneMenciones()).isTrue();
        assertThat(dto.analisis().competidores()).hasSize(1);
        assertThat(dto.analisis().competidores().get(0).competidor()).isEqualTo("Acme");
        assertThat(dto.analisis().competidores().get(0).frecuencia()).isEqualTo((short) 3);
    }

    @Test
    void siElRepresentanteYaNoExisteElNombreQuedaNulo() {
        when(cuentaRepository.findById(3L)).thenReturn(Optional.empty());

        assertThat(servicio.obtenerDetalle(1L).representanteNombre()).isNull();
    }

    @Test
    void unaEntrevistaInexistenteEsNoEncontrada() {
        when(entrevistaRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.obtenerDetalle(99L)).isInstanceOfSatisfying(ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void siFaltaLaSalaOElProductoEsNoEncontrada() {
        when(salaRepository.findById(2L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> servicio.obtenerDetalle(1L)).isInstanceOf(ResponseStatusException.class);

        when(salaRepository.findById(2L)).thenReturn(Optional.of(new Sala() {{
            setId(2L);
            setProductoId(4L);
        }}));
        when(productoRepository.findById(4L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> servicio.obtenerDetalle(1L)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void unaEntrevistaDeOtraEmpresaSeResponde404SinRevelarla() {
        Producto ajeno = new Producto();
        ajeno.setId(4L);
        ajeno.setEmpresaId(EMPRESA + 1);
        when(productoRepository.findById(4L)).thenReturn(Optional.of(ajeno));

        assertThatThrownBy(() -> servicio.obtenerDetalle(1L)).isInstanceOfSatisfying(ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
