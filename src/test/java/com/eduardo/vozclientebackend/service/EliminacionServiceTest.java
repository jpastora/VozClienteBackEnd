package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.enums.EstadoEntrevista;
import com.eduardo.vozclientebackend.enums.RolCuenta;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.models.Empresa;
import com.eduardo.vozclientebackend.models.Entrevista;
import com.eduardo.vozclientebackend.models.Producto;
import com.eduardo.vozclientebackend.repository.CambioRolRepository;
import com.eduardo.vozclientebackend.repository.CompraRepository;
import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.repository.EmpresaRepository;
import com.eduardo.vozclientebackend.repository.EntrevistaRepository;
import com.eduardo.vozclientebackend.repository.GrabacionRepository;
import com.eduardo.vozclientebackend.repository.GuiaRepository;
import com.eduardo.vozclientebackend.repository.ProductoRepository;
import com.eduardo.vozclientebackend.repository.SalaRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pruebas de las eliminaciones con validación de integridad: nada se borra en cascada, solo el
 * administrador de la plataforma elimina y los bloqueos se informan con detalle (409).
 */
@ExtendWith(MockitoExtension.class)
class EliminacionServiceTest {

    @Mock private EmpresaRepository empresaRepository;
    @Mock private CuentaRepository cuentaRepository;
    @Mock private ProductoRepository productoRepository;
    @Mock private CompraRepository compraRepository;
    @Mock private GuiaRepository guiaRepository;
    @Mock private SalaRepository salaRepository;
    @Mock private EntrevistaRepository entrevistaRepository;
    @Mock private GrabacionRepository grabacionRepository;
    @Mock private CambioRolRepository cambioRolRepository;
    @Mock private UsuarioActualService usuarioActualService;

    private EliminacionService servicio;

    @BeforeEach
    void preparar() {
        servicio = new EliminacionService(empresaRepository, cuentaRepository, productoRepository,
            compraRepository, guiaRepository, salaRepository, entrevistaRepository, grabacionRepository,
            cambioRolRepository, usuarioActualService);
    }

    private static Cuenta cuenta(Long id, RolCuenta rol, String nombre) {
        Cuenta c = new Cuenta();
        c.setId(id);
        c.setRol(rol);
        c.setNombreCompleto(nombre);
        return c;
    }

    private void actuaComo(Cuenta cuenta) {
        lenient().when(usuarioActualService.obtenerCuentaActual()).thenReturn(cuenta);
    }

    private void actuaComoAdministrador() {
        actuaComo(cuenta(1L, RolCuenta.ADMINISTRADOR, "Admin"));
    }

    private static void esperaConflicto(Throwable error, String... fragmentos) {
        assertThat(error).isInstanceOfSatisfying(ResponseStatusException.class, e -> {
            assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            for (String fragmento : fragmentos) {
                assertThat(e.getReason()).contains(fragmento);
            }
        });
    }

    private static void esperaNoEncontrado(Throwable error) {
        assertThat(error).isInstanceOfSatisfying(ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    // ---------------------------------------------------------------- empresa

    @Test
    void soloElAdministradorEliminaEmpresas() {
        actuaComo(cuenta(2L, RolCuenta.CLIENTE_ADMINISTRADOR, "Cliente"));

        assertThatThrownBy(() -> servicio.eliminarEmpresa(5L)).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(empresaRepository);
    }

    @Test
    void eliminarEmpresaInexistenteResponde404() {
        actuaComoAdministrador();
        when(empresaRepository.findById(5L)).thenReturn(Optional.empty());

        esperaNoEncontrado(catchThrowable(() -> servicio.eliminarEmpresa(5L)));
    }

    @Test
    void empresaConCuentasYProductosNoSeEliminaYElMensajeLosDetalla() {
        actuaComoAdministrador();
        Empresa empresa = new Empresa();
        empresa.setNombre("Acme");
        when(empresaRepository.findById(5L)).thenReturn(Optional.of(empresa));
        when(cuentaRepository.countByEmpresaId(5L)).thenReturn(2L);
        when(productoRepository.countByEmpresaId(5L)).thenReturn(1L);

        Throwable error = catchThrowable(() -> servicio.eliminarEmpresa(5L));

        esperaConflicto(error, "«Acme»", "2 cuentas y 1 producto", "Primero depura");
        verify(empresaRepository, never()).delete(empresa);
    }

    @Test
    void conTresBloqueosElMensajeUsaComasYUnaY() {
        actuaComoAdministrador();
        Empresa empresa = new Empresa();
        empresa.setNombre("Acme");
        when(empresaRepository.findById(5L)).thenReturn(Optional.of(empresa));
        when(cuentaRepository.countByEmpresaId(5L)).thenReturn(1L);
        when(productoRepository.countByEmpresaId(5L)).thenReturn(2L);
        when(compraRepository.countByEmpresaId(5L)).thenReturn(3L);

        esperaConflicto(catchThrowable(() -> servicio.eliminarEmpresa(5L)),
            "1 cuenta, 2 productos y 3 compras");
    }

    @Test
    void empresaSinDatosRelacionadosSeEliminaYSeConfirmaEnLaBase() {
        actuaComoAdministrador();
        Empresa empresa = new Empresa();
        empresa.setNombre("Vacía");
        when(empresaRepository.findById(5L)).thenReturn(Optional.of(empresa));

        servicio.eliminarEmpresa(5L);

        verify(empresaRepository).delete(empresa);
        verify(empresaRepository).flush();
    }

    // --------------------------------------------------------------- producto

    @Test
    void eliminarProductoDeOtraEmpresaResponde404() {
        actuaComoAdministrador();
        when(usuarioActualService.empresaEfectiva()).thenReturn(5L);
        when(productoRepository.findByIdAndEmpresaId(9L, 5L)).thenReturn(Optional.empty());

        esperaNoEncontrado(catchThrowable(() -> servicio.eliminarProducto(9L)));
    }

    @Test
    void productoConSalasNoSeElimina() {
        actuaComoAdministrador();
        Producto producto = new Producto();
        producto.setNombre("Bot");
        when(usuarioActualService.empresaEfectiva()).thenReturn(5L);
        when(productoRepository.findByIdAndEmpresaId(9L, 5L)).thenReturn(Optional.of(producto));
        when(salaRepository.countByProductoId(9L)).thenReturn(1L);

        esperaConflicto(catchThrowable(() -> servicio.eliminarProducto(9L)), "«Bot»", "1 sala");
        verify(productoRepository, never()).delete(producto);
    }

    @Test
    void productoSinSalasSeElimina() {
        actuaComoAdministrador();
        Producto producto = new Producto();
        producto.setNombre("Bot");
        when(usuarioActualService.empresaEfectiva()).thenReturn(5L);
        when(productoRepository.findByIdAndEmpresaId(9L, 5L)).thenReturn(Optional.of(producto));

        servicio.eliminarProducto(9L);

        verify(productoRepository).delete(producto);
        verify(productoRepository).flush();
    }

    // ----------------------------------------------------------------- cuenta

    @Test
    void eliminarCuentaInexistenteResponde404() {
        actuaComoAdministrador();
        when(cuentaRepository.findById(7L)).thenReturn(Optional.empty());

        esperaNoEncontrado(catchThrowable(() -> servicio.eliminarCuenta(7L)));
    }

    @Test
    void nadiePuedeEliminarSuPropiaCuenta() {
        Cuenta yo = cuenta(1L, RolCuenta.ADMINISTRADOR, "Admin");
        actuaComo(yo);
        when(cuentaRepository.findById(1L)).thenReturn(Optional.of(yo));

        esperaConflicto(catchThrowable(() -> servicio.eliminarCuenta(1L)), "tu propia cuenta");
        verify(cuentaRepository, never()).delete(yo);
    }

    @Test
    void noSePuedeEliminarAlUnicoAdministrador() {
        actuaComoAdministrador();
        Cuenta otro = cuenta(3L, RolCuenta.ADMINISTRADOR, "Otro admin");
        when(cuentaRepository.findById(3L)).thenReturn(Optional.of(otro));
        when(cuentaRepository.findByRol(RolCuenta.ADMINISTRADOR)).thenReturn(List.of(otro));

        esperaConflicto(catchThrowable(() -> servicio.eliminarCuenta(3L)), "único administrador");
        verify(cuentaRepository, never()).delete(otro);
    }

    @Test
    void conVariosAdministradoresSePuedeEliminarUno() {
        Cuenta yo = cuenta(1L, RolCuenta.ADMINISTRADOR, "Admin");
        actuaComo(yo);
        Cuenta otro = cuenta(3L, RolCuenta.ADMINISTRADOR, "Otro admin");
        when(cuentaRepository.findById(3L)).thenReturn(Optional.of(otro));
        when(cuentaRepository.findByRol(RolCuenta.ADMINISTRADOR)).thenReturn(List.of(yo, otro));

        servicio.eliminarCuenta(3L);

        verify(cuentaRepository).delete(otro);
    }

    @Test
    void cuentaConDatosAsociadosNoSeEliminaYSeListanLosBloqueos() {
        actuaComoAdministrador();
        Cuenta ana = cuenta(2L, RolCuenta.REPRESENTANTE, "Ana Pérez");
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(ana));
        when(productoRepository.countByRepresentanteId(2L)).thenReturn(2L);
        when(entrevistaRepository.countByRepresentanteId(2L)).thenReturn(1L);
        when(salaRepository.countByCreadoPorId(2L)).thenReturn(4L);

        Throwable error = catchThrowable(() -> servicio.eliminarCuenta(2L));

        esperaConflicto(error, "«Ana Pérez»", "2 productos asignados, 1 entrevista y 4 salas creadas",
            "desactiva la cuenta");
        verify(cuentaRepository, never()).delete(ana);
        verify(cambioRolRepository, never()).deleteByCuentaId(2L);
    }

    @Test
    void cuentaSinDatosSeEliminaConSuHistorialDeRoles() {
        actuaComoAdministrador();
        Cuenta ana = cuenta(2L, RolCuenta.REPRESENTANTE, "Ana Pérez");
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(ana));

        servicio.eliminarCuenta(2L);

        verify(cambioRolRepository).deleteByCuentaId(2L);
        verify(cuentaRepository).delete(ana);
        verify(cuentaRepository).flush();
    }

    @Test
    void losCambiosDeRolHechosAOtrasCuentasBloqueanLaEliminacion() {
        actuaComoAdministrador();
        Cuenta ana = cuenta(2L, RolCuenta.CLIENTE_ADMINISTRADOR, "Ana Pérez");
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(ana));
        when(cambioRolRepository.countByAutorIdAndCuentaIdNot(2L, 2L)).thenReturn(1L);

        esperaConflicto(catchThrowable(() -> servicio.eliminarCuenta(2L)),
            "1 cambio de rol hecho a otras cuentas");
    }

    // ---------------------------------------------------------- representante

    @Test
    void eliminarRepresentanteDeOtraEmpresaResponde404() {
        actuaComoAdministrador();
        when(usuarioActualService.empresaEfectiva()).thenReturn(5L);
        when(cuentaRepository.findByIdAndEmpresaIdAndRol(2L, 5L, RolCuenta.REPRESENTANTE))
            .thenReturn(Optional.empty());

        esperaNoEncontrado(catchThrowable(() -> servicio.eliminarRepresentante(2L)));
    }

    @Test
    void representanteSinDatosSeElimina() {
        actuaComoAdministrador();
        Cuenta rep = cuenta(2L, RolCuenta.REPRESENTANTE, "Rep");
        when(usuarioActualService.empresaEfectiva()).thenReturn(5L);
        when(cuentaRepository.findByIdAndEmpresaIdAndRol(2L, 5L, RolCuenta.REPRESENTANTE))
            .thenReturn(Optional.of(rep));

        servicio.eliminarRepresentante(2L);

        verify(cuentaRepository).delete(rep);
    }

    // ------------------------------------------------------------- entrevista

    private static Entrevista entrevista(EstadoEntrevista estado) {
        Entrevista e = new Entrevista();
        e.setEstado(estado);
        return e;
    }

    @Test
    void eliminarEntrevistaInexistenteResponde404() {
        actuaComoAdministrador();
        when(entrevistaRepository.findById(8L)).thenReturn(Optional.empty());

        esperaNoEncontrado(catchThrowable(() -> servicio.eliminarEntrevista(8L)));
    }

    @Test
    void unaEntrevistaFinalizadaNoSeElimina() {
        actuaComoAdministrador();
        Entrevista finalizada = entrevista(EstadoEntrevista.FINALIZADA);
        when(entrevistaRepository.findById(8L)).thenReturn(Optional.of(finalizada));

        esperaConflicto(catchThrowable(() -> servicio.eliminarEntrevista(8L)), "finalizada");
        verify(entrevistaRepository, never()).delete(finalizada);
    }

    @Test
    void unaEntrevistaConGrabacionNoSeElimina() {
        actuaComoAdministrador();
        Entrevista enCurso = entrevista(EstadoEntrevista.EN_CURSO);
        when(entrevistaRepository.findById(8L)).thenReturn(Optional.of(enCurso));
        when(grabacionRepository.existsByEntrevistaId(8L)).thenReturn(true);

        esperaConflicto(catchThrowable(() -> servicio.eliminarEntrevista(8L)), "grabación");
        verify(entrevistaRepository, never()).delete(enCurso);
    }

    @Test
    void unaEntrevistaFallidaSinGrabacionSeElimina() {
        actuaComoAdministrador();
        Entrevista fallida = entrevista(EstadoEntrevista.FALLIDA);
        when(entrevistaRepository.findById(8L)).thenReturn(Optional.of(fallida));

        servicio.eliminarEntrevista(8L);

        verify(entrevistaRepository).delete(fallida);
        verify(entrevistaRepository).flush();
    }

    private static Throwable catchThrowable(org.assertj.core.api.ThrowableAssert.ThrowingCallable codigo) {
        return org.assertj.core.api.Assertions.catchThrowable(codigo);
    }
}
