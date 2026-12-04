package com.eduardo.vozclientebackend.service;

import com.eduardo.vozclientebackend.dto.PanelGlobalDTO;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Pruebas del armado del panel global a partir de los resultados de las consultas. */
@ExtendWith(MockitoExtension.class)
class PanelGlobalServiceTest {

    @Mock
    private EntityManager entityManager;

    private Query consultaConUnResultado(String sql, Object resultado) {
        Query q = mock(Query.class);
        when(entityManager.createNativeQuery(sql)).thenReturn(q);
        when(q.getSingleResult()).thenReturn(resultado);
        return q;
    }

    private void consultaConLista(String sql, List<Object[]> filas) {
        Query q = mock(Query.class);
        when(entityManager.createNativeQuery(sql)).thenReturn(q);
        when(q.getResultList()).thenReturn(filas);
    }

    @Test
    void obtener_armaTotalesConteosYClientesPrincipales() {
        consultaConUnResultado(PanelGlobalService.SQL_INGRESOS, new Object[] {new BigDecimal("150.50"), 3L});
        consultaConUnResultado(PanelGlobalService.SQL_EMPRESAS, 4L);
        consultaConLista(PanelGlobalService.SQL_ENTREVISTAS_POR_ESTADO,
            List.of(new Object[] {"FINALIZADA", 5L}, new Object[] {"FALLIDA", 2L}));
        consultaConLista(PanelGlobalService.SQL_INTENCION, List.<Object[]>of(new Object[] {"COMPRA", 4L}));
        consultaConLista(PanelGlobalService.SQL_CLIENTES_PRINCIPALES,
            List.<Object[]>of(new Object[] {1L, "Acme", new BigDecimal("100.00"), 6L}));

        PanelGlobalDTO panel = new PanelGlobalService(entityManager).obtener();

        assertThat(panel.ingresosTotales()).isEqualByComparingTo("150.50");
        assertThat(panel.comprasAprobadas()).isEqualTo(3);
        assertThat(panel.totalEmpresas()).isEqualTo(4);
        assertThat(panel.totalEntrevistas()).isEqualTo(7);
        assertThat(panel.entrevistasPorEstado()).extracting(PanelGlobalDTO.ConteoDTO::clave)
            .containsExactly("FINALIZADA", "FALLIDA");
        assertThat(panel.intencionGlobal()).hasSize(1);
        assertThat(panel.clientesPrincipales()).singleElement().satisfies(c -> {
            assertThat(c.empresaId()).isEqualTo(1L);
            assertThat(c.nombre()).isEqualTo("Acme");
            assertThat(c.ingresos()).isEqualByComparingTo("100.00");
            assertThat(c.entrevistas()).isEqualTo(6);
        });
    }

    @Test
    void obtener_sinDatos_devuelveCeros() {
        consultaConUnResultado(PanelGlobalService.SQL_INGRESOS, new Object[] {BigDecimal.ZERO, 0L});
        consultaConUnResultado(PanelGlobalService.SQL_EMPRESAS, 0L);
        consultaConLista(PanelGlobalService.SQL_ENTREVISTAS_POR_ESTADO, List.of());
        consultaConLista(PanelGlobalService.SQL_INTENCION, List.of());
        consultaConLista(PanelGlobalService.SQL_CLIENTES_PRINCIPALES, List.of());

        PanelGlobalDTO panel = new PanelGlobalService(entityManager).obtener();

        assertThat(panel.ingresosTotales()).isEqualByComparingTo("0");
        assertThat(panel.totalEntrevistas()).isZero();
        assertThat(panel.clientesPrincipales()).isEmpty();
    }
}
