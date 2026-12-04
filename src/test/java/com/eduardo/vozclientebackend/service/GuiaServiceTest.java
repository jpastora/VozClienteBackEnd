package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.GuiaDTO;
import com.eduardo.vozclientebackend.mappers.GuiaMapper;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.models.Empresa;
import com.eduardo.vozclientebackend.models.Guia;
import com.eduardo.vozclientebackend.repository.CuentaRepository;
import com.eduardo.vozclientebackend.repository.EmpresaRepository;
import com.eduardo.vozclientebackend.repository.GuiaRepository;

import jakarta.persistence.EntityNotFoundException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas de las guías de preguntas: validaciones, relaciones y edición. */
@ExtendWith(MockitoExtension.class)
class GuiaServiceTest {

    @Mock private GuiaRepository guiaRepository;
    @Mock private EmpresaRepository empresaRepository;
    @Mock private CuentaRepository cuentaRepository;

    private final GuiaMapper mapper = Mappers.getMapper(GuiaMapper.class);

    private GuiaService servicio() {
        return new GuiaService(guiaRepository, empresaRepository, cuentaRepository, mapper);
    }

    private static GuiaDTO dto(String titulo, List<String> preguntas, Long empresaId, Long cuentaId) {
        return new GuiaDTO(null, titulo, preguntas, empresaId, cuentaId);
    }

    private static Empresa empresa(Long id) {
        Empresa e = new Empresa();
        e.setId(id);
        return e;
    }

    private static Cuenta cuenta(Long id) {
        Cuenta c = new Cuenta();
        c.setId(id);
        return c;
    }

    @Test
    void crearGuia_datosValidos_laGuardaConSuEmpresaYCuenta() {
        when(empresaRepository.findById(2L)).thenReturn(Optional.of(empresa(2L)));
        when(cuentaRepository.findById(3L)).thenReturn(Optional.of(cuenta(3L)));
        when(guiaRepository.save(any(Guia.class))).thenAnswer(i -> i.getArgument(0));

        GuiaDTO creada = servicio().crearGuia(dto("Guía", List.of("¿Qué opina?"), 2L, 3L));

        assertThat(creada.titulo()).isEqualTo("Guía");
        assertThat(creada.empresaId()).isEqualTo(2L);
        assertThat(creada.cuentaId()).isEqualTo(3L);
        assertThat(creada.preguntas()).containsExactly("¿Qué opina?");
    }

    @Test
    void crearGuia_tituloVacio_responde400() {
        assertThatThrownBy(() -> servicio().crearGuia(dto("  ", List.of("p"), 2L, 3L)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("título");
        verify(guiaRepository, never()).save(any());
    }

    @Test
    void crearGuia_sinPreguntas_falla() {
        assertThatThrownBy(() -> servicio().crearGuia(dto("T", List.of(), 2L, 3L)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("pregunta");
        assertThatThrownBy(() -> servicio().crearGuia(dto("T", null, 2L, 3L)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void crearGuia_sinEmpresaOSinCuenta_falla() {
        assertThatThrownBy(() -> servicio().crearGuia(dto("T", List.of("p"), null, 3L)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("empresa");
        assertThatThrownBy(() -> servicio().crearGuia(dto("T", List.of("p"), 2L, null)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("cuenta");
    }

    @Test
    void crearGuia_empresaInexistente_noSeEncuentra() {
        when(empresaRepository.findById(2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio().crearGuia(dto("T", List.of("p"), 2L, 3L)))
            .isInstanceOf(EntityNotFoundException.class)
            .hasMessageContaining("empresa");
    }

    @Test
    void crearGuia_cuentaInexistente_noSeEncuentra() {
        when(empresaRepository.findById(2L)).thenReturn(Optional.of(empresa(2L)));
        when(cuentaRepository.findById(3L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio().crearGuia(dto("T", List.of("p"), 2L, 3L)))
            .isInstanceOf(EntityNotFoundException.class)
            .hasMessageContaining("cuenta");
    }

    @Test
    void obtenerGuiaPorId_inexistente_noSeEncuentra() {
        when(guiaRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio().obtenerGuiaPorId(9L)).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void obtenerGuiaPorId_devuelveLaGuia() {
        Guia guia = new Guia();
        guia.setTitulo("Guía");
        guia.setEmpresa(empresa(2L));
        guia.setCuenta(cuenta(3L));
        when(guiaRepository.findById(1L)).thenReturn(Optional.of(guia));

        assertThat(servicio().obtenerGuiaPorId(1L).titulo()).isEqualTo("Guía");
    }

    @Test
    void obtenerGuiasPorEmpresa_empresaInexistente_noSeEncuentra() {
        when(empresaRepository.existsById(2L)).thenReturn(false);

        assertThatThrownBy(() -> servicio().obtenerGuiasPorEmpresa(2L)).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void obtenerGuiasPorEmpresa_devuelveLasDeEsaEmpresa() {
        Guia guia = new Guia();
        guia.setTitulo("Guía");
        guia.setEmpresa(empresa(2L));
        guia.setCuenta(cuenta(3L));
        when(empresaRepository.existsById(2L)).thenReturn(true);
        when(guiaRepository.findAllByEmpresaId(2L)).thenReturn(List.of(guia));

        assertThat(servicio().obtenerGuiasPorEmpresa(2L)).hasSize(1);
    }

    @Test
    void actualizarGuia_reemplazaTituloYPreguntasPeroNoLaEmpresa() {
        Guia existente = new Guia();
        existente.setTitulo("Vieja");
        existente.setEmpresa(empresa(2L));
        existente.setCuenta(cuenta(3L));
        existente.setPreguntas(new ArrayList<>(List.of("vieja 1", "vieja 2")));
        when(guiaRepository.findById(1L)).thenReturn(Optional.of(existente));
        when(guiaRepository.save(existente)).thenReturn(existente);

        GuiaDTO resultado = servicio().actualizarGuia(1L, dto("Nueva", List.of("nueva"), 2L, 3L));

        assertThat(resultado.titulo()).isEqualTo("Nueva");
        assertThat(resultado.preguntas()).containsExactly("nueva");
        assertThat(resultado.empresaId()).isEqualTo(2L);
    }

    @Test
    void actualizarGuia_inexistente_noSeEncuentra() {
        when(guiaRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio().actualizarGuia(9L, dto("T", List.of("p"), 2L, 3L)))
            .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void eliminarGuia_existente_laBorra() {
        when(guiaRepository.existsById(1L)).thenReturn(true);

        servicio().eliminarGuia(1L);

        verify(guiaRepository).deleteById(1L);
    }

    @Test
    void eliminarGuia_inexistente_noSeEncuentra() {
        when(guiaRepository.existsById(1L)).thenReturn(false);

        assertThatThrownBy(() -> servicio().eliminarGuia(1L)).isInstanceOf(EntityNotFoundException.class);
        verify(guiaRepository, never()).deleteById(any());
    }
}
