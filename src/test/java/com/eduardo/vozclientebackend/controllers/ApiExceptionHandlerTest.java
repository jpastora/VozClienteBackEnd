package com.eduardo.vozclientebackend.controllers;

import com.eduardo.vozclientebackend.exceptions.FragmentoFueraDeOrdenException;
import com.eduardo.vozclientebackend.exceptions.GrabacionEstadoInvalidoException;
import com.eduardo.vozclientebackend.exceptions.ProductoDuplicadoException;
import com.eduardo.vozclientebackend.exceptions.SalaNoEliminableException;

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Pruebas de la traducción de excepciones a respuestas HTTP. */
class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @SuppressWarnings("unused")
    private void metodoDeEjemplo(String parametro) { }

    @Test
    void validacion_devuelve400ConLosErroresPorCampo() throws Exception {
        BeanPropertyBindingResult resultado = new BeanPropertyBindingResult(new Object(), "dto");
        resultado.addError(new FieldError("dto", "nombre", "El nombre es obligatorio"));
        MethodParameter parametro = new MethodParameter(
            ApiExceptionHandlerTest.class.getDeclaredMethod("metodoDeEjemplo", String.class), 0);

        ResponseEntity<Map<String, Object>> respuesta =
            handler.manejarValidacion(new MethodArgumentNotValidException(parametro, resultado));

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(respuesta.getBody()).containsEntry("mensaje", "Error de validación");
        @SuppressWarnings("unchecked")
        Map<String, Object> errores = (Map<String, Object>) respuesta.getBody().get("errores");
        assertThat(errores).containsEntry("nombre", "El nombre es obligatorio");
    }

    @Test
    void concurrencia_devuelve409() {
        ResponseEntity<Map<String, Object>> respuesta = handler.manejarConcurrencia(
            new ObjectOptimisticLockingFailureException(Object.class, 1L));

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(respuesta.getBody()).containsKeys("mensaje", "detalle");
    }

    @Test
    void integridad_devuelve409() {
        ResponseEntity<Map<String, Object>> respuesta =
            handler.manejarIntegridad(new DataIntegrityViolationException("fk"));

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(respuesta.getBody()).containsKey("mensaje");
    }

    @Test
    void duplicado_salaNoEliminableYGrabacionInvalida_devuelven409ConElMensaje() {
        assertThat(handler.manejarDuplicado(new ProductoDuplicadoException("Taladro")).getStatusCode())
            .isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<Map<String, Object>> sala =
            handler.manejarSalaNoEliminable(new SalaNoEliminableException("ya usada"));
        assertThat(sala.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(sala.getBody()).containsEntry("mensaje", "ya usada");

        ResponseEntity<Map<String, Object>> grabacion =
            handler.manejarGrabacionEstadoInvalido(new GrabacionEstadoInvalidoException("cerrada"));
        assertThat(grabacion.getBody()).containsEntry("mensaje", "cerrada");
    }

    @Test
    void fragmentoFueraDeOrden_incluyeLaSecuenciaEsperada() {
        ResponseEntity<Map<String, Object>> respuesta =
            handler.manejarFragmentoFueraDeOrden(new FragmentoFueraDeOrdenException(4));

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(respuesta.getBody()).containsEntry("secuenciaEsperada", 4);
    }

    @Test
    void argumentoIlegal_devuelve400() {
        ResponseEntity<Map<String, Object>> respuesta = handler.manejarArgumento(new IllegalArgumentException("mal"));

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(respuesta.getBody()).containsEntry("mensaje", "mal");
    }

    @Test
    void estado_conservaElCodigoYElMotivo() {
        ResponseEntity<Map<String, Object>> conMotivo =
            handler.manejarEstado(new ResponseStatusException(HttpStatus.NOT_FOUND, "no está"));
        ResponseEntity<Map<String, Object>> sinMotivo =
            handler.manejarEstado(new ResponseStatusException(HttpStatus.FORBIDDEN));

        assertThat(conMotivo.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(conMotivo.getBody()).containsEntry("mensaje", "no está");
        assertThat(sinMotivo.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(sinMotivo.getBody()).containsEntry("mensaje", "");
    }
}
