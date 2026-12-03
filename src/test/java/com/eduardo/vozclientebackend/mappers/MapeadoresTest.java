package com.eduardo.vozclientebackend.mappers;

import com.eduardo.vozclientebackend.dto.EmpresaDTO;
import com.eduardo.vozclientebackend.dto.PaqueteDTO;
import com.eduardo.vozclientebackend.dto.ProductoDTO;
import com.eduardo.vozclientebackend.models.Empresa;
import com.eduardo.vozclientebackend.models.Paquete;
import com.eduardo.vozclientebackend.models.Producto;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pruebas de los mapeadores entre entidades y DTO: que ningún campo se pierda en el camino y que
 * el identificador nunca se tome de lo que envía el cliente.
 */
class MapeadoresTest {

    private static final OffsetDateTime AHORA = OffsetDateTime.parse("2026-12-01T10:00:00-06:00");

    private final EmpresaMapper empresaMapper = Mappers.getMapper(EmpresaMapper.class);
    private final PaqueteMapper paqueteMapper = Mappers.getMapper(PaqueteMapper.class);
    private final ProductoMapper productoMapper = Mappers.getMapper(ProductoMapper.class);

    @Test
    void empresaPasaASuDtoConTodosLosCampos() {
        Empresa empresa = new Empresa();
        empresa.setId(3L);
        empresa.setNombre("Acme");
        empresa.setCreadoEn(AHORA);
        empresa.setActualizadoEn(AHORA);

        EmpresaDTO dto = empresaMapper.toDto(empresa);

        assertThat(dto.id()).isEqualTo(3L);
        assertThat(dto.nombre()).isEqualTo("Acme");
        assertThat(dto.creadoEn()).isEqualTo(AHORA);
        assertThat(dto.actualizadoEn()).isEqualTo(AHORA);
    }

    @Test
    void alCrearUnaEmpresaDesdeElDtoSeIgnoraElIdentificadorDelCliente() {
        EmpresaDTO dto = new EmpresaDTO(99L, "Nueva", null, null);

        Empresa empresa = empresaMapper.toEntity(dto);

        assertThat(empresa.getId()).isNull();
        assertThat(empresa.getNombre()).isEqualTo("Nueva");
    }

    @Test
    void laListaDeEmpresasConservaElOrden() {
        Empresa a = new Empresa();
        a.setNombre("A");
        Empresa b = new Empresa();
        b.setNombre("B");

        List<EmpresaDTO> dtos = empresaMapper.toDtoList(List.of(a, b));

        assertThat(dtos).extracting(EmpresaDTO::nombre).containsExactly("A", "B");
    }

    @Test
    void paquetePasaYVuelveSinPerderCampos() {
        PaqueteDTO dto = new PaqueteDTO(1L, "Pro", 10, new BigDecimal("49.90"), true, false, AHORA, AHORA);

        Paquete entidad = paqueteMapper.toEntity(dto);
        PaqueteDTO devuelto = paqueteMapper.toDto(entidad);

        assertThat(devuelto).isEqualTo(dto);
    }

    @Test
    void laListaDeDtoDePaquetesSeConvierteElementoPorElemento() {
        PaqueteDTO a = new PaqueteDTO(1L, "Básico", 3, new BigDecimal("9.90"), true, false, AHORA, AHORA);
        PaqueteDTO b = new PaqueteDTO(2L, "Pro", 10, new BigDecimal("49.90"), true, true, AHORA, AHORA);

        List<Paquete> entidades = paqueteMapper.toEntityList(List.of(a, b));

        assertThat(entidades).extracting(Paquete::getNombre).containsExactly("Básico", "Pro");
        assertThat(entidades).extracting(Paquete::getCantidadSalas).containsExactly(3, 10);
    }

    @Test
    void productoPasaASuDtoConEmpresaYRepresentante() {
        Producto producto = new Producto();
        producto.setId(7L);
        producto.setEmpresaId(3L);
        producto.setRepresentanteId(11L);
        producto.setNombre("Bot de soporte");
        producto.setDescripcion("Atiende reclamos");
        producto.setCategoria("Servicios");
        producto.setEsActivo(true);
        producto.setVersion(2);
        producto.setCreadoEn(AHORA);
        producto.setActualizadoEn(AHORA);

        ProductoDTO dto = productoMapper.toDto(producto);

        assertThat(dto.id()).isEqualTo(7L);
        assertThat(dto.empresaId()).isEqualTo(3L);
        assertThat(dto.representanteId()).isEqualTo(11L);
        assertThat(dto.nombre()).isEqualTo("Bot de soporte");
        assertThat(dto.categoria()).isEqualTo("Servicios");
        assertThat(dto.esActivo()).isTrue();
        assertThat(dto.version()).isEqualTo(2);
    }
}
