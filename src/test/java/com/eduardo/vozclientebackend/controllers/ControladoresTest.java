package com.eduardo.vozclientebackend.controllers;

import com.eduardo.vozclientebackend.dto.AnalisisDTO;
import com.eduardo.vozclientebackend.dto.ConsumoSalaDTO;
import com.eduardo.vozclientebackend.dto.CuentaDTO;
import com.eduardo.vozclientebackend.dto.EmpresaDTO;
import com.eduardo.vozclientebackend.dto.EntrevistaDTO;
import com.eduardo.vozclientebackend.dto.EntrevistaDetalleDTO;
import com.eduardo.vozclientebackend.dto.EntrevistaListadoDTO;
import com.eduardo.vozclientebackend.dto.EstadisticasDTO;
import com.eduardo.vozclientebackend.dto.FinalizarGrabacionDTO;
import com.eduardo.vozclientebackend.dto.FragmentoAckDTO;
import com.eduardo.vozclientebackend.dto.GrabacionDTO;
import com.eduardo.vozclientebackend.dto.GuiaDTO;
import com.eduardo.vozclientebackend.dto.MencionCompetenciaDTO;
import com.eduardo.vozclientebackend.dto.PanelGlobalDTO;
import com.eduardo.vozclientebackend.dto.ProductoDTO;
import com.eduardo.vozclientebackend.dto.ProductoRequestDTO;
import com.eduardo.vozclientebackend.dto.SaldoSalasDTO;
import com.eduardo.vozclientebackend.dto.SalaDTO;
import com.eduardo.vozclientebackend.dto.TranscripcionDTO;
import com.eduardo.vozclientebackend.dto.ActualizarRepresentanteDTO;
import com.eduardo.vozclientebackend.dto.CrearRepresentanteDTO;
import com.eduardo.vozclientebackend.enums.CanalGrabacion;
import com.eduardo.vozclientebackend.security.AccesoEmpresa;
import com.eduardo.vozclientebackend.service.AnalisisService;
import com.eduardo.vozclientebackend.service.EliminacionService;
import com.eduardo.vozclientebackend.service.EmpresaService;
import com.eduardo.vozclientebackend.service.EntrevistaDetalleService;
import com.eduardo.vozclientebackend.service.EntrevistaService;
import com.eduardo.vozclientebackend.service.EstadisticasService;
import com.eduardo.vozclientebackend.service.GrabacionService;
import com.eduardo.vozclientebackend.service.GuiaService;
import com.eduardo.vozclientebackend.service.PanelGlobalService;
import com.eduardo.vozclientebackend.service.ProductoService;
import com.eduardo.vozclientebackend.service.RepresentanteService;
import com.eduardo.vozclientebackend.service.SaldoSalasService;
import com.eduardo.vozclientebackend.service.SalaService;
import com.eduardo.vozclientebackend.service.TranscripcionService;
import com.eduardo.vozclientebackend.service.UsuarioActualService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pruebas de los controladores: cada uno comprueba el acceso por empresa, delega en el servicio
 * y devuelve el código HTTP esperado. Las reglas de negocio se prueban en los servicios.
 */
@ExtendWith(MockitoExtension.class)
class ControladoresTest {

    @Mock private AccesoEmpresa acceso;
    @Mock private EliminacionService eliminacion;

    // ---------- empresas ----------

    @Test
    void empresaController_cubreElCrud() {
        EmpresaService servicio = mock(EmpresaService.class);
        EmpresaController c = new EmpresaController(servicio, eliminacion);
        EmpresaDTO dto = mock(EmpresaDTO.class);
        when(servicio.crearEmpresa(dto)).thenReturn(dto);
        when(servicio.obtenerTodas()).thenReturn(List.of(dto));
        when(servicio.obtenerPorId(1L)).thenReturn(dto);
        when(servicio.actualizarEmpresa(1L, dto)).thenReturn(dto);

        assertThat(c.crearEmpresa(dto).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(c.obtenerTodasLasEmpresas().getBody()).hasSize(1);
        assertThat(c.obtenerEmpresaPorId(1L).getBody()).isSameAs(dto);
        assertThat(c.actualizarEmpresa(1L, dto).getBody()).isSameAs(dto);
        assertThat(c.eliminarEmpresa(1L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(eliminacion).eliminarEmpresa(1L);
    }

    // ---------- productos ----------

    @Test
    void productoController_cubreElCrud() {
        ProductoService servicio = mock(ProductoService.class);
        ProductoController c = new ProductoController(servicio, eliminacion);
        ProductoRequestDTO request = new ProductoRequestDTO("Taladro", null, null, true, null);
        ProductoDTO dto = mock(ProductoDTO.class);
        Page<ProductoDTO> pagina = new PageImpl<>(List.of(dto));
        when(servicio.crearProducto(request)).thenReturn(dto);
        when(servicio.listarProductos(0, "ta", "ACTIVO")).thenReturn(pagina);
        when(servicio.obtenerActivosPorEmpresa()).thenReturn(List.of(dto));
        when(servicio.obtenerPorId(2L)).thenReturn(dto);
        when(servicio.actualizarProducto(2L, request)).thenReturn(dto);

        assertThat(c.crearProducto(request).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(c.listarProductos(0, "ta", "ACTIVO").getBody()).isSameAs(pagina);
        assertThat(c.obtenerActivos().getBody()).hasSize(1);
        assertThat(c.obtenerPorId(2L).getBody()).isSameAs(dto);
        assertThat(c.actualizarProducto(2L, request).getBody()).isSameAs(dto);
        assertThat(c.desactivarProducto(2L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(c.eliminarProducto(2L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(servicio).desactivarProducto(2L);
        verify(eliminacion).eliminarProducto(2L);
    }

    @Test
    void productoController_rechazaUnaPaginaNegativa() {
        ProductoController c = new ProductoController(mock(ProductoService.class), eliminacion);

        assertThatThrownBy(() -> c.listarProductos(-1, null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---------- representantes ----------

    @Test
    void representanteController_cubreLasOperaciones() {
        RepresentanteService servicio = mock(RepresentanteService.class);
        RepresentanteController c = new RepresentanteController(servicio, eliminacion);
        CuentaDTO cuenta = mock(CuentaDTO.class);
        CrearRepresentanteDTO crear = new CrearRepresentanteDTO("Ana", "ana@x.com");
        ActualizarRepresentanteDTO actualizar = new ActualizarRepresentanteDTO("Ana", null, 1);
        when(servicio.crearRepresentante(crear)).thenReturn(cuenta);
        when(servicio.listarRepresentantes()).thenReturn(List.of(cuenta));
        when(servicio.obtenerRepresentante(1L)).thenReturn(cuenta);
        when(servicio.reenviarContrasenaTemporal(1L)).thenReturn(cuenta);
        when(servicio.activarRepresentante(1L)).thenReturn(cuenta);
        when(servicio.desactivarRepresentante(1L)).thenReturn(cuenta);
        when(servicio.actualizarRepresentante(1L, actualizar)).thenReturn(cuenta);

        assertThat(c.crearRepresentante(crear).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(c.listarRepresentantes().getBody()).hasSize(1);
        assertThat(c.obtenerRepresentante(1L).getBody()).isSameAs(cuenta);
        assertThat(c.reenviarContrasenaTemporal(1L).getBody()).isSameAs(cuenta);
        assertThat(c.activarRepresentante(1L).getBody()).isSameAs(cuenta);
        assertThat(c.desactivarRepresentante(1L).getBody()).isSameAs(cuenta);
        assertThat(c.actualizarRepresentante(1L, actualizar).getBody()).isSameAs(cuenta);
        assertThat(c.eliminarRepresentante(1L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(eliminacion).eliminarRepresentante(1L);
    }

    // ---------- salas ----------

    @Test
    void salaController_validaElAccesoYDelega() {
        SalaService servicio = mock(SalaService.class);
        SalaController c = new SalaController(acceso, servicio);
        SalaDTO dto = mock(SalaDTO.class);
        when(dto.productoId()).thenReturn(4L);
        when(dto.creadoPorId()).thenReturn(2L);
        when(servicio.crearSala(dto)).thenReturn(dto);
        when(servicio.obtenerPorToken("tok")).thenReturn(dto);
        when(servicio.obtenerPorProducto(4L)).thenReturn(List.of(dto));
        when(servicio.responderSala("tok", "Ana")).thenReturn(dto);

        assertThat(c.crearSala(dto).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(c.obtenerPorToken("tok").getBody()).isSameAs(dto);
        assertThat(c.obtenerPorProducto(4L).getBody()).hasSize(1);
        assertThat(c.responderSala("tok", "Ana").getBody()).isSameAs(dto);
        assertThat(c.eliminarSala("tok").getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(acceso, atLeastOnce()).exigirProducto(4L);
        verify(acceso).exigirCuentaActual(2L);
        verify(acceso).exigirSalaPorToken("tok");
        verify(servicio).eliminarSala("tok");
    }

    // ---------- guías ----------

    @Test
    void guiaController_validaElAccesoYDelega() {
        GuiaService servicio = mock(GuiaService.class);
        GuiaController c = new GuiaController(acceso, servicio);
        GuiaDTO dto = mock(GuiaDTO.class);
        when(dto.empresaId()).thenReturn(7L);
        when(dto.cuentaId()).thenReturn(1L);
        when(servicio.crearGuia(dto)).thenReturn(dto);
        when(servicio.obtenerGuiaPorId(3L)).thenReturn(dto);
        when(servicio.obtenerGuiasPorEmpresa(7L)).thenReturn(List.of(dto));
        when(servicio.actualizarGuia(3L, dto)).thenReturn(dto);

        assertThat(c.crearGuia(dto).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(c.obtenerGuiaPorId(3L).getBody()).isSameAs(dto);
        assertThat(c.obtenerGuiasPorEmpresa(7L).getBody()).hasSize(1);
        assertThat(c.actualizarGuia(3L, dto).getBody()).isSameAs(dto);
        assertThat(c.eliminarGuia(3L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(acceso, atLeastOnce()).exigirEmpresa(7L);
        verify(acceso).exigirCuentaActual(1L);
        verify(servicio).eliminarGuia(3L);
    }

    // ---------- entrevistas ----------

    @Test
    void entrevistaController_validaElAccesoYDelega() {
        EntrevistaService servicio = mock(EntrevistaService.class);
        EntrevistaDetalleService detalle = mock(EntrevistaDetalleService.class);
        EntrevistaController c = new EntrevistaController(acceso, servicio, eliminacion, detalle);
        EntrevistaDTO dto = mock(EntrevistaDTO.class);
        when(dto.salaId()).thenReturn(11L);
        EntrevistaDetalleDTO det = mock(EntrevistaDetalleDTO.class);
        Page<EntrevistaDTO> pagina = new PageImpl<>(List.of(dto));
        Page<EntrevistaListadoDTO> listado = new PageImpl<>(List.of());
        when(servicio.iniciarEntrevista(dto)).thenReturn(dto);
        when(servicio.obtenerPorId(1L)).thenReturn(dto);
        when(servicio.obtenerPorSala(11L)).thenReturn(List.of(dto));
        when(servicio.obtenerPorRepresentante(21L)).thenReturn(List.of(dto));
        when(servicio.finalizarEntrevista(1L)).thenReturn(dto);
        when(servicio.reportarFallo(1L)).thenReturn(dto);
        when(servicio.listarEntrevistas(0, 3L, "FINALIZADA")).thenReturn(pagina);
        when(servicio.listarEntrevistasDetalladas(0, 3L, "FINALIZADA")).thenReturn(listado);
        when(detalle.obtenerDetalle(1L)).thenReturn(det);

        assertThat(c.iniciarEntrevista(dto).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(c.obtenerPorId(1L).getBody()).isSameAs(dto);
        assertThat(c.obtenerPorSala(11L).getBody()).hasSize(1);
        assertThat(c.obtenerPorRepresentante(21L).getBody()).hasSize(1);
        assertThat(c.finalizarEntrevista(1L).getBody()).isSameAs(dto);
        assertThat(c.reportarFallo(1L).getBody()).isSameAs(dto);
        assertThat(c.listarEntrevistas(0, 3L, "FINALIZADA").getBody()).isSameAs(pagina);
        assertThat(c.listarEntrevistasDetalladas(0, 3L, "FINALIZADA").getBody()).isSameAs(listado);
        assertThat(c.obtenerDetalle(1L).getBody()).isSameAs(det);
        assertThat(c.eliminarEntrevista(1L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(acceso).exigirCuenta(21L);
        verify(eliminacion).eliminarEntrevista(1L);
    }

    // ---------- grabaciones ----------

    @Test
    void grabacionController_validaElAccesoYDelega() {
        GrabacionService servicio = mock(GrabacionService.class);
        GrabacionController c = new GrabacionController(acceso, servicio);
        GrabacionDTO dto = mock(GrabacionDTO.class);
        FragmentoAckDTO ack = mock(FragmentoAckDTO.class);
        MockMultipartFile archivo = new MockMultipartFile("archivo", "a.webm", "video/webm", new byte[]{1});
        FinalizarGrabacionDTO cierre = mock(FinalizarGrabacionDTO.class);
        when(cierre.duracionSegundos()).thenReturn(30);
        when(cierre.tieneAudioCliente()).thenReturn(true);
        when(cierre.esParcial()).thenReturn(false);
        when(servicio.crearYGuardarGrabacionWebm(1L, archivo, 30, true, false)).thenReturn(dto);
        when(servicio.iniciarGrabacion(1L)).thenReturn(dto);
        when(servicio.recibirFragmento(1L, CanalGrabacion.CLIENTE, 0, archivo, "h")).thenReturn(ack);
        when(servicio.finalizarGrabacion(1L, 30, true, false)).thenReturn(dto);
        when(servicio.obtenerPorEntrevistaId(1L)).thenReturn(dto);

        assertThat(c.subirGrabacion(1L, archivo, 30, true, false).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(c.iniciar(1L).getBody()).isSameAs(dto);
        assertThat(c.recibirFragmento(1L, CanalGrabacion.CLIENTE, 0, archivo, "h").getBody()).isSameAs(ack);
        assertThat(c.finalizar(1L, cierre).getBody()).isSameAs(dto);
        assertThat(c.obtenerPorEntrevistaId(1L).getBody()).isSameAs(dto);
        verify(acceso, org.mockito.Mockito.times(5)).exigirEntrevista(1L);
    }

    // ---------- transcripciones y análisis ----------

    @Test
    void transcripcionController_validaElAccesoYDelega() {
        TranscripcionService servicio = mock(TranscripcionService.class);
        TranscripcionController c = new TranscripcionController(acceso, servicio);
        TranscripcionDTO dto = mock(TranscripcionDTO.class);
        when(servicio.solicitarTranscripcion(30L)).thenReturn(dto);
        when(servicio.obtenerPorId(2L)).thenReturn(dto);
        when(servicio.obtenerPorGrabacionId(30L)).thenReturn(dto);

        assertThat(c.solicitar(30L).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(c.reintentar(30L).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(c.obtenerPorId(2L).getBody()).isSameAs(dto);
        assertThat(c.obtenerPorGrabacion(30L).getBody()).isSameAs(dto);
        verify(acceso, org.mockito.Mockito.times(3)).exigirGrabacion(30L);
        verify(acceso).exigirTranscripcion(2L);
    }

    @Test
    void analisisController_devuelve204SiNoHayMenciones() {
        AnalisisService servicio = mock(AnalisisService.class);
        AnalisisController c = new AnalisisController(servicio, acceso);
        AnalisisDTO dto = mock(AnalisisDTO.class);
        MencionCompetenciaDTO mencion = mock(MencionCompetenciaDTO.class);
        when(servicio.procesarAnalisis(5L)).thenReturn(dto);
        when(servicio.obtenerAnalisis(5L)).thenReturn(dto);
        when(servicio.obtenerMencionesPorTranscripcion(5L)).thenReturn(List.of(mencion)).thenReturn(List.of());

        assertThat(c.procesarAnalisis(5L).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(c.obtenerAnalisisPorTranscripcion(5L).getBody()).isSameAs(dto);
        assertThat(c.obtenerMencionesCompetencia(5L).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(c.obtenerMencionesCompetencia(5L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    // ---------- estadísticas, saldo y panel ----------

    @Test
    void estadisticasController_pasaLosFiltros() {
        EstadisticasService servicio = mock(EstadisticasService.class);
        EstadisticasController c = new EstadisticasController(servicio);
        EstadisticasDTO dto = mock(EstadisticasDTO.class);
        LocalDate desde = LocalDate.of(2026, 5, 1);
        LocalDate hasta = LocalDate.of(2026, 5, 31);
        when(servicio.obtenerEstadisticas(3L, desde, hasta)).thenReturn(dto);

        ResponseEntity<EstadisticasDTO> respuesta = c.obtenerEstadisticas(3L, desde, hasta);

        assertThat(respuesta.getBody()).isSameAs(dto);
    }

    @Test
    void saldoController_usaLaEmpresaEfectiva() {
        UsuarioActualService usuario = mock(UsuarioActualService.class);
        SaldoSalasService servicio = mock(SaldoSalasService.class);
        SaldoController c = new SaldoController(usuario, servicio);
        SaldoSalasDTO saldo = mock(SaldoSalasDTO.class);
        ConsumoSalaDTO consumo = mock(ConsumoSalaDTO.class);
        when(usuario.empresaEfectiva()).thenReturn(7L);
        when(servicio.obtener(7L)).thenReturn(saldo);
        when(servicio.consumos(7L)).thenReturn(List.of(consumo));

        assertThat(c.obtener().getBody()).isSameAs(saldo);
        assertThat(c.consumos().getBody()).hasSize(1);
    }

    @Test
    void panelGlobalController_devuelveElPanel() {
        PanelGlobalService servicio = mock(PanelGlobalService.class);
        PanelGlobalDTO panel = mock(PanelGlobalDTO.class);
        when(servicio.obtener()).thenReturn(panel);

        assertThat(new PanelGlobalController(servicio).obtener().getBody()).isSameAs(panel);
        verify(servicio).obtener();
    }
}
