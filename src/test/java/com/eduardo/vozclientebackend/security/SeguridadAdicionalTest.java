package com.eduardo.vozclientebackend.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Completa las pruebas de límite de intentos, JWT y configuración de seguridad que no necesitan Spring. */
class SeguridadAdicionalTest {

    private static final Instant INICIO = Instant.parse("2026-12-01T15:00:00Z");

    // ---- LimiteIntentosIngreso ----

    @Test
    void limite_conMuchosCorreosFallidosLimpiaLosRegistrosVencidos() {
        Clock[] reloj = {Clock.fixed(INICIO, ZoneOffset.UTC)};
        Clock cambiante = new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return reloj[0].instant();
            }
        };
        LimiteIntentosIngreso limite = new LimiteIntentosIngreso(cambiante);

        for (int i = 0; i < 10_001; i++) {
            limite.registrarFallo("persona" + i + "@x.com");
        }
        reloj[0] = Clock.fixed(INICIO.plus(Duration.ofHours(1)), ZoneOffset.UTC);
        limite.registrarFallo("nuevo@x.com");

        limite.verificar("persona0@x.com");
    }

    @Test
    void limite_alLlegarAlMaximoBloquea_yUnExitoDesbloquea() {
        LimiteIntentosIngreso limite = new LimiteIntentosIngreso(Clock.fixed(INICIO, ZoneOffset.UTC));
        for (int i = 0; i < LimiteIntentosIngreso.MAXIMO_FALLOS; i++) {
            limite.registrarFallo("a@x.com");
        }
        assertThatThrownBy(() -> limite.verificar("a@x.com")).hasMessageContaining("Demasiados intentos");

        limite.registrarExito("a@x.com");
        limite.verificar("a@x.com");
    }

    // ---- JwtService ----

    private static final String SECRETO = "secreto-de-pruebas-con-mas-de-32-caracteres";

    @Test
    void jwt_elConstructorPublicoEmiteYValidaConLaDuracionIndicada() {
        JwtService jwt = new JwtService(SECRETO, 45);

        assertThat(jwt.getDuracionInactividad()).isEqualTo(Duration.ofMinutes(45));
        assertThat(jwt.validar(jwt.emitir(12L))).isPresent();
        assertThat(jwt.validar(jwt.emitir(12L)).get().cuentaId()).contains(12L);
    }

    @Test
    void jwt_unTokenNuloOEnBlancoNoEsValido() {
        JwtService jwt = new JwtService(SECRETO, 30);

        assertThat(jwt.validar(null)).isEmpty();
        assertThat(jwt.validar("   ")).isEmpty();
    }

    @Test
    void jwt_unSubQueNoEsNumeroNoDaIdDeCuenta() {
        JwtService jwt = new JwtService(SECRETO, 30);

        assertThat(jwt.validar(jwt.emitir("sub-de-google")).get().cuentaId()).isEmpty();
    }

    // ---- SecurityConfig ----

    @Test
    void configuracion_elCodificadorDeContrasenasEsBcrypt() {
        PasswordEncoder encoder = new SecurityConfig().passwordEncoder();

        String hash = encoder.encode("Clave2026");

        assertThat(hash).startsWith("$2");
        assertThat(encoder.matches("Clave2026", hash)).isTrue();
        assertThat(encoder.matches("otra", hash)).isFalse();
        assertThat(SecurityConfig.RUTA_SALIR).isEqualTo("/api/auth/salir");
    }
}
