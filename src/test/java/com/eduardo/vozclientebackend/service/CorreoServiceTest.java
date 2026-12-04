package com.eduardo.vozclientebackend.service;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.OffsetDateTime;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pruebas del envío de contraseñas temporales y de recuperación por correo. */
class CorreoServiceTest {

    private static final OffsetDateTime VENCE = OffsetDateTime.parse("2026-12-10T18:00:00Z");

    private JavaMailSender mailSender;
    private CorreoService servicio;

    @BeforeEach
    void preparar() {
        mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
        servicio = new CorreoService(mailSender, "remitente@vozcliente.test", "http://app.test");
    }

    private MimeMessage enviado() {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        return captor.getValue();
    }

    @Test
    void laContrasenaTemporalSeEnviaConElAccesoYElVencimientoEnHoraDeCostaRica() throws Exception {
        boolean resultado = servicio.enviarContrasenaTemporal("ana@empresa.com", "Ana", "Temp1234", VENCE);

        assertThat(resultado).isTrue();
        MimeMessage mensaje = enviado();
        assertThat(mensaje.getSubject()).isEqualTo("Tu acceso a VozCliente");
        assertThat(mensaje.getFrom()[0].toString()).contains("remitente@vozcliente.test");
        assertThat(mensaje.getAllRecipients()[0].toString()).isEqualTo("ana@empresa.com");
        String texto = mensaje.getContent().toString();
        assertThat(texto).contains("Hola Ana").contains("Temp1234").contains("http://app.test").contains("12:00");
    }

    @Test
    void laRecuperacionTieneSuPropioAsuntoYTexto() throws Exception {
        boolean resultado = servicio.enviarRecuperacionContrasena("ana@empresa.com", "Ana", "Temp1234", VENCE);

        assertThat(resultado).isTrue();
        MimeMessage mensaje = enviado();
        assertThat(mensaje.getSubject()).isEqualTo("Recupera tu acceso a VozCliente");
        assertThat(mensaje.getContent().toString()).contains("recuperar el acceso").contains("Temp1234");
    }

    @Test
    void siElServidorDeCorreoFallaDevuelveFalsoSinPropagarElError() {
        doThrow(new MailSendException("sin conexión")).when(mailSender).send(any(MimeMessage.class));

        assertThat(servicio.enviarContrasenaTemporal("ana@empresa.com", "Ana", "Temp1234", VENCE)).isFalse();
        assertThat(servicio.enviarRecuperacionContrasena("ana@empresa.com", "Ana", "Temp1234", VENCE)).isFalse();
    }
}
