package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.EmpresaDTO;
import com.eduardo.vozclientebackend.mappers.EmpresaMapper;
import com.eduardo.vozclientebackend.models.Empresa;
import com.eduardo.vozclientebackend.repository.EmpresaRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas del alta, edición, consulta y baja de empresas. */
@ExtendWith(MockitoExtension.class)
class EmpresaServiceTest {

    @Mock
    private EmpresaRepository empresaRepository;

    private final EmpresaMapper mapper = Mappers.getMapper(EmpresaMapper.class);

    private EmpresaService servicio() {
        return new EmpresaService(empresaRepository, mapper);
    }

    private static Empresa empresa(Long id, String nombre) {
        Empresa e = new Empresa();
        e.setId(id);
        e.setNombre(nombre);
        return e;
    }

    @Test
    void crearEmpresa_ponePorFechasDeCreacionYActualizacionYGuarda() {
        when(empresaRepository.save(any(Empresa.class))).thenAnswer(i -> i.getArgument(0));

        EmpresaDTO creada = servicio().crearEmpresa(new EmpresaDTO(null, "Acme", null, null));

        ArgumentCaptor<Empresa> guardada = ArgumentCaptor.forClass(Empresa.class);
        verify(empresaRepository).save(guardada.capture());
        assertThat(guardada.getValue().getNombre()).isEqualTo("Acme");
        assertThat(guardada.getValue().getCreadoEn()).isNotNull();
        assertThat(guardada.getValue().getActualizadoEn()).isEqualTo(guardada.getValue().getCreadoEn());
        assertThat(creada.nombre()).isEqualTo("Acme");
    }

    @Test
    void actualizarEmpresa_cambiaElNombreYRefrescaLaFechaDeActualizacion() {
        Empresa existente = empresa(4L, "Vieja");
        when(empresaRepository.bloquearEmpresa(4L)).thenReturn(Optional.of(existente));
        when(empresaRepository.save(existente)).thenReturn(existente);

        EmpresaDTO resultado = servicio().actualizarEmpresa(4L, new EmpresaDTO(null, "Nueva", null, null));

        assertThat(resultado.nombre()).isEqualTo("Nueva");
        assertThat(existente.getActualizadoEn()).isNotNull();
    }

    @Test
    void actualizarEmpresa_inexistente_falla() {
        when(empresaRepository.bloquearEmpresa(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio().actualizarEmpresa(9L, new EmpresaDTO(null, "X", null, null)))
            .isInstanceOf(RuntimeException.class)
            .hasMessageContaining("9");
        verify(empresaRepository, never()).save(any());
    }

    @Test
    void obtenerPorId_devuelveLaEmpresa() {
        when(empresaRepository.findById(4L)).thenReturn(Optional.of(empresa(4L, "Acme")));

        assertThat(servicio().obtenerPorId(4L).nombre()).isEqualTo("Acme");
    }

    @Test
    void obtenerPorId_inexistente_falla() {
        when(empresaRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio().obtenerPorId(9L)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void obtenerTodas_devuelveLasEmpresasMapeadas() {
        when(empresaRepository.findAll()).thenReturn(List.of(empresa(1L, "A"), empresa(2L, "B")));

        assertThat(servicio().obtenerTodas()).extracting(EmpresaDTO::nombre).containsExactly("A", "B");
    }

    @Test
    void eliminarEmpresa_laBorraSiExiste() {
        Empresa existente = empresa(4L, "Acme");
        when(empresaRepository.findById(4L)).thenReturn(Optional.of(existente));

        servicio().eliminarEmpresa(4L);

        verify(empresaRepository).delete(existente);
    }

    @Test
    void eliminarEmpresa_inexistente_falla() {
        when(empresaRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio().eliminarEmpresa(9L)).isInstanceOf(RuntimeException.class);
        verify(empresaRepository, never()).delete(any());
    }
}
