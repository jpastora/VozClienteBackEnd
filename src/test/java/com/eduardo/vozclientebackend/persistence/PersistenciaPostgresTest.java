package com.eduardo.vozclientebackend.persistence;

import com.eduardo.vozclientebackend.enums.EstadoGrabacion;
import com.eduardo.vozclientebackend.models.Grabacion;
import com.eduardo.vozclientebackend.repository.GrabacionRepository;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Pruebas contra un PostgreSQL real (contenedor desechable de Testcontainers).
 * Aplican las migraciones de Flyway, validan el esquema contra las entidades y ejecutan
 * consultas y restricciones que con mocks no se pueden comprobar.
 * Si Docker no está disponible, las pruebas se omiten en vez de fallar.
 * Cada prueba corre en una transacción que se revierte al terminar.
 */
// RANDOM_PORT: WebSocketConfig necesita el contenedor de WebSockets de un servidor web real (con MOCK no existe)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.docker.compose.enabled=false",
        // application.yml exige GEMINI_API_KEY sin valor por defecto: aquí basta una clave de mentira, no se llama a Gemini
        "spring.ai.google.genai.api-key=clave-de-prueba",
        // Sin procesamiento automático al arrancar y sin escribir en ./uploads
        "analisis.auto=false",
        "transcripcion.auto=false",
        "app.storage.grabaciones.path=${java.io.tmpdir}/vozcliente-pruebas-grabaciones"
})
@Transactional
class PersistenciaPostgresTest {

    private static PostgreSQLContainer postgres;

    @BeforeAll
    static void iniciarPostgres() {
        assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker no está disponible: se omiten las pruebas contra PostgreSQL");
        postgres = new PostgreSQLContainer("postgres:15");
        postgres.start();
    }

    @DynamicPropertySource
    static void conexion(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> postgres.getJdbcUrl());
        registry.add("spring.datasource.username", () -> postgres.getUsername());
        registry.add("spring.datasource.password", () -> postgres.getPassword());
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GrabacionRepository grabaciones;

    // ---- datos de apoyo (las cuentas 1 a 4 y los productos 1 a 4 los crea la migración V2) ----

    private long nuevaEntrevista() {
        Long salaId = jdbc.queryForObject(
                "INSERT INTO salas (producto_id, creado_por_id, token, estado, vence_en) "
                        + "VALUES (1, 1, ?, 'PENDIENTE', now() + interval '7 days') RETURNING id",
                Long.class, UUID.randomUUID().toString());
        return jdbc.queryForObject(
                "INSERT INTO entrevistas (sala_id, representante_id, estado) "
                        + "VALUES (?, 2, 'EN_CURSO') RETURNING id",
                Long.class, salaId);
    }

    private long nuevaGrabacion(long entrevistaId, String estado, OffsetDateTime ultimoFragmento) {
        return jdbc.queryForObject(
                "INSERT INTO grabaciones (entrevista_id, ruta_canal_cliente, formato, tamano_bytes, "
                        + "duracion_segundos, hash_sha256, tiene_audio_cliente, es_parcial, estado, ultimo_fragmento_en) "
                        + "VALUES (?, 'cliente.webm', 'webm', 10, 1, 'huella', true, false, ?, ?) RETURNING id",
                Long.class, entrevistaId, estado, ultimoFragmento);
    }

    private void nuevaTranscripcion(long grabacionId) {
        jdbc.update("INSERT INTO transcripciones (grabacion_id, texto, estado, intentos) "
                + "VALUES (?, 'texto', 'COMPLETADA', 1)", grabacionId);
    }

    // ---- pruebas ----

    @Test
    void lasMigracionesDeFlywaySeAplicanSinErrores() {
        Integer fallidas = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success = false", Integer.class);
        Integer aplicadas = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success = true", Integer.class);

        assertThat(fallidas).isZero();
        assertThat(aplicadas).isGreaterThanOrEqualTo(12);
    }

    @Test
    void laMigracionDeDatosDePruebaCreaLasCuentasYProductosBase() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cuentas", Integer.class)).isGreaterThanOrEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM productos", Integer.class)).isGreaterThanOrEqualTo(4);
    }

    @Test
    void buscarIdsSinTranscripcion_devuelveSoloLasCompletadasQueNoTienenTranscripcion() {
        long sinTranscribir1 = nuevaGrabacion(nuevaEntrevista(), "COMPLETADA", null);
        long yaTranscrita = nuevaGrabacion(nuevaEntrevista(), "COMPLETADA", null);
        nuevaTranscripcion(yaTranscrita);
        long sinTranscribir2 = nuevaGrabacion(nuevaEntrevista(), "COMPLETADA", null);
        nuevaGrabacion(nuevaEntrevista(), "EN_PROCESO", null);

        List<Long> ids = grabaciones.buscarIdsSinTranscripcion(EstadoGrabacion.COMPLETADA);

        assertThat(ids).containsExactly(sinTranscribir1, sinTranscribir2);
    }

    @Test
    void findByEstadoAndUltimoFragmentoEnBefore_devuelveSoloLasAbandonadas() {
        OffsetDateTime ahora = OffsetDateTime.now();
        long abandonada = nuevaGrabacion(nuevaEntrevista(), "GRABANDO", ahora.minusHours(2));
        nuevaGrabacion(nuevaEntrevista(), "GRABANDO", ahora);
        nuevaGrabacion(nuevaEntrevista(), "COMPLETADA", ahora.minusHours(3));

        List<Grabacion> resultado = grabaciones
                .findByEstadoAndUltimoFragmentoEnBefore(EstadoGrabacion.GRABANDO, ahora.minusHours(1));

        assertThat(resultado).extracting(Grabacion::getId).containsExactly(abandonada);
    }

    @Test
    void unaGrabacionSeGuardaYSeLeeConLosValoresPorDefectoDeLasSecuencias() {
        long entrevistaId = nuevaEntrevista();
        Grabacion g = new Grabacion();
        g.setEntrevistaId(entrevistaId);
        g.setRutaCanalCliente("cliente.webm");
        g.setFormato("webm");
        g.setTamanoBytes(0L);
        g.setDuracionSegundos(0);
        g.setTieneAudioCliente(false);
        g.setEsParcial(false);
        g.setEstado(EstadoGrabacion.GRABANDO);
        g.setCreadoEn(OffsetDateTime.now());

        grabaciones.saveAndFlush(g);

        Grabacion leida = grabaciones.findByEntrevistaId(entrevistaId).orElseThrow();
        assertThat(leida.getId()).isNotNull();
        assertThat(leida.getEstado()).isEqualTo(EstadoGrabacion.GRABANDO);
        assertThat(leida.getUltimaSecuenciaCliente()).isEqualTo(-1);
        assertThat(leida.getUltimaSecuenciaRepresentante()).isEqualTo(-1);
        assertThat(leida.getBytesCanalRepresentante()).isZero();
        assertThat(grabaciones.existsByEntrevistaId(entrevistaId)).isTrue();
    }

    @Test
    void unaEntrevistaSoloAdmiteUnaGrabacion() {
        long entrevistaId = nuevaEntrevista();
        nuevaGrabacion(entrevistaId, "GRABANDO", null);

        assertThatThrownBy(() -> nuevaGrabacion(entrevistaId, "GRABANDO", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unaGrabacionNoPuedeApuntarAUnaEntrevistaQueNoExiste() {
        assertThatThrownBy(() -> nuevaGrabacion(999_999L, "GRABANDO", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void laBaseRechazaUnEstadoDeGrabacionInvalido() {
        long entrevistaId = nuevaEntrevista();

        assertThatThrownBy(() -> nuevaGrabacion(entrevistaId, "INEXISTENTE", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void laBaseRechazaUnTamanoDeGrabacionMayorAlLimite() {
        long entrevistaId = nuevaEntrevista();

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO grabaciones (entrevista_id, ruta_canal_cliente, formato, tamano_bytes, "
                        + "duracion_segundos, tiene_audio_cliente, es_parcial, estado) "
                        + "VALUES (?, 'c.webm', 'webm', 209715201, 1, true, false, 'GRABANDO')", entrevistaId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
