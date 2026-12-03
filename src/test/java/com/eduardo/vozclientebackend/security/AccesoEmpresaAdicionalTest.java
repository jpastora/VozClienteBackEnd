package com.eduardo.vozclientebackend.security;

import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.models.Empresa;
import com.eduardo.vozclientebackend.models.Guia;
import com.eduardo.vozclientebackend.models.Sala;
import com.eduardo.vozclientebackend.models.Producto;
import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.repository.EntrevistaRepository;
import com.eduardo.vozclientebackend.repository.GrabacionRepository;
import com.eduardo.vozclientebackend.repository.GuiaRepository;
import com.eduardo.vozclientebackend.repository.ProductoRepository;
import com.eduardo.vozclientebackend.repository.SalaRepository;
import com.eduardo.vozclientebackend.repository.TranscripcionRepository;
import com.eduardo.vozclientebackend.service.UsuarioActualService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Completa el control de acceso: cuentas, guías, token de sala, valores nulos y filtrado de listas. */
class AccesoEmpresaAdicionalTest {

    private UsuarioActualService usuario;
    private CuentaRepository cuentaRepository;
    private SalaRepository salaRepository;
    private ProductoRepository productoRepository;
    private GuiaRepository guiaRepository;
    private AccesoEmpresa acceso;

    @BeforeEach
    void preparar() {
        usuario = mock(UsuarioActualService.class);
        cuentaRepository = mock(CuentaRepository.class);
        salaRepository = mock(SalaRepository.class);
        productoRepository = mock(ProductoRepository.class);
        guiaRepository = mock(GuiaRepository.class);
        acceso = new AccesoEmpresa(usuario, productoRepository, salaRepository, mock(EntrevistaRepository.class),
            mock(GrabacionRepository.class), mock(TranscripcionRepository.class), cuentaRepository, guiaRepository);
        when(usuario.puedeAccederAEmpresa(1L)).thenReturn(true);
        when(usuario.puedeAccederAEmpresa(2L)).thenReturn(false);
    }

    private static void esperar404(Runnable r) {
        assertThatThrownBy(r::run).isInstanceOfSatisfying(ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void conIdentificadorNuloNoSeValidaNada() {
        assertThatCode(() -> {
            acceso.exigirCuenta(null);
            acceso.exigirProducto(null);
            acceso.exigirSala(null);
            acceso.exigirSalaPorToken(null);
            acceso.exigirEntrevista(null);
            acceso.exigirGrabacion(null);
            acceso.exigirTranscripcion(null);
            acceso.exigirGuia(null);
            acceso.exigirCuentaActual(null);
        }).doesNotThrowAnyException();
    }

    @Test
    void exigirCuenta_aceptaLaPropiaEmpresaYRechazaLaAjena() {
        Cuenta propia = new Cuenta();
        propia.setEmpresaId(1L);
        Cuenta ajena = new Cuenta();
        ajena.setEmpresaId(2L);
        when(cuentaRepository.findById(10L)).thenReturn(Optional.of(propia));
        when(cuentaRepository.findById(11L)).thenReturn(Optional.of(ajena));

        assertThatCode(() -> acceso.exigirCuenta(10L)).doesNotThrowAnyException();
        esperar404(() -> acceso.exigirCuenta(11L));
    }

    @Test
    void exigirSalaPorToken_validaElProductoDeLaSala() {
        Sala sala = new Sala();
        sala.setProductoId(5L);
        Producto propio = new Producto();
        propio.setEmpresaId(1L);
        when(salaRepository.findByToken("tok")).thenReturn(Optional.of(sala));
        when(productoRepository.findById(5L)).thenReturn(Optional.of(propio));
        assertThatCode(() -> acceso.exigirSalaPorToken("tok")).doesNotThrowAnyException();

        Producto ajeno = new Producto();
        ajeno.setEmpresaId(2L);
        when(productoRepository.findById(5L)).thenReturn(Optional.of(ajeno));
        esperar404(() -> acceso.exigirSalaPorToken("tok"));
    }

    @Test
    void exigirGuia_validaLaEmpresaDeLaGuia() {
        Empresa mia = new Empresa();
        mia.setId(1L);
        Empresa otra = new Empresa();
        otra.setId(2L);
        Guia propia = new Guia();
        propia.setEmpresa(mia);
        Guia ajena = new Guia();
        ajena.setEmpresa(otra);
        when(guiaRepository.findById(1L)).thenReturn(Optional.of(propia));
        when(guiaRepository.findById(2L)).thenReturn(Optional.of(ajena));

        assertThatCode(() -> acceso.exigirGuia(1L)).doesNotThrowAnyException();
        esperar404(() -> acceso.exigirGuia(2L));
    }

    @Test
    void exigirCuentaActual_soloDejaActuarALaPropiaCuenta() {
        Cuenta yo = new Cuenta();
        yo.setId(7L);
        when(usuario.obtenerCuentaActual()).thenReturn(yo);

        assertThatCode(() -> acceso.exigirCuentaActual(7L)).doesNotThrowAnyException();
        assertThatThrownBy(() -> acceso.exigirCuentaActual(8L)).isInstanceOfSatisfying(ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void filtrar_dejaSoloLosElementosDeLaEmpresaAccesible() {
        record Fila(String nombre, Long empresaId) { }
        List<Fila> filas = List.of(new Fila("a", 1L), new Fila("b", 2L), new Fila("c", 1L));

        assertThat(acceso.filtrar(filas, Fila::empresaId)).extracting(Fila::nombre).containsExactly("a", "c");
    }
}
