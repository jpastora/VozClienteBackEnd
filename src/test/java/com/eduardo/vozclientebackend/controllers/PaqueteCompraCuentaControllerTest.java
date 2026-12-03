package com.eduardo.vozclientebackend.controllers;

import com.eduardo.vozclientebackend.dto.CambiarEstadoRequestDTO;
import com.eduardo.vozclientebackend.dto.CambiarRolRequestDTO;
import com.eduardo.vozclientebackend.dto.CambioRolDTO;
import com.eduardo.vozclientebackend.dto.CompraDTO;
import com.eduardo.vozclientebackend.dto.CrearCuentaDTO;
import com.eduardo.vozclientebackend.dto.CuentaGlobalDTO;
import com.eduardo.vozclientebackend.dto.EditarCuentaDTO;
import com.eduardo.vozclientebackend.dto.PagoPaqueteDTO;
import com.eduardo.vozclientebackend.dto.PaqueteDTO;
import com.eduardo.vozclientebackend.enums.RolCuenta;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.security.AccesoEmpresa;
import com.eduardo.vozclientebackend.service.CompraService;
import com.eduardo.vozclientebackend.service.EliminacionService;
import com.eduardo.vozclientebackend.service.CuentaService;
import com.eduardo.vozclientebackend.service.PaqueteService;
import com.eduardo.vozclientebackend.service.UsuarioActualService;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Los controladores de paquetes, compras y cuentas delegan en su servicio y arman la respuesta HTTP. */
class PaqueteCompraCuentaControllerTest {

    // ---------- Paquetes ----------

    private final PaqueteService paqueteService = mock(PaqueteService.class);
    private final PaqueteController paquetes = new PaqueteController(paqueteService);

    private static PaqueteDTO paquete(Long id) {
        return new PaqueteDTO(id, "Básico", 10, new BigDecimal("25.00"), true, false, null, null);
    }

    @Test
    void paquetes_crearResponde201() {
        PaqueteDTO entrada = paquete(null);
        when(paqueteService.crearPaquete(entrada)).thenReturn(paquete(1L));

        ResponseEntity<PaqueteDTO> r = paquetes.crearPaquete(entrada);

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(r.getBody().id()).isEqualTo(1L);
    }

    @Test
    void paquetes_actualizarYConsultasResponden200() {
        when(paqueteService.actualizarPaquete(1L, paquete(1L))).thenReturn(paquete(1L));
        when(paqueteService.obtenerTodos()).thenReturn(List.of(paquete(1L), paquete(2L)));
        when(paqueteService.obtenerActivos()).thenReturn(List.of(paquete(1L)));
        when(paqueteService.obtenerPorId(1L)).thenReturn(paquete(1L));
        when(paqueteService.obtenerPorNombre("Básico")).thenReturn(paquete(1L));

        assertThat(paquetes.actualizarPaquete(1L, paquete(1L)).getBody().id()).isEqualTo(1L);
        assertThat(paquetes.obtenerTodos().getBody()).hasSize(2);
        assertThat(paquetes.obtenerActivos().getBody()).hasSize(1);
        assertThat(paquetes.obtenerPorId(1L).getBody().nombre()).isEqualTo("Básico");
        assertThat(paquetes.obtenerPorNombre("Básico").getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void paquetes_activarDesactivarYEliminarResponden204() {
        assertThat(paquetes.desactivarPaquete(1L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(paquetes.activarPaquete(1L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(paquetes.eliminarPaquete(1L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        verify(paqueteService).desactivarPaquete(1L);
        verify(paqueteService).activarPaquete(1L);
        verify(paqueteService).eliminarPaquete(1L);
    }

    @Test
    void paquetes_recomendarYQuitarRecomendado() {
        when(paqueteService.recomendar(1L)).thenReturn(paquete(1L));
        when(paqueteService.quitarRecomendado(1L)).thenReturn(paquete(1L));

        assertThat(paquetes.recomendar(1L).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(paquetes.quitarRecomendado(1L).getBody().id()).isEqualTo(1L);
    }

    @Test
    void paquetes_unErrorDelServicioSePropaga() {
        when(paqueteService.obtenerPorId(9L)).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> paquetes.obtenerPorId(9L)).isInstanceOf(ResponseStatusException.class);
    }

    // ---------- Compras ----------

    private final AccesoEmpresa acceso = mock(AccesoEmpresa.class);
    private final CompraService compraService = mock(CompraService.class);
    private final UsuarioActualService usuarioActual = mock(UsuarioActualService.class);
    private final CompraController compras = new CompraController(acceso, compraService, usuarioActual);

    private static CompraDTO compra(Long id, Long empresaId) {
        return new CompraDTO(id, empresaId, 3L, 4L, new BigDecimal("25.00"), 10, null, "ref", UUID.randomUUID(), null);
    }

    @Test
    void compras_crearUsaLaCuentaActualYResponde201() {
        Cuenta yo = new Cuenta();
        yo.setId(4L);
        PagoPaqueteDTO pago = new PagoPaqueteDTO(3L, UUID.randomUUID(), "Ana", "4111111111111111", "12/30", "123");
        when(usuarioActual.obtenerCuentaActual()).thenReturn(yo);
        when(compraService.comprarPaquete(pago, yo)).thenReturn(compra(1L, 7L));

        ResponseEntity<CompraDTO> r = compras.crearCompra(pago);

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(r.getBody().id()).isEqualTo(1L);
    }

    @Test
    void compras_listarTodasFiltraPorLasEmpresasAccesibles() {
        List<CompraDTO> todas = List.of(compra(1L, 7L), compra(2L, 8L));
        when(compraService.obtenerTodas()).thenReturn(todas);
        when(acceso.filtrar(any(), any())).thenReturn(List.of(todas.get(0)));

        assertThat(compras.obtenerTodasLasCompras().getBody()).containsExactly(todas.get(0));
    }

    @Test
    void compras_obtenerPorIdValidaLaEmpresaDeLaCompra() {
        when(compraService.obtenerPorId(1L)).thenReturn(compra(1L, 7L));

        assertThat(compras.obtenerCompraPorId(1L).getBody().id()).isEqualTo(1L);
        verify(acceso).exigirEmpresa(7L);
    }

    @Test
    void compras_siLaEmpresaNoEsAccesibleNoSeDevuelveLaCompra() {
        when(compraService.obtenerPorId(1L)).thenReturn(compra(1L, 7L));
        doThrow(new ResponseStatusException(HttpStatus.NOT_FOUND)).when(acceso).exigirEmpresa(7L);

        assertThatThrownBy(() -> compras.obtenerCompraPorId(1L)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void compras_porEmpresaValidaElAccesoAntesDeConsultar() {
        doThrow(new ResponseStatusException(HttpStatus.NOT_FOUND)).when(acceso).exigirEmpresa(8L);

        assertThatThrownBy(() -> compras.obtenerComprasPorEmpresa(8L)).isInstanceOf(ResponseStatusException.class);
        verify(compraService, never()).obtenerPorEmpresa(8L);

        when(compraService.obtenerPorEmpresa(7L)).thenReturn(List.of(compra(1L, 7L)));
        assertThat(compras.obtenerComprasPorEmpresa(7L).getBody()).hasSize(1);
    }

    @Test
    void compras_porCuentaYPorPaquete() {
        when(compraService.obtenerPorCuentaId(4L)).thenReturn(List.of(compra(1L, 7L)));
        List<CompraDTO> delPaquete = List.of(compra(1L, 7L), compra(2L, 8L));
        when(compraService.obtenerPorPaquete(3L)).thenReturn(delPaquete);
        when(acceso.filtrar(any(), any())).thenReturn(List.of(delPaquete.get(0)));

        assertThat(compras.obtenerComprasPorCuenta(4L).getBody()).hasSize(1);
        verify(acceso).exigirCuenta(4L);
        assertThat(compras.obtenerComprasPorPaquete(3L).getBody()).hasSize(1);
    }

    @Test
    void compras_eliminarResponde204() {
        assertThat(compras.eliminarCompra(1L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(compraService).eliminarCompra(1L);
    }

    // ---------- Cuentas ----------

    private final CuentaService cuentaService = mock(CuentaService.class);
    private final EliminacionService eliminacion = mock(EliminacionService.class);
    private final CuentaController cuentas = new CuentaController(cuentaService, eliminacion);

    private static CuentaGlobalDTO cuentaDto(Long id) {
        return new CuentaGlobalDTO(id, 7L, "Acme", "Ana", "ana@x.com", RolCuenta.REPRESENTANTE, null,
            null, 1, null, null, false, false, null);
    }

    @Test
    void cuentas_crearResponde201() {
        CrearCuentaDTO entrada = new CrearCuentaDTO("Ana Pérez", "ana@x.com", RolCuenta.REPRESENTANTE, 7L);
        when(cuentaService.crearCuenta(entrada)).thenReturn(cuentaDto(1L));

        ResponseEntity<CuentaGlobalDTO> r = cuentas.crearCuenta(entrada);

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(r.getBody().id()).isEqualTo(1L);
    }

    @Test
    void cuentas_listarConYSinFiltroDeEmpresa() {
        when(cuentaService.listarCuentas(null)).thenReturn(List.of(cuentaDto(1L), cuentaDto(2L)));
        when(cuentaService.listarCuentas(7L)).thenReturn(List.of(cuentaDto(1L)));

        assertThat(cuentas.listarCuentas(null).getBody()).hasSize(2);
        assertThat(cuentas.listarCuentas(7L).getBody()).hasSize(1);
    }

    @Test
    void cuentas_editarCambiarRolYCambiarEstadoDelegan() {
        EditarCuentaDTO edicion = new EditarCuentaDTO("Ana", "ana@x.com", 7L, 1);
        CambiarRolRequestDTO rol = new CambiarRolRequestDTO(RolCuenta.CLIENTE_ADMINISTRADOR, 1, 7L);
        CambiarEstadoRequestDTO estado = new CambiarEstadoRequestDTO(false, 1);
        when(cuentaService.editarCuenta(1L, edicion)).thenReturn(cuentaDto(1L));
        when(cuentaService.cambiarRol(1L, rol)).thenReturn(cuentaDto(1L));
        when(cuentaService.cambiarEstado(1L, estado)).thenReturn(cuentaDto(1L));

        assertThat(cuentas.editarCuenta(1L, edicion).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cuentas.cambiarRol(1L, rol).getBody().id()).isEqualTo(1L);
        assertThat(cuentas.cambiarEstado(1L, estado).getBody().id()).isEqualTo(1L);
    }

    @Test
    void cuentas_reenviarContrasenaHistorialYEliminar() {
        when(cuentaService.reenviarContrasenaTemporal(1L)).thenReturn(cuentaDto(1L));
        when(cuentaService.obtenerHistorial(1L))
            .thenReturn(List.of(new CambioRolDTO(1L, 1L, 2L, "REPRESENTANTE", "CLIENTE_ADMINISTRADOR", null)));

        assertThat(cuentas.reenviarContrasenaTemporal(1L).getBody().id()).isEqualTo(1L);
        assertThat(cuentas.obtenerHistorial(1L).getBody()).hasSize(1);
        assertThat(cuentas.eliminarCuenta(1L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(eliminacion).eliminarCuenta(1L);
    }
}
