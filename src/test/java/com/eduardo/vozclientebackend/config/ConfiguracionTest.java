package com.eduardo.vozclientebackend.config;

import com.eduardo.vozclientebackend.websockets.SignalingSocketHandler;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistration;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas de la configuración de reloj y de WebSocket. */
class ConfiguracionTest {

    @Test
    void elRelojEsElDelSistema() {
        Clock reloj = new RelojConfig().reloj();

        assertThat(reloj).isNotNull();
        assertThat(reloj.getZone()).isEqualTo(Clock.systemDefaultZone().getZone());
    }

    @Test
    void registraElManejadorDeSenalizacionEnSignaling() {
        SignalingSocketHandler manejador = mock(SignalingSocketHandler.class);
        WebSocketHandlerRegistry registro = mock(WebSocketHandlerRegistry.class);
        WebSocketHandlerRegistration registracion = mock(WebSocketHandlerRegistration.class);
        when(registro.addHandler(manejador, "/signaling")).thenReturn(registracion);

        new WebSocketConfig(manejador).registerWebSocketHandlers(registro);

        verify(registro).addHandler(manejador, "/signaling");
        verify(registracion).setAllowedOrigins("*");
    }

    @Test
    void elContenedorAdmiteMensajesDe64Kb() {
        ServletServerContainerFactoryBean contenedor =
            new WebSocketConfig(mock(SignalingSocketHandler.class)).createWebSocketContainer();

        assertThat(ReflectionTestUtils.getField(contenedor, "maxTextMessageBufferSize")).isEqualTo(64 * 1024);
    }
}
