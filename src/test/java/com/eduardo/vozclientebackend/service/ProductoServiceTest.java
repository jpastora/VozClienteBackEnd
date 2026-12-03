package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.ProductoDTO;
import com.eduardo.vozclientebackend.dto.ProductoRequestDTO;
import com.eduardo.vozclientebackend.enums.EstadoCuenta;
import com.eduardo.vozclientebackend.enums.RolCuenta;
import com.eduardo.vozclientebackend.exceptions.ProductoDuplicadoException;
import com.eduardo.vozclientebackend.mappers.ProductoMapper;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.models.Producto;
import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.repository.ProductoRepository;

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
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas del alta, consulta, edición y baja de productos, incluida la restricción al representante. */
@ExtendWith(MockitoExtension.class)
class ProductoServiceTest {

    private static final Long EMPRESA = 7L;

    @Mock private ProductoRepository productoRepository;
    @Mock private UsuarioActualService usuarioActualService;
    @Mock private CuentaRepository cuentaRepository;

    private final ProductoMapper mapper = Mappers.getMapper(ProductoMapper.class);
    private ProductoService servicio;

    @BeforeEach
    void preparar() {
        servicio = new ProductoService(productoRepository, mapper, usuarioActualService, cuentaRepository);
        lenient().when(usuarioActualService.empresaEfectiva()).thenReturn(EMPRESA);
        lenient().when(usuarioActualService.obtenerCuentaActual())
            .thenReturn(cuenta(1L, RolCuenta.CLIENTE_ADMINISTRADOR, EMPRESA, EstadoCuenta.ACTIVA));
        lenient().when(productoRepository.save(any(Producto.class))).thenAnswer(i -> i.getArgument(0));
    }

    private void comoRepresentante(Long id) {
        when(usuarioActualService.obtenerCuentaActual())
            .thenReturn(cuenta(id, RolCuenta.REPRESENTANTE, EMPRESA, EstadoCuenta.ACTIVA));
    }

    private static Cuenta cuenta(Long id, RolCuenta rol, Long empresaId, EstadoCuenta estado) {
        Cuenta c = new Cuenta();
        c.setId(id);
        c.setRol(rol);
        c.setEmpresaId(empresaId);
        c.setEstado(estado);
        return c;
    }

    private static Producto producto(Long id, Long representanteId) {
        Producto p = new Producto();
        p.setId(id);
        p.setEmpresaId(EMPRESA);
        p.setNombre("Producto " + id);
        p.setEsActivo(true);
        p.setRepresentanteId(representanteId);
        return p;
    }

    private static ProductoRequestDTO request(String nombre, Boolean activo, Long representanteId) {
        return new ProductoRequestDTO(nombre, "desc", "cat", activo, representanteId);
    }

    // ---------- crear ----------

    @Test
    void crearProducto_normalizaElNombreYLoDejaActivoPorDefecto() {
        ProductoDTO creado = servicio.crearProducto(request("  Taladro  ", null, null));

        ArgumentCaptor<Producto> captor = ArgumentCaptor.forClass(Producto.class);
        verify(productoRepository).save(captor.capture());
        Producto guardado = captor.getValue();
        assertThat(guardado.getNombre()).isEqualTo("Taladro");
        assertThat(guardado.getEmpresaId()).isEqualTo(EMPRESA);
        assertThat(guardado.getEsActivo()).isTrue();
        assertThat(guardado.getVersion()).isZero();
        assertThat(guardado.getCreadoEn()).isNotNull();
        assertThat(guardado.getActualizadoEn()).isEqualTo(guardado.getCreadoEn());
        assertThat(creado.nombre()).isEqualTo("Taladro");
    }

    @Test
    void crearProducto_respetaElEstadoIndicado() {
        servicio.crearProducto(request("Sierra", false, null));

        ArgumentCaptor<Producto> captor = ArgumentCaptor.forClass(Producto.class);
        verify(productoRepository).save(captor.capture());
        assertThat(captor.getValue().getEsActivo()).isFalse();
    }

    @Test
    void crearProducto_conRepresentanteValidoLoAsigna() {
        when(cuentaRepository.findById(9L))
            .thenReturn(Optional.of(cuenta(9L, RolCuenta.REPRESENTANTE, EMPRESA, EstadoCuenta.ACTIVA)));

        servicio.crearProducto(request("Lijadora", true, 9L));

        ArgumentCaptor<Producto> captor = ArgumentCaptor.forClass(Producto.class);
        verify(productoRepository).save(captor.capture());
        assertThat(captor.getValue().getRepresentanteId()).isEqualTo(9L);
    }

    @Test
    void crearProducto_conNombreRepetidoLanzaDuplicado() {
        when(productoRepository.existeNombreEnEmpresa(EMPRESA, "Taladro", null)).thenReturn(true);

        assertThatThrownBy(() -> servicio.crearProducto(request("Taladro", true, null)))
            .isInstanceOf(ProductoDuplicadoException.class);
        verify(productoRepository, never()).save(any());
    }

    @Test
    void crearProducto_conRepresentanteInexistenteFalla() {
        when(cuentaRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.crearProducto(request("Taladro", true, 9L)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("no existe");
    }

    @Test
    void crearProducto_conRepresentanteDeOtraEmpresaFalla() {
        when(cuentaRepository.findById(9L))
            .thenReturn(Optional.of(cuenta(9L, RolCuenta.REPRESENTANTE, 99L, EstadoCuenta.ACTIVA)));

        assertThatThrownBy(() -> servicio.crearProducto(request("Taladro", true, 9L)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("REPRESENTANTE");
    }

    @Test
    void crearProducto_conRepresentanteQueNoTieneEseRolFalla() {
        when(cuentaRepository.findById(9L))
            .thenReturn(Optional.of(cuenta(9L, RolCuenta.CLIENTE_ADMINISTRADOR, EMPRESA, EstadoCuenta.ACTIVA)));

        assertThatThrownBy(() -> servicio.crearProducto(request("Taladro", true, 9L)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void crearProducto_conRepresentanteInactivoFalla() {
        when(cuentaRepository.findById(9L))
            .thenReturn(Optional.of(cuenta(9L, RolCuenta.REPRESENTANTE, EMPRESA, EstadoCuenta.INACTIVA)));

        assertThatThrownBy(() -> servicio.crearProducto(request("Taladro", true, 9L)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void crearProducto_unRepresentanteNoPuede() {
        comoRepresentante(3L);

        assertThatThrownBy(() -> servicio.crearProducto(request("Taladro", true, null)))
            .isInstanceOf(AccessDeniedException.class);
        verify(productoRepository, never()).save(any());
    }

    // ---------- listar ----------

    @SuppressWarnings("unchecked")
    private Page<Producto> paginaDe(Producto... productos) {
        return new PageImpl<>(List.of(productos));
    }

    @Test
    void listarProductos_sinFiltrosNoFiltraNada() {
        when(productoRepository.buscarProductos(eq(EMPRESA), eq(null), eq(null), eq(null), any(Pageable.class)))
            .thenReturn(paginaDe(producto(1L, null)));

        Page<ProductoDTO> resultado = servicio.listarProductos(0, "  ", "");

        assertThat(resultado.getContent()).hasSize(1);
    }

    @Test
    void listarProductos_traduceNombreYEstadoActivo() {
        when(productoRepository.buscarProductos(eq(EMPRESA), eq(null), eq("tal"), eq(true), any(Pageable.class)))
            .thenReturn(paginaDe(producto(1L, null)));

        assertThat(servicio.listarProductos(2, " tal ", "activo").getContent()).hasSize(1);

        ArgumentCaptor<Pageable> pag = ArgumentCaptor.forClass(Pageable.class);
        verify(productoRepository).buscarProductos(eq(EMPRESA), eq(null), eq("tal"), eq(true), pag.capture());
        assertThat(pag.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pag.getValue().getPageSize()).isEqualTo(10);
    }

    @Test
    void listarProductos_traduceEstadoInactivo() {
        when(productoRepository.buscarProductos(eq(EMPRESA), eq(null), eq(null), eq(false), any(Pageable.class)))
            .thenReturn(paginaDe());

        assertThat(servicio.listarProductos(0, null, "INACTIVO").getContent()).isEmpty();
    }

    @Test
    void listarProductos_conEstadoDesconocidoFalla() {
        assertThatThrownBy(() -> servicio.listarProductos(0, null, "raro"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("ACTIVO o INACTIVO");
    }

    @Test
    void listarProductos_elRepresentanteSoloVeLosSuyos() {
        comoRepresentante(5L);
        when(productoRepository.buscarProductos(eq(EMPRESA), eq(5L), eq(null), eq(null), any(Pageable.class)))
            .thenReturn(paginaDe(producto(1L, 5L)));

        assertThat(servicio.listarProductos(0, null, null).getContent()).hasSize(1);
    }

    // ---------- obtener ----------

    @Test
    void obtenerPorId_devuelveElProductoDeLaEmpresa() {
        when(productoRepository.findByIdAndEmpresaId(3L, EMPRESA)).thenReturn(Optional.of(producto(3L, null)));

        assertThat(servicio.obtenerPorId(3L).id()).isEqualTo(3L);
    }

    @Test
    void obtenerPorId_inexistenteFalla() {
        when(productoRepository.findByIdAndEmpresaId(3L, EMPRESA)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.obtenerPorId(3L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void obtenerPorId_elRepresentanteUsaLaBusquedaRestringida() {
        comoRepresentante(5L);
        when(productoRepository.findByIdAndEmpresaIdAndRepresentanteId(3L, EMPRESA, 5L))
            .thenReturn(Optional.of(producto(3L, 5L)));

        assertThat(servicio.obtenerPorId(3L).representanteId()).isEqualTo(5L);
        verify(productoRepository, never()).findByIdAndEmpresaId(anyLong(), anyLong());
    }

    @Test
    void obtenerPorId_elRepresentanteNoVeProductosAjenos() {
        comoRepresentante(5L);
        when(productoRepository.findByIdAndEmpresaIdAndRepresentanteId(3L, EMPRESA, 5L))
            .thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.obtenerPorId(3L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void obtenerTodosPorEmpresa_sinFiltroDevuelveTodos() {
        when(productoRepository.findByEmpresaId(EMPRESA))
            .thenReturn(List.of(producto(1L, null), producto(2L, 5L)));

        assertThat(servicio.obtenerTodosPorEmpresa()).hasSize(2);
    }

    @Test
    void obtenerTodosPorEmpresa_elRepresentanteSoloRecibeSusProductos() {
        comoRepresentante(5L);
        when(productoRepository.findByEmpresaId(EMPRESA))
            .thenReturn(List.of(producto(1L, null), producto(2L, 5L)));

        assertThat(servicio.obtenerTodosPorEmpresa()).extracting(ProductoDTO::id).containsExactly(2L);
    }

    @Test
    void obtenerActivosPorEmpresa_sinFiltroYConFiltro() {
        when(productoRepository.findByEmpresaIdAndEsActivoTrue(EMPRESA))
            .thenReturn(List.of(producto(1L, null), producto(2L, 5L)));

        assertThat(servicio.obtenerActivosPorEmpresa()).hasSize(2);

        comoRepresentante(5L);
        assertThat(servicio.obtenerActivosPorEmpresa()).extracting(ProductoDTO::id).containsExactly(2L);
    }

    // ---------- actualizar ----------

    @Test
    void actualizarProducto_cambiaLosCamposYConservaElRepresentanteSiNoVieneUno() {
        Producto existente = producto(3L, 5L);
        when(productoRepository.findByIdAndEmpresaId(3L, EMPRESA)).thenReturn(Optional.of(existente));

        ProductoDTO dto = servicio.actualizarProducto(3L, request(" Nuevo ", null, null));

        assertThat(existente.getNombre()).isEqualTo("Nuevo");
        assertThat(existente.getDescripcion()).isEqualTo("desc");
        assertThat(existente.getCategoria()).isEqualTo("cat");
        assertThat(existente.getEsActivo()).isTrue();
        assertThat(existente.getRepresentanteId()).isEqualTo(5L);
        assertThat(existente.getActualizadoEn()).isNotNull();
        assertThat(dto.nombre()).isEqualTo("Nuevo");
    }

    @Test
    void actualizarProducto_cambiaEstadoYRepresentante() {
        Producto existente = producto(3L, 5L);
        when(productoRepository.findByIdAndEmpresaId(3L, EMPRESA)).thenReturn(Optional.of(existente));
        when(cuentaRepository.findById(8L))
            .thenReturn(Optional.of(cuenta(8L, RolCuenta.REPRESENTANTE, EMPRESA, EstadoCuenta.ACTIVA)));

        servicio.actualizarProducto(3L, request("Otro", false, 8L));

        assertThat(existente.getEsActivo()).isFalse();
        assertThat(existente.getRepresentanteId()).isEqualTo(8L);
    }

    @Test
    void actualizarProducto_inexistenteFalla() {
        when(productoRepository.findByIdAndEmpresaId(3L, EMPRESA)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.actualizarProducto(3L, request("X", true, null)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void actualizarProducto_conNombreDeOtroProductoFalla() {
        when(productoRepository.findByIdAndEmpresaId(3L, EMPRESA)).thenReturn(Optional.of(producto(3L, null)));
        when(productoRepository.existeNombreEnEmpresa(EMPRESA, "Repetido", 3L)).thenReturn(true);

        assertThatThrownBy(() -> servicio.actualizarProducto(3L, request("Repetido", true, null)))
            .isInstanceOf(ProductoDuplicadoException.class);
    }

    @Test
    void actualizarProducto_unRepresentanteNoPuede() {
        comoRepresentante(5L);

        assertThatThrownBy(() -> servicio.actualizarProducto(3L, request("X", true, null)))
            .isInstanceOf(AccessDeniedException.class);
    }

    // ---------- desactivar / eliminar ----------

    @Test
    void desactivarProducto_loDejaInactivo() {
        Producto existente = producto(3L, null);
        when(productoRepository.findByIdAndEmpresaId(3L, EMPRESA)).thenReturn(Optional.of(existente));

        servicio.desactivarProducto(3L);

        assertThat(existente.getEsActivo()).isFalse();
        verify(productoRepository).save(existente);
    }

    @Test
    void desactivarProducto_inexistenteFalla() {
        when(productoRepository.findByIdAndEmpresaId(3L, EMPRESA)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.desactivarProducto(3L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void desactivarYEliminar_unRepresentanteNoPuede() {
        comoRepresentante(5L);

        assertThatThrownBy(() -> servicio.desactivarProducto(3L)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> servicio.eliminarProducto(3L)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void eliminarProducto_loBorra() {
        Producto existente = producto(3L, null);
        when(productoRepository.findByIdAndEmpresaId(3L, EMPRESA)).thenReturn(Optional.of(existente));

        servicio.eliminarProducto(3L);

        verify(productoRepository).delete(existente);
    }

    @Test
    void eliminarProducto_inexistenteFalla() {
        when(productoRepository.findByIdAndEmpresaId(3L, EMPRESA)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.eliminarProducto(3L)).isInstanceOf(IllegalArgumentException.class);
    }
}
