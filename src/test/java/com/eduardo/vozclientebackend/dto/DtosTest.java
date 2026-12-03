package com.eduardo.vozclientebackend.dto;

import com.eduardo.vozclientebackend.enums.EstadoAnalisis;
import com.eduardo.vozclientebackend.enums.IntencionAnalisis;
import com.eduardo.vozclientebackend.enums.RolCuenta;
import com.eduardo.vozclientebackend.enums.SentimientoAnalisis;
import com.eduardo.vozclientebackend.models.FragmentoTranscripcion;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** Pruebas de las reglas de validación de los DTO de entrada y del comportamiento básico de los de salida. */
class DtosTest {

    private static final Validator VALIDADOR = Validation.buildDefaultValidatorFactory().getValidator();

    private static <T> Set<String> mensajes(T dto) {
        return VALIDADOR.validate(dto).stream().map(ConstraintViolation::getMessage).collect(Collectors.toSet());
    }

    @Test
    void ingreso_exigeCorreoValidoYContrasena() {
        assertThat(mensajes(new IngresoDTO("ana@empresa.com", "Clave1234"))).isEmpty();
        assertThat(mensajes(new IngresoDTO("", ""))).contains("El correo es obligatorio", "La contraseña es obligatoria");
        assertThat(mensajes(new IngresoDTO("no-es-correo", "x"))).contains("El correo no es válido");
        assertThat(mensajes(new IngresoDTO("ana@empresa.com", "x".repeat(73))))
            .contains("La contraseña no puede superar 72 caracteres");
    }

    @Test
    void registro_validaNombreCorreoContrasenaYEmpresa() {
        assertThat(mensajes(new RegistroDTO("Ana Pérez", "ana@empresa.com", "Clave1234", "Mi Empresa"))).isEmpty();
        assertThat(mensajes(new RegistroDTO("", "", "", ""))).contains("El nombre es obligatorio",
            "El correo es obligatorio", "La contraseña es obligatoria", "El nombre de la empresa es obligatorio");
        assertThat(mensajes(new RegistroDTO("Ana Pérez", "ana@empresa.com", "corta", "Mi Empresa")))
            .contains("La contraseña debe tener entre 8 y 20 caracteres");
        assertThat(mensajes(new RegistroDTO("A", "ana@empresa.com", "Clave1234", "E")))
            .contains("El nombre debe tener entre 2 y 100 caracteres",
                "El nombre de la empresa debe tener entre 2 y 150 caracteres");
    }

    @Test
    void registro_sinEmpresaUsaElConstructorCorto() {
        RegistroDTO dto = new RegistroDTO("Ana Pérez", "ana@empresa.com", "Clave1234");

        assertThat(dto.nombreEmpresa()).isNull();
        assertThat(dto.correo()).isEqualTo("ana@empresa.com");
    }

    @Test
    void completarPerfil_exigeNombreYEmpresa() {
        assertThat(mensajes(new CompletarPerfilDTO("Ana Pérez", "Mi Empresa"))).isEmpty();
        assertThat(mensajes(new CompletarPerfilDTO(" ", " "))).contains("El nombre es obligatorio",
            "El nombre de la empresa es obligatorio");
    }

    @Test
    void editarCuenta_exigeNombreCorreoYVersion() {
        assertThat(mensajes(new EditarCuentaDTO("Ana Pérez", "ana@empresa.com", 2L, 1))).isEmpty();
        assertThat(mensajes(new EditarCuentaDTO("", "mal", null, null))).contains("El nombre es obligatorio",
            "El correo no es válido", "La versión de la cuenta es obligatoria");
    }

    @Test
    void cambiarContrasena_exigeAmbasContrasenas() {
        assertThat(mensajes(new CambiarContrasenaDTO("Vieja1234", "Nueva1234"))).isEmpty();
        assertThat(mensajes(new CambiarContrasenaDTO("", ""))).contains("La contraseña actual es obligatoria",
            "La contraseña nueva es obligatoria");
        assertThat(mensajes(new CambiarContrasenaDTO("x".repeat(73), "y".repeat(73))))
            .contains("La contraseña actual no es válida", "La contraseña nueva no es válida");
    }

    @Test
    void recuperarContrasena_exigeUnCorreoValido() {
        assertThat(mensajes(new RecuperarContrasenaDTO("ana@empresa.com"))).isEmpty();
        assertThat(mensajes(new RecuperarContrasenaDTO(""))).contains("El correo es obligatorio");
        assertThat(mensajes(new RecuperarContrasenaDTO("x"))).contains("El correo no es válido");
    }

    @Test
    void losDtoDeSalidaConservanSusValoresYSeComparanPorContenido() {
        SesionDTO sesion = new SesionDTO(1L, "Ana", "a@b.c", RolCuenta.REPRESENTANTE, 2L, false, true);
        assertThat(sesion).isEqualTo(new SesionDTO(1L, "Ana", "a@b.c", RolCuenta.REPRESENTANTE, 2L, false, true))
            .hasSameHashCodeAs(new SesionDTO(1L, "Ana", "a@b.c", RolCuenta.REPRESENTANTE, 2L, false, true));
        assertThat(sesion.toString()).contains("Ana");

        OffsetDateTime ahora = OffsetDateTime.now();
        CambioRolDTO cambio = new CambioRolDTO(1L, 2L, 3L, "REPRESENTANTE", "CLIENTE_ADMINISTRADOR", ahora);
        assertThat(cambio.cuentaId()).isEqualTo(2L);
        assertThat(cambio.autorId()).isEqualTo(3L);
        assertThat(cambio.rolAnterior()).isEqualTo("REPRESENTANTE");
        assertThat(cambio.rolNuevo()).isEqualTo("CLIENTE_ADMINISTRADOR");
        assertThat(cambio.creadoEn()).isEqualTo(ahora);
        assertThat(cambio.id()).isEqualTo(1L);
        assertThat(cambio).isEqualTo(new CambioRolDTO(1L, 2L, 3L, "REPRESENTANTE", "CLIENTE_ADMINISTRADOR", ahora));

        FragmentoTranscripcionDTO fragmento =
            new FragmentoTranscripcionDTO(1L, 2L, new BigDecimal("1.50"), new BigDecimal("3.00"), "hola");
        assertThat(fragmento.texto()).isEqualTo("hola");
        assertThat(fragmento.segundoInicio()).isEqualByComparingTo("1.5");
        assertThat(fragmento.segundoFin()).isEqualByComparingTo("3");
        assertThat(fragmento.id()).isEqualTo(1L);
        assertThat(fragmento.transcripcionId()).isEqualTo(2L);
        assertThat(fragmento.toString()).contains("hola");

        EntrevistaAnalisisDetalleDTO detalle = new EntrevistaAnalisisDetalleDTO(1L, EstadoAnalisis.COMPLETADA,
            IntencionAnalisis.RECHAZA, SentimientoAnalisis.NEGATIVO, "frase", true, null, List.of());
        assertThat(detalle.estado()).isEqualTo(EstadoAnalisis.COMPLETADA);
        assertThat(detalle.intencion()).isEqualTo(IntencionAnalisis.RECHAZA);
        assertThat(detalle.sentimiento()).isEqualTo(SentimientoAnalisis.NEGATIVO);
        assertThat(detalle.fragmentoApoyo()).isEqualTo("frase");
        assertThat(detalle.tieneMenciones()).isTrue();
        assertThat(detalle.mensajeError()).isNull();
        assertThat(detalle.competidores()).isEmpty();
        assertThat(detalle.id()).isEqualTo(1L);
    }

    @Test
    void laEntidadFragmentoGuardaSusDatos() {
        FragmentoTranscripcion f = new FragmentoTranscripcion();
        f.setId(1L);
        f.setTranscripcionId(2L);
        f.setSegundoInicio(BigDecimal.ONE);
        f.setSegundoFin(BigDecimal.TEN);
        f.setTexto("texto");

        assertThat(f.getId()).isEqualTo(1L);
        assertThat(f.getTranscripcionId()).isEqualTo(2L);
        assertThat(f.getSegundoInicio()).isEqualTo(BigDecimal.ONE);
        assertThat(f.getSegundoFin()).isEqualTo(BigDecimal.TEN);
        assertThat(f.getTexto()).isEqualTo("texto");
    }
}
