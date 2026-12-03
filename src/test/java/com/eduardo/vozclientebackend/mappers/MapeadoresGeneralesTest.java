package com.eduardo.vozclientebackend.mappers;

import com.eduardo.vozclientebackend.dto.AnalisisDTO;
import com.eduardo.vozclientebackend.dto.CompraDTO;
import com.eduardo.vozclientebackend.dto.CuentaDTO;
import com.eduardo.vozclientebackend.dto.EntrevistaDTO;
import com.eduardo.vozclientebackend.dto.GrabacionDTO;
import com.eduardo.vozclientebackend.dto.GuiaDTO;
import com.eduardo.vozclientebackend.dto.MencionCompetenciaDTO;
import com.eduardo.vozclientebackend.dto.SalaDTO;
import com.eduardo.vozclientebackend.dto.TranscripcionDTO;
import com.eduardo.vozclientebackend.models.Analisis;
import com.eduardo.vozclientebackend.models.Compra;
import com.eduardo.vozclientebackend.models.Cuenta;
import com.eduardo.vozclientebackend.models.Entrevista;
import com.eduardo.vozclientebackend.models.Grabacion;
import com.eduardo.vozclientebackend.models.Guia;
import com.eduardo.vozclientebackend.models.MencionCompetencia;
import com.eduardo.vozclientebackend.models.Sala;
import com.eduardo.vozclientebackend.models.Transcripcion;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pruebas de los mapeadores entre entidades y DTO. Cada caso llena una entidad con valores de
 * ejemplo, la convierte a DTO y comprueba campo por campo que nada se pierda; después hace el camino
 * inverso. También comprueba que un nulo siga siendo nulo y que las listas conserven su tamaño.
 */
class MapeadoresGeneralesTest {

    private static final OffsetDateTime AHORA = OffsetDateTime.parse("2026-12-01T10:00:00-06:00");
    private static final UUID CLAVE = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

    // ---------------------------------------------------------------- helpers

    private static Object valorDe(Field campo) throws Exception {
        Class<?> tipo = campo.getType();
        if (tipo == Long.class || tipo == long.class) return 7L;
        if (tipo == Integer.class || tipo == int.class) return 3;
        if (tipo == Short.class || tipo == short.class) return (short) 2;
        if (tipo == Boolean.class || tipo == boolean.class) return Boolean.TRUE;
        if (tipo == String.class) return "valor-" + campo.getName();
        if (tipo == BigDecimal.class) return new BigDecimal("1.50");
        if (tipo == OffsetDateTime.class) return AHORA;
        if (tipo == UUID.class) return CLAVE;
        if (tipo.isEnum()) return tipo.getEnumConstants()[0];
        if (List.class.isAssignableFrom(tipo)) {
            if (campo.getGenericType() instanceof ParameterizedType tipoGenerico
                && tipoGenerico.getActualTypeArguments()[0] == String.class) {
                return new ArrayList<>(List.of("primera", "segunda"));
            }
            return null; // listas de entidades: se dejan con su valor por defecto
        }
        if (tipo.getPackageName().endsWith(".models")) {
            Object relacionada = tipo.getDeclaredConstructor().newInstance();
            Field id = buscar(tipo, "id");
            if (id != null) {
                id.setAccessible(true);
                id.set(relacionada, 5L);
            }
            return relacionada;
        }
        return null;
    }

    private static Object poblar(Class<?> tipo) throws Exception {
        Object objeto = tipo.getDeclaredConstructor().newInstance();
        for (Field campo : tipo.getDeclaredFields()) {
            if (Modifier.isStatic(campo.getModifiers())) {
                continue;
            }
            Object valor = valorDe(campo);
            if (valor != null) {
                campo.setAccessible(true);
                campo.set(objeto, valor);
            }
        }
        return objeto;
    }

    private static Field buscar(Class<?> tipo, String nombre) {
        try {
            return tipo.getDeclaredField(nombre);
        } catch (NoSuchFieldException e) {
            return null;
        }
    }

    private static Object leer(Field campo, Object objeto) throws Exception {
        campo.setAccessible(true);
        return campo.get(objeto);
    }

    /** Compara cada componente del DTO con el campo de la entidad que se llama igual (o con su id). */
    private static void comparar(Object dto, Object entidad, String... ignorados) throws Exception {
        List<String> omitir = List.of(ignorados);
        int comparados = 0;
        for (RecordComponent componente : dto.getClass().getRecordComponents()) {
            String nombre = componente.getName();
            if (omitir.contains(nombre)) {
                continue;
            }
            Object delDto = componente.getAccessor().invoke(dto);
            Field campo = buscar(entidad.getClass(), nombre);
            Object esperado;
            if (campo != null) {
                esperado = leer(campo, entidad);
                if (esperado instanceof List<?> lista && delDto instanceof List<?> listaDto) {
                    assertThat(listaDto).as(nombre).hasSameSizeAs(lista);
                    comparados++;
                    continue;
                }
            } else if (nombre.endsWith("Id")) {
                Field relacion = buscar(entidad.getClass(), nombre.substring(0, nombre.length() - 2));
                if (relacion == null) {
                    continue;
                }
                Object relacionada = leer(relacion, entidad);
                esperado = relacionada == null ? null : leer(buscar(relacionada.getClass(), "id"), relacionada);
            } else {
                continue;
            }
            assertThat(delDto).as(nombre).isEqualTo(esperado);
            comparados++;
        }
        assertThat(comparados).as("campos comparados").isGreaterThanOrEqualTo(3);
    }

    private static void verificar(Class<?> mapperTipo, Class<?> entidadTipo, Class<?> dtoTipo,
                                  String aDto, String aEntidad, String aLista) throws Exception {
        Object mapper = Mappers.getMapper(mapperTipo);
        // Los mapeadores que usan a otro (p. ej. análisis → menciones) lo reciben por inyección de
        // Spring; aquí se les entrega a mano.
        for (Field campo : mapper.getClass().getDeclaredFields()) {
            if (campo.getType().isInterface() && campo.getType().getSimpleName().endsWith("Mapper")) {
                campo.setAccessible(true);
                campo.set(mapper, Mappers.getMapper(campo.getType()));
            }
        }
        Method haciaDto = mapperTipo.getMethod(aDto, entidadTipo);
        Method haciaEntidad = mapperTipo.getMethod(aEntidad, dtoTipo);

        Object entidad = poblar(entidadTipo);
        Object dto = haciaDto.invoke(mapper, entidad);
        assertThat(dto).isInstanceOf(dtoTipo);
        comparar(dto, entidad);

        Object vuelta = haciaEntidad.invoke(mapper, dto);
        assertThat(vuelta).isInstanceOf(entidadTipo);
        comparar(dto, vuelta, "id");

        assertThat(haciaDto.invoke(mapper, (Object) null)).isNull();
        assertThat(haciaEntidad.invoke(mapper, (Object) null)).isNull();

        if (aLista != null) {
            Method lista = mapperTipo.getMethod(aLista, List.class);
            assertThat((List<?>) lista.invoke(mapper, List.of(entidad, entidad))).hasSize(2);
            assertThat((List<?>) lista.invoke(mapper, (Object) null)).isNull();
        }
    }

    // ------------------------------------------------------------------ casos

    @Test
    void cuenta() throws Exception {
        verificar(CuentaMapper.class, Cuenta.class, CuentaDTO.class, "toDto", "toEntity", "toDtoList");
    }

    @Test
    void compra() throws Exception {
        verificar(CompraMapper.class, Compra.class, CompraDTO.class, "toDto", "toEntity", "toDtoList");
    }

    @Test
    void entrevista() throws Exception {
        verificar(EntrevistaMapper.class, Entrevista.class, EntrevistaDTO.class, "toDto", "toEntity", "toDtoList");
    }

    @Test
    void sala() throws Exception {
        verificar(SalaMapper.class, Sala.class, SalaDTO.class, "toDto", "toEntity", "toDtoList");
    }

    @Test
    void grabacion() throws Exception {
        verificar(GrabacionMapper.class, Grabacion.class, GrabacionDTO.class, "toDto", "toEntity", null);
    }

    @Test
    void transcripcion() throws Exception {
        verificar(TranscripcionMapper.class, Transcripcion.class, TranscripcionDTO.class, "toDto", "toEntity", null);
    }

    @Test
    void mencionDeCompetencia() throws Exception {
        verificar(MencionCompetenciaMapper.class, MencionCompetencia.class, MencionCompetenciaDTO.class,
            "toDto", "toEntity", "toDtoList");
    }

    @Test
    void analisis() throws Exception {
        verificar(AnalisisMapper.class, Analisis.class, AnalisisDTO.class, "toDto", "toEntity", "toDtoList");
    }

    @Test
    void guia() throws Exception {
        verificar(GuiaMapper.class, Guia.class, GuiaDTO.class, "toDTO", "toEntity", "toDTOs");
    }
}
