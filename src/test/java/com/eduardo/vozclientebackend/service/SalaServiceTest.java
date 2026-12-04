package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.SalaDTO;
import com.eduardo.vozclientebackend.enums.EstadoEntrevista;
import com.eduardo.vozclientebackend.enums.EstadoSala;
import com.eduardo.vozclientebackend.exceptions.SalaNoEliminableException;
import com.eduardo.vozclientebackend.mappers.SalaMapper;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.models.Entrevista;
import com.eduardo.vozclientebackend.models.Producto;
import com.eduardo.vozclientebackend.models.Sala;
import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.repository.EntrevistaRepository;
import com.eduardo.vozclientebackend.repository.GrabacionRepository;
import com.eduardo.vozclientebackend.repository.ProductoRepository;
import com.eduardo.vozclientebackend.repository.SalaRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas de la creación, consulta, respuesta y eliminación de salas. */
@ExtendWith(MockitoExtension.class)
class SalaServiceTest {

    @Mock private SalaRepository salaRepository;
    @Mock private CuentaRepository cuentaRepository;
    @Mock private ProductoRepository productoRepository;
    @Mock private EntrevistaRepository entrevistaRepository;
    @Mock private GrabacionRepository grabacionRepository;
    @Mock private SaldoSalasService saldoSalasService;

    private final SalaMapper mapper = Mappers.getMapper(SalaMapper.class);
    private SalaService servicio;

    @BeforeEach
    void preparar() {
        servicio = new SalaService(salaRepository, cuentaRepository, productoRepository, mapper,
            entrevistaRepository, grabacionRepository, saldoSalasService);
        lenient().when(salaRepository.save(any(Sala.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static Sala sala(Long id, EstadoSala estado) {
        Sala s = new Sala();
        s.setId(id);
        s.setProductoId(4L);
        s.setCreadoPorId(2L);
        s.setToken("tok");
        s.setEstado(estado);
        s.setEmitidaEn(OffsetDateTime.now().minusDays(1));
        s.setVenceEn(OffsetDateTime.now().plusDays(6));
        return s;
    }

    private static Producto producto() {
        Producto p = new Producto();
        p.setId(4L);
        p.setEmpresaId(7L);
        p.setNombre("Taladro");
        return p;
    }

    private static SalaDTO dto(Long productoId, Long creadoPorId) {
        return new SalaDTO(null, productoId, creadoPorId, null, null, null, null, null, null, null);
    }

    // ---------- crear ----------

    @Test
    void crearSala_validaLosDatosObligatorios() {
        assertThatThrownBy(() -> servicio.crearSala(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.crearSala(dto(4L, null))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.crearSala(dto(null, 2L))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void crearSala_conCuentaInexistenteFalla() {
        when(cuentaRepository.findById(2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.crearSala(dto(4L, 2L))).hasMessageContaining("cuenta");
    }

    @Test
    void crearSala_conProductoInexistenteFalla() {
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(new Cuenta()));
        when(productoRepository.findById(4L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.crearSala(dto(4L, 2L))).hasMessageContaining("producto");
    }

    @Test
    void crearSala_generaTokenYVencimientoASieteDias() {
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(new Cuenta()));
        when(productoRepository.findById(4L)).thenReturn(Optional.of(producto()));
        when(salaRepository.existsByToken(any())).thenReturn(false);

        SalaDTO creada = servicio.crearSala(dto(4L, 2L));

        verify(saldoSalasService).exigirSalaDisponible(7L);
        ArgumentCaptor<Sala> captor = ArgumentCaptor.forClass(Sala.class);
        verify(salaRepository).save(captor.capture());
        Sala guardada = captor.getValue();
        assertThat(guardada.getEstado()).isEqualTo(EstadoSala.PENDIENTE);
        assertThat(guardada.getToken()).hasSize(43).matches("[A-Za-z0-9_-]+");
        assertThat(guardada.getVenceEn()).isEqualTo(guardada.getEmitidaEn().plusDays(7));
        assertThat(guardada.getProductoId()).isEqualTo(4L);
        assertThat(guardada.getCreadoPorId()).isEqualTo(2L);
        assertThat(creada.token()).isEqualTo(guardada.getToken());
    }

    @Test
    void crearSala_reintentaSiElTokenYaExiste() {
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(new Cuenta()));
        when(productoRepository.findById(4L)).thenReturn(Optional.of(producto()));
        when(salaRepository.existsByToken(any())).thenReturn(true, false);

        servicio.crearSala(dto(4L, 2L));

        verify(salaRepository, org.mockito.Mockito.times(2)).existsByToken(any());
    }

    @Test
    void crearSala_sinSaldoNoGuarda() {
        when(cuentaRepository.findById(2L)).thenReturn(Optional.of(new Cuenta()));
        when(productoRepository.findById(4L)).thenReturn(Optional.of(producto()));
        org.mockito.Mockito.doThrow(new IllegalStateException("sin saldo"))
            .when(saldoSalasService).exigirSalaDisponible(7L);

        assertThatThrownBy(() -> servicio.crearSala(dto(4L, 2L))).hasMessageContaining("sin saldo");
        verify(salaRepository, never()).save(any());
    }

    // ---------- consultar ----------

    @Test
    void obtenerPorToken_incluyeElNombreDelProducto() {
        when(salaRepository.findByToken("tok")).thenReturn(Optional.of(sala(1L, EstadoSala.PENDIENTE)));
        when(productoRepository.findById(4L)).thenReturn(Optional.of(producto()));

        assertThat(servicio.obtenerPorToken("tok").productoNombre()).isEqualTo("Taladro");
    }

    @Test
    void obtenerPorToken_sinProductoDejaElNombreNulo() {
        when(salaRepository.findByToken("tok")).thenReturn(Optional.of(sala(1L, EstadoSala.PENDIENTE)));
        when(productoRepository.findById(4L)).thenReturn(Optional.empty());

        assertThat(servicio.obtenerPorToken("tok").productoNombre()).isNull();
    }

    @Test
    void obtenerPorToken_inexistenteFalla() {
        when(salaRepository.findByToken("x")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.obtenerPorToken("x")).hasMessageContaining("no encontrada");
    }

    @Test
    void obtenerPorProducto_listaLasSalas() {
        when(productoRepository.findById(4L)).thenReturn(Optional.of(producto()));
        when(salaRepository.findByProductoId(4L)).thenReturn(List.of(sala(1L, EstadoSala.PENDIENTE)));

        assertThat(servicio.obtenerPorProducto(4L)).hasSize(1);
    }

    @Test
    void obtenerPorProducto_inexistenteFalla() {
        when(productoRepository.findById(4L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.obtenerPorProducto(4L)).hasMessageContaining("no existe");
    }

    // ---------- eliminar ----------

    @Test
    void eliminarSala_inexistenteFalla() {
        when(salaRepository.findByToken("x")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.eliminarSala("x")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void eliminarSala_yaRespondidaNoSePuede() {
        when(salaRepository.findByToken("tok")).thenReturn(Optional.of(sala(1L, EstadoSala.RESPONDIDO)));

        assertThatThrownBy(() -> servicio.eliminarSala("tok")).isInstanceOf(SalaNoEliminableException.class);
    }

    @Test
    void eliminarSala_conGrabacionNoSePuede() {
        Entrevista e = new Entrevista();
        e.setId(9L);
        when(salaRepository.findByToken("tok")).thenReturn(Optional.of(sala(1L, EstadoSala.PENDIENTE)));
        when(entrevistaRepository.findBySalaId(1L)).thenReturn(List.of(e));
        when(grabacionRepository.existsByEntrevistaId(9L)).thenReturn(true);

        assertThatThrownBy(() -> servicio.eliminarSala("tok")).isInstanceOf(SalaNoEliminableException.class);
        verify(salaRepository, never()).delete(any());
    }

    @Test
    void eliminarSala_sinUsoBorraLaEntrevistaYLaSala() {
        Entrevista e = new Entrevista();
        e.setId(9L);
        Sala s = sala(1L, EstadoSala.PENDIENTE);
        when(salaRepository.findByToken("tok")).thenReturn(Optional.of(s));
        when(entrevistaRepository.findBySalaId(1L)).thenReturn(List.of(e));
        when(grabacionRepository.existsByEntrevistaId(9L)).thenReturn(false);

        servicio.eliminarSala("tok");

        verify(entrevistaRepository).deleteAll(List.of(e));
        verify(salaRepository).delete(s);
    }

    // ---------- responder ----------

    @Test
    void responderSala_inexistenteFalla() {
        when(salaRepository.findByToken("x")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.responderSala("x", "Ana")).hasMessageContaining("no encontrada");
    }

    @Test
    void responderSala_pendienteQuedaRespondida() {
        Sala s = sala(1L, EstadoSala.PENDIENTE);
        when(salaRepository.findByToken("tok")).thenReturn(Optional.of(s));

        SalaDTO dto = servicio.responderSala("tok", "Ana");

        assertThat(dto.estado()).isEqualTo(EstadoSala.RESPONDIDO);
        assertThat(dto.nombreConsumidor()).isEqualTo("Ana");
        assertThat(s.getAceptoGrabacionEn()).isNotNull();
    }

    @Test
    void responderSala_expiradaPorFechaLaMarcaYFalla() {
        Sala s = sala(1L, EstadoSala.PENDIENTE);
        s.setVenceEn(OffsetDateTime.now().minusMinutes(1));
        when(salaRepository.findByToken("tok")).thenReturn(Optional.of(s));

        assertThatThrownBy(() -> servicio.responderSala("tok", "Ana")).hasMessageContaining("expirado");
        assertThat(s.getEstado()).isEqualTo(EstadoSala.EXPIRADO);
        verify(salaRepository).save(s);
    }

    @Test
    void responderSala_yaExpiradaFalla() {
        when(salaRepository.findByToken("tok")).thenReturn(Optional.of(sala(1L, EstadoSala.EXPIRADO)));

        assertThatThrownBy(() -> servicio.responderSala("tok", "Ana")).hasMessageContaining("expirado");
    }

    @Test
    void responderSala_reingresoDeLaMismaPersonaConLlamadaEnCursoLoPermite() {
        Sala s = sala(1L, EstadoSala.RESPONDIDO);
        s.setNombreConsumidor("Ana");
        when(salaRepository.findByToken("tok")).thenReturn(Optional.of(s));
        when(entrevistaRepository.existsBySalaIdAndEstado(1L, EstadoEntrevista.EN_CURSO)).thenReturn(true);

        SalaDTO dto = servicio.responderSala("tok", " ana ");

        assertThat(dto.estado()).isEqualTo(EstadoSala.RESPONDIDO);
        verify(salaRepository, never()).save(any());
    }

    @Test
    void responderSala_otraPersonaOSinLlamadaEnCursoEsRechazada() {
        Sala s = sala(1L, EstadoSala.RESPONDIDO);
        s.setNombreConsumidor("Ana");
        when(salaRepository.findByToken("tok")).thenReturn(Optional.of(s));
        lenient().when(entrevistaRepository.existsBySalaIdAndEstado(1L, EstadoEntrevista.EN_CURSO)).thenReturn(false);

        assertThatThrownBy(() -> servicio.responderSala("tok", "Ana")).hasMessageContaining("ya fue utilizado");
        assertThatThrownBy(() -> servicio.responderSala("tok", "Luis")).hasMessageContaining("ya fue utilizado");
    }
}
