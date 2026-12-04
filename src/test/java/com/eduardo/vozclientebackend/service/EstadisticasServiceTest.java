package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.EstadisticasDTO;
import com.eduardo.vozclientebackend.enums.IntencionAnalisis;
import com.eduardo.vozclientebackend.models.Producto;
import com.eduardo.vozclientebackend.repository.EstadisticasRepository;
import com.eduardo.vozclientebackend.repository.ProductoRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas del cálculo de las estadísticas de intención de compra y competencia. */
@ExtendWith(MockitoExtension.class)
class EstadisticasServiceTest {

    private static final Long EMPRESA = 7L;

    @Mock private EstadisticasRepository estadisticasRepository;
    @Mock private ProductoRepository productoRepository;
    @Mock private UsuarioActualService usuarioActualService;

    private EstadisticasService servicio;

    @BeforeEach
    void preparar() {
        servicio = new EstadisticasService(estadisticasRepository, productoRepository, usuarioActualService);
        when(usuarioActualService.empresaEfectiva()).thenReturn(EMPRESA);
    }

    private static EstadisticasRepository.DistribucionIntencionProjection dist(String intencion, long cantidad) {
        EstadisticasRepository.DistribucionIntencionProjection p =
            mock(EstadisticasRepository.DistribucionIntencionProjection.class);
        when(p.getIntencion()).thenReturn(intencion);
        when(p.getCantidad()).thenReturn(cantidad);
        return p;
    }

    private static EstadisticasRepository.CompetidorProjection comp(String nombre, long menciones) {
        EstadisticasRepository.CompetidorProjection p = mock(EstadisticasRepository.CompetidorProjection.class);
        when(p.getCompetidor()).thenReturn(nombre);
        when(p.getMenciones()).thenReturn(menciones);
        return p;
    }

    @Test
    void obtenerEstadisticas_sinDatosDevuelveCeros() {
        when(estadisticasRepository.obtenerDistribucion(eq(EMPRESA), eq(null), eq(null), eq(null)))
            .thenReturn(List.of());
        when(estadisticasRepository.obtenerCompetidores(eq(EMPRESA), eq(null), eq(null), eq(null)))
            .thenReturn(List.of());

        EstadisticasDTO dto = servicio.obtenerEstadisticas(null, null, null);

        assertThat(dto.entrevistasAnalizadas()).isZero();
        assertThat(dto.intencionCompra()).isZero();
        assertThat(dto.mencionesCompetencia()).isZero();
        assertThat(dto.distribucionIntencion()).hasSize(IntencionAnalisis.values().length);
        assertThat(dto.distribucionIntencion()).allMatch(d -> d.cantidad() == 0 && d.porcentaje() == 0.0);
        assertThat(dto.competidores()).isEmpty();
    }

    @Test
    void obtenerEstadisticas_calculaPorcentajesRedondeadosAMenudoACentavos() {
        var filas = List.of(dist("RECOMPRARIA", 1), dist("NO_RECOMPRARIA", 2), dist(null, 0));
        var competidores = List.of(comp("Acme", 4), comp("Beta", 1));
        when(estadisticasRepository.obtenerDistribucion(eq(EMPRESA), eq(null), eq(null), eq(null)))
            .thenReturn(filas);
        when(estadisticasRepository.obtenerCompetidores(eq(EMPRESA), eq(null), eq(null), eq(null)))
            .thenReturn(competidores);

        EstadisticasDTO dto = servicio.obtenerEstadisticas(null, null, null);

        assertThat(dto.entrevistasAnalizadas()).isEqualTo(3);
        assertThat(dto.intencionCompra()).isEqualTo(33.33);
        assertThat(dto.mencionesCompetencia()).isEqualTo(5);
        assertThat(dto.distribucionIntencion())
            .filteredOn(d -> d.intencion() == IntencionAnalisis.NO_RECOMPRARIA)
            .extracting(EstadisticasDTO.DistribucionIntencionDTO::porcentaje)
            .containsExactly(66.67);
        assertThat(dto.competidores()).extracting(EstadisticasDTO.CompetidorDTO::competidor)
            .containsExactly("Acme", "Beta");
    }

    @Test
    void obtenerEstadisticas_sumaFilasRepetidasDeLaMismaIntencion() {
        var filas = List.of(dist("RECHAZA", 2), dist("RECHAZA", 3));
        when(estadisticasRepository.obtenerDistribucion(eq(EMPRESA), eq(null), eq(null), eq(null)))
            .thenReturn(filas);
        when(estadisticasRepository.obtenerCompetidores(eq(EMPRESA), eq(null), eq(null), eq(null)))
            .thenReturn(List.of());

        EstadisticasDTO dto = servicio.obtenerEstadisticas(null, null, null);

        assertThat(dto.distribucionIntencion())
            .filteredOn(d -> d.intencion() == IntencionAnalisis.RECHAZA)
            .extracting(EstadisticasDTO.DistribucionIntencionDTO::cantidad)
            .containsExactly(5L);
    }

    @Test
    void obtenerEstadisticas_convierteLasFechasALaZonaDeCostaRica() {
        when(productoRepository.findByIdAndEmpresaId(3L, EMPRESA)).thenReturn(Optional.of(new Producto()));
        when(estadisticasRepository.obtenerDistribucion(any(), any(), any(), any())).thenReturn(List.of());
        when(estadisticasRepository.obtenerCompetidores(any(), any(), any(), any())).thenReturn(List.of());

        servicio.obtenerEstadisticas(3L, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31));

        ArgumentCaptor<OffsetDateTime> desde = ArgumentCaptor.forClass(OffsetDateTime.class);
        ArgumentCaptor<OffsetDateTime> hasta = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(estadisticasRepository).obtenerDistribucion(eq(EMPRESA), eq(3L), desde.capture(), hasta.capture());
        assertThat(desde.getValue().toString()).isEqualTo("2026-05-01T00:00-06:00");
        assertThat(hasta.getValue().toString()).isEqualTo("2026-06-01T00:00-06:00");
    }

    @Test
    void obtenerEstadisticas_conFechasInvertidasEsPeticionIncorrecta() {
        assertThatThrownBy(() -> servicio.obtenerEstadisticas(null, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 5, 1)))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void obtenerEstadisticas_conProductoAjenoEsNoEncontrado() {
        when(productoRepository.findByIdAndEmpresaId(3L, EMPRESA)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.obtenerEstadisticas(3L, null, null))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
