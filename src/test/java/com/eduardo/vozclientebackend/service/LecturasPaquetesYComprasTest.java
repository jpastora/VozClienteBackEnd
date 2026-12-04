package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.CompraDTO;
import com.eduardo.vozclientebackend.dto.PaqueteDTO;
import com.eduardo.vozclientebackend.dto.SaldoSalasDTO;
import com.eduardo.vozclientebackend.enums.EstadoPago;
import com.eduardo.vozclientebackend.mappers.CompraMapper;
import com.eduardo.vozclientebackend.mappers.PaqueteMapper;
import com.eduardo.vozclientebackend.models.Compra;
import com.eduardo.vozclientebackend.models.Empresa;
import com.eduardo.vozclientebackend.models.Paquete;
import com.eduardo.vozclientebackend.repository.CompraRepository;
import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.repository.EmpresaRepository;
import com.eduardo.vozclientebackend.repository.PaqueteRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Consultas y operaciones restantes de CompraService y PaqueteService. */
class LecturasPaquetesYComprasTest {

    private final Clock reloj = Clock.fixed(Instant.parse("2026-12-01T15:00:00Z"), ZoneOffset.UTC);

    // ---------- Compras ----------

    private CompraRepository compraRepository;
    private EmpresaRepository empresaRepository;
    private CompraMapper compraMapper;
    private SaldoSalasService saldoSalasService;
    private CompraService compras;

    // ---------- Paquetes ----------

    private PaqueteRepository paqueteRepository;
    private PaqueteMapper paqueteMapper;
    private PaqueteService paquetes;

    @BeforeEach
    void preparar() {
        compraRepository = mock(CompraRepository.class);
        empresaRepository = mock(EmpresaRepository.class);
        compraMapper = mock(CompraMapper.class);
        saldoSalasService = mock(SaldoSalasService.class);
        compras = new CompraService(compraRepository, mock(CuentaRepository.class), empresaRepository,
            mock(PaqueteRepository.class), compraMapper, new PagoSimuladoService(reloj), saldoSalasService, reloj);

        paqueteRepository = mock(PaqueteRepository.class);
        paqueteMapper = mock(PaqueteMapper.class);
        paquetes = new PaqueteService(paqueteRepository, mock(CompraRepository.class), paqueteMapper, reloj);
    }

    private static CompraDTO compraDto(Long id) {
        return new CompraDTO(id, 3L, 2L, 5L, BigDecimal.TEN, 10, EstadoPago.APROBADO, "ref", null, null);
    }

    private static PaqueteDTO paqueteDto(Long id) {
        return new PaqueteDTO(id, "P" + id, 10, BigDecimal.TEN, true, false, null, null);
    }

    private static Compra compraAprobada(int salas) {
        Empresa e = new Empresa();
        e.setId(3L);
        Compra c = new Compra();
        c.setId(1L);
        c.setEmpresa(e);
        c.setEstadoPago(EstadoPago.APROBADO);
        c.setSalasAcreditadas(salas);
        return c;
    }

    private static void esperar(Throwable e, HttpStatus estado) {
        assertThat(e).isInstanceOfSatisfying(ResponseStatusException.class,
            r -> assertThat(r.getStatusCode()).isEqualTo(estado));
    }

    @Test
    void compras_lasConsultasUsanElRepositorioYElMapper() {
        List<Compra> lista = List.of(new Compra());
        List<CompraDTO> dtos = List.of(compraDto(1L));
        when(compraRepository.findAll()).thenReturn(lista);
        when(compraRepository.findByEmpresaIdOrderByCreadoEnDesc(3L)).thenReturn(lista);
        when(compraRepository.findByCuentaId(5L)).thenReturn(lista);
        when(compraRepository.findByPaqueteId(2L)).thenReturn(lista);
        when(compraMapper.toDtoList(lista)).thenReturn(dtos);

        assertThat(compras.obtenerTodas()).isSameAs(dtos);
        assertThat(compras.obtenerPorEmpresa(3L)).isSameAs(dtos);
        assertThat(compras.obtenerPorCuentaId(5L)).isSameAs(dtos);
        assertThat(compras.obtenerPorPaquete(2L)).isSameAs(dtos);
    }

    @Test
    void compras_obtenerPorIdDevuelveOResponde404() {
        Compra c = new Compra();
        when(compraRepository.findById(1L)).thenReturn(Optional.of(c));
        when(compraMapper.toDto(c)).thenReturn(compraDto(1L));
        when(compraRepository.findById(9L)).thenReturn(Optional.empty());

        assertThat(compras.obtenerPorId(1L).id()).isEqualTo(1L);
        assertThatThrownBy(() -> compras.obtenerPorId(9L)).satisfies(e -> esperar(e, HttpStatus.NOT_FOUND));
    }

    @Test
    void compras_eliminarInexistenteResponde404() {
        when(compraRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> compras.eliminarCompra(9L)).satisfies(e -> esperar(e, HttpStatus.NOT_FOUND));
    }

    @Test
    void compras_eliminarUnaAprobadaConSaldoLibreSeElimina() {
        Compra c = compraAprobada(10);
        when(compraRepository.findById(1L)).thenReturn(Optional.of(c));
        when(saldoSalasService.obtener(3L)).thenReturn(new SaldoSalasDTO(3L, 10, 0, 0, 10, 10));

        compras.eliminarCompra(1L);

        verify(empresaRepository).bloquearEmpresa(3L);
        verify(compraRepository).delete(c);
    }

    @Test
    void compras_eliminarUnaAprobadaCuyasSalasYaSeUsaronResponde409() {
        Compra c = compraAprobada(10);
        when(compraRepository.findById(1L)).thenReturn(Optional.of(c));
        when(saldoSalasService.obtener(3L)).thenReturn(new SaldoSalasDTO(3L, 10, 4, 1, 5, 5));

        assertThatThrownBy(() -> compras.eliminarCompra(1L)).satisfies(e -> esperar(e, HttpStatus.CONFLICT));
        verify(compraRepository, never()).delete(any(Compra.class));
    }

    @Test
    void paquetes_lasConsultasUsanElRepositorioYElMapper() {
        List<Paquete> lista = List.of(new Paquete());
        List<PaqueteDTO> dtos = List.of(paqueteDto(1L));
        when(paqueteRepository.findAll()).thenReturn(lista);
        when(paqueteRepository.findByEsActivoTrue()).thenReturn(lista);
        when(paqueteMapper.toDtoList(lista)).thenReturn(dtos);

        assertThat(paquetes.obtenerTodos()).isSameAs(dtos);
        assertThat(paquetes.obtenerActivos()).isSameAs(dtos);
    }

    @Test
    void paquetes_obtenerPorIdYPorNombre() {
        Paquete p = new Paquete();
        when(paqueteRepository.findById(1L)).thenReturn(Optional.of(p));
        when(paqueteRepository.findById(9L)).thenReturn(Optional.empty());
        when(paqueteRepository.findByNombre("Básico")).thenReturn(Optional.of(p));
        when(paqueteRepository.findByNombre("Nada")).thenReturn(Optional.empty());
        when(paqueteMapper.toDto(p)).thenReturn(paqueteDto(1L));

        assertThat(paquetes.obtenerPorId(1L).id()).isEqualTo(1L);
        assertThat(paquetes.obtenerPorNombre("Básico").id()).isEqualTo(1L);
        assertThatThrownBy(() -> paquetes.obtenerPorId(9L)).satisfies(e -> esperar(e, HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> paquetes.obtenerPorNombre("Nada")).satisfies(e -> esperar(e, HttpStatus.NOT_FOUND));
    }

    @Test
    void paquetes_activarLoDejaActivoYActualizaLaFecha() {
        Paquete p = new Paquete();
        p.setId(1L);
        p.setEsActivo(false);
        when(paqueteRepository.findById(1L)).thenReturn(Optional.of(p));

        paquetes.activarPaquete(1L);

        assertThat(p.getEsActivo()).isTrue();
        assertThat(p.getActualizadoEn()).isNotNull();
        verify(paqueteRepository).save(p);
    }

    @Test
    void paquetes_validarRechazaDatosNulosNombresLargosYNulos() {
        assertThatThrownBy(() -> PaqueteService.validar(null)).satisfies(e -> esperar(e, HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> PaqueteService.validar(
            new PaqueteDTO(null, null, 5, BigDecimal.ONE, null, null, null, null)))
            .satisfies(e -> esperar(e, HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> PaqueteService.validar(
            new PaqueteDTO(null, "N".repeat(500), 5, BigDecimal.ONE, null, null, null, null)))
            .satisfies(e -> esperar(e, HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> PaqueteService.validar(
            new PaqueteDTO(null, "Nombre", null, BigDecimal.ONE, null, null, null, null)))
            .satisfies(e -> esperar(e, HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> PaqueteService.validar(
            new PaqueteDTO(null, "Nombre", 5, null, null, null, null, null)))
            .satisfies(e -> esperar(e, HttpStatus.BAD_REQUEST));
    }

    @Test
    void paquetes_validarLimpiaLosEspaciosRepetidos() {
        assertThat(PaqueteService.validar(
            new PaqueteDTO(null, "  Plan   Básico  ", 5, new BigDecimal("10.50"), null, null, null, null)))
            .isEqualTo("Plan Básico");
    }
}
