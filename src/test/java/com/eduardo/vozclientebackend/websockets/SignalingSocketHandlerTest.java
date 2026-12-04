package com.eduardo.vozclientebackend.websockets;

import com.eduardo.vozclientebackend.repository.SalaRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas de la señalización WebRTC: salas de máximo dos participantes. */
@ExtendWith(MockitoExtension.class)
class SignalingSocketHandlerTest {

    @Mock private SalaRepository salaRepository;

    private SignalingSocketHandler handler;

    @BeforeEach
    void preparar() {
        handler = new SignalingSocketHandler(salaRepository);
        lenient().when(salaRepository.existsByToken("abc")).thenReturn(true);
    }

    private static WebSocketSession sesion(String id, String uri) {
        WebSocketSession s = mock(WebSocketSession.class);
        Map<String, Object> atributos = new HashMap<>();
        lenient().when(s.getId()).thenReturn(id);
        lenient().when(s.getUri()).thenReturn(uri == null ? null : URI.create(uri));
        lenient().when(s.getAttributes()).thenReturn(atributos);
        lenient().when(s.isOpen()).thenReturn(true);
        return s;
    }

    private static WebSocketSession enSala(String id) {
        return sesion(id, "ws://localhost/signal?token=abc");
    }

    @Test
    void conexion_sinTokenOConTokenDesconocidoSeRechaza() throws Exception {
        WebSocketSession sinUri = sesion("1", null);
        WebSocketSession sinToken = sesion("2", "ws://localhost/signal");
        WebSocketSession enBlanco = sesion("3", "ws://localhost/signal?token=%20");
        WebSocketSession desconocido = sesion("4", "ws://localhost/signal?token=zzz");

        handler.afterConnectionEstablished(sinUri);
        handler.afterConnectionEstablished(sinToken);
        handler.afterConnectionEstablished(enBlanco);
        handler.afterConnectionEstablished(desconocido);

        for (WebSocketSession s : new WebSocketSession[]{sinUri, sinToken, enBlanco, desconocido}) {
            verify(s).close(CloseStatus.POLICY_VIOLATION.withReason("Sala no encontrada."));
        }
    }

    @Test
    void conexion_aceptaDosParticipantesYRechazaLaTercera() throws Exception {
        WebSocketSession a = enSala("a");
        WebSocketSession b = enSala("b");
        WebSocketSession c = enSala("c");

        handler.afterConnectionEstablished(a);
        handler.afterConnectionEstablished(b);
        handler.afterConnectionEstablished(c);

        verify(a, never()).close(any());
        verify(b, never()).close(any());
        verify(c).close(CloseStatus.POLICY_VIOLATION.withReason("La sala ya está llena."));
        assertThat(a.getAttributes()).containsEntry("token", "abc").containsKey("ultimaActividad");
    }

    @Test
    void mensaje_seReenviaSoloALaOtraPersonaDeLaSala() throws Exception {
        WebSocketSession a = enSala("a");
        WebSocketSession b = enSala("b");
        handler.afterConnectionEstablished(a);
        handler.afterConnectionEstablished(b);
        TextMessage oferta = new TextMessage("{\"offer\":1}");

        handler.handleTextMessage(a, oferta);

        verify(b).sendMessage(oferta);
        verify(a, never()).sendMessage(any());
    }

    @Test
    void mensaje_pingSoloRefrescaLaActividad() throws Exception {
        WebSocketSession a = enSala("a");
        WebSocketSession b = enSala("b");
        handler.afterConnectionEstablished(a);
        handler.afterConnectionEstablished(b);

        handler.handleTextMessage(a, new TextMessage("ping"));

        verify(b, never()).sendMessage(any());
    }

    @Test
    void mensaje_deUnaSesionSinSalaSeIgnora() throws Exception {
        WebSocketSession rechazada = sesion("x", "ws://localhost/signal?token=zzz");

        handler.handleTextMessage(rechazada, new TextMessage("hola"));

        verify(rechazada, never()).sendMessage(any());
    }

    @Test
    void mensaje_noSeEnviaAUnaSesionCerrada() throws Exception {
        WebSocketSession a = enSala("a");
        WebSocketSession b = enSala("b");
        handler.afterConnectionEstablished(a);
        handler.afterConnectionEstablished(b);
        when(b.isOpen()).thenReturn(false);

        handler.handleTextMessage(a, new TextMessage("hola"));

        verify(b, never()).sendMessage(any());
    }

    @Test
    void cierre_liberaElLugarEnLaSala() throws Exception {
        WebSocketSession a = enSala("a");
        WebSocketSession b = enSala("b");
        WebSocketSession c = enSala("c");
        handler.afterConnectionEstablished(a);
        handler.afterConnectionEstablished(b);

        handler.afterConnectionClosed(a, CloseStatus.NORMAL);
        handler.afterConnectionEstablished(c);

        verify(c, never()).close(any());
    }

    @Test
    void cierre_deUnaSesionRechazadaNoHaceNada() {
        handler.afterConnectionClosed(sesion("x", null), CloseStatus.NORMAL);
    }

    @Test
    void cierre_delUltimoParticipanteBorraLaSala() throws Exception {
        WebSocketSession a = enSala("a");
        handler.afterConnectionEstablished(a);

        handler.afterConnectionClosed(a, CloseStatus.NORMAL);
        handler.afterConnectionClosed(a, CloseStatus.NORMAL);
    }

    @Test
    void conexion_depuraLasSesionesMuertasParaDejarEntrarAUnaNueva() throws Exception {
        WebSocketSession a = enSala("a");
        WebSocketSession b = enSala("b");
        handler.afterConnectionEstablished(a);
        handler.afterConnectionEstablished(b);
        when(a.isOpen()).thenReturn(false);
        WebSocketSession c = enSala("c");

        handler.afterConnectionEstablished(c);

        verify(c, never()).close(any());
    }

    @Test
    void conexion_expulsaALaSesionInactivaYAdmiteALaNueva() throws Exception {
        WebSocketSession a = enSala("a");
        WebSocketSession b = enSala("b");
        handler.afterConnectionEstablished(a);
        handler.afterConnectionEstablished(b);
        a.getAttributes().put("ultimaActividad", System.currentTimeMillis() - 120_000L);
        WebSocketSession c = enSala("c");

        handler.afterConnectionEstablished(c);

        verify(a).close(CloseStatus.GOING_AWAY.withReason("Sesión inactiva."));
        verify(c, never()).close(any());
    }

    @Test
    void conexion_siNoSePuedeCerrarLaInactivaSigueAdelante() throws Exception {
        WebSocketSession a = enSala("a");
        handler.afterConnectionEstablished(a);
        a.getAttributes().put("ultimaActividad", System.currentTimeMillis() - 120_000L);
        org.mockito.Mockito.doThrow(new java.io.IOException("cerrado")).when(a).close(any());
        WebSocketSession c = enSala("c");

        handler.afterConnectionEstablished(c);

        verify(c, never()).close(any());
    }
}
