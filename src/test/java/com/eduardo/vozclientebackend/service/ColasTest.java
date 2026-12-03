package com.eduardo.vozclientebackend.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** Pruebas de las colas en memoria que atienden de a una transcripción o análisis. */
class ColasTest {

    // ---------- ColaTranscripcion ----------

    @Test
    void transcripcion_ejecutaElProcesadorConElId() throws Exception {
        ColaTranscripcion cola = new ColaTranscripcion();
        CountDownLatch listo = new CountDownLatch(1);
        AtomicInteger recibido = new AtomicInteger();

        boolean encolada = cola.encolar(5L, id -> {
            recibido.set(id.intValue());
            listo.countDown();
        });

        assertThat(encolada).isTrue();
        assertThat(listo.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(recibido.get()).isEqualTo(5);
        cola.cerrar();
    }

    @Test
    void transcripcion_noDuplicaLaQueYaEstaEsperandoYCuentaLaEspera() throws Exception {
        ColaTranscripcion cola = new ColaTranscripcion();
        CountDownLatch bloqueo = new CountDownLatch(1);
        CountDownLatch primeraEmpezo = new CountDownLatch(1);

        cola.encolar(1L, id -> {
            primeraEmpezo.countDown();
            try {
                bloqueo.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignorada) {
                Thread.currentThread().interrupt();
            }
        });
        assertThat(primeraEmpezo.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(cola.encolar(2L, id -> { })).isTrue();
        assertThat(cola.encolar(2L, id -> { })).isFalse();
        assertThat(cola.enEspera()).isEqualTo(1);

        bloqueo.countDown();
        cola.cerrar();
    }

    @Test
    void transcripcion_unFalloInesperadoNoDetieneLasSiguientes() throws Exception {
        ColaTranscripcion cola = new ColaTranscripcion();
        CountDownLatch listo = new CountDownLatch(1);

        cola.encolar(1L, id -> { throw new IllegalStateException("falla"); });
        cola.encolar(2L, id -> listo.countDown());

        assertThat(listo.await(5, TimeUnit.SECONDS)).isTrue();
        cola.cerrar();
    }

    @Test
    void transcripcion_encolarDespuesLaEjecutaTrasLaEspera() throws Exception {
        ColaTranscripcion cola = new ColaTranscripcion();
        CountDownLatch listo = new CountDownLatch(1);

        cola.encolarDespues(9L, Duration.ofMillis(50), id -> listo.countDown());

        assertThat(listo.await(5, TimeUnit.SECONDS)).isTrue();
        cola.cerrar();
    }

    @Test
    void transcripcion_cerradaRechazaYNoProgramaReintentos() {
        ColaTranscripcion cola = new ColaTranscripcion();
        cola.cerrar();

        assertThat(cola.encolar(1L, id -> { })).isFalse();
        cola.encolarDespues(1L, Duration.ofMillis(10), id -> { });
        assertThat(cola.enEspera()).isZero();
    }

    // ---------- ColaAnalisis ----------

    @Test
    void analisis_ejecutaElProcesadorConElId() throws Exception {
        ColaAnalisis cola = new ColaAnalisis();
        CountDownLatch listo = new CountDownLatch(1);

        assertThat(cola.encolar(3L, id -> listo.countDown())).isTrue();

        assertThat(listo.await(5, TimeUnit.SECONDS)).isTrue();
        cola.cerrar();
    }

    @Test
    void analisis_noDuplicaMientrasEstaRegistradaYSeLiberaAlTerminar() throws Exception {
        ColaAnalisis cola = new ColaAnalisis();
        CountDownLatch bloqueo = new CountDownLatch(1);
        CountDownLatch empezo = new CountDownLatch(1);

        cola.encolar(1L, id -> {
            empezo.countDown();
            try {
                bloqueo.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignorada) {
                Thread.currentThread().interrupt();
            }
        });
        assertThat(empezo.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(cola.encolar(1L, id -> { })).isFalse();
        assertThat(cola.encolar(2L, id -> { })).isTrue();
        assertThat(cola.enEspera()).isEqualTo(1);

        bloqueo.countDown();
        cola.cerrar();
    }

    @Test
    void analisis_unFalloNoDetieneLasSiguientesYLiberaElId() throws Exception {
        ColaAnalisis cola = new ColaAnalisis();
        CountDownLatch listo = new CountDownLatch(1);

        cola.encolar(1L, id -> { throw new IllegalStateException("falla"); });
        cola.encolar(2L, id -> listo.countDown());

        assertThat(listo.await(5, TimeUnit.SECONDS)).isTrue();
        cola.cerrar();
    }

    @Test
    void analisis_cerradaRechaza() {
        ColaAnalisis cola = new ColaAnalisis();
        cola.cerrar();

        assertThat(cola.encolar(1L, id -> { })).isFalse();
    }
}
