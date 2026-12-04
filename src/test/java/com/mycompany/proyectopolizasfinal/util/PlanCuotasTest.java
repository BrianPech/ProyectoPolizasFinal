package com.mycompany.proyectopolizasfinal.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlanCuotasTest {

    private static final LocalDate INICIO = LocalDate.of(2026, 1, 15);
    private static final LocalDate FIN_ANUAL = LocalDate.of(2027, 1, 15);

    private static BigDecimal suma(List<PlanCuotas.Cuota> cuotas) {
        return cuotas.stream().map(PlanCuotas.Cuota::monto).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void anualSemestralGeneraDosCuotasIguales() {
        List<PlanCuotas.Cuota> c = PlanCuotas.generar(INICIO, FIN_ANUAL, "Semestral", new BigDecimal("12000"));
        assertEquals(2, c.size());
        assertEquals(new BigDecimal("6000.00"), c.get(0).monto());
        assertEquals(new BigDecimal("6000.00"), c.get(1).monto());
        assertEquals(INICIO, c.get(0).fechaLimite());
        assertEquals(LocalDate.of(2026, 7, 15), c.get(1).fechaLimite());
    }

    @Test
    void contadoEsUnSoloPago() {
        List<PlanCuotas.Cuota> c = PlanCuotas.generar(INICIO, FIN_ANUAL, "Contado", new BigDecimal("18500"));
        assertEquals(1, c.size());
        assertEquals(new BigDecimal("18500.00"), c.get(0).monto());
    }

    @Test
    void trimestralYMensualSumanLaPrimaExacta() {
        assertEquals(4, PlanCuotas.generar(INICIO, FIN_ANUAL, "Trimestral", new BigDecimal("10000")).size());
        List<PlanCuotas.Cuota> mensual = PlanCuotas.generar(INICIO, FIN_ANUAL, "Mensual", new BigDecimal("1000"));
        assertEquals(12, mensual.size());
        assertEquals(new BigDecimal("1000.00"), suma(mensual));
        assertEquals(new BigDecimal("83.37"), mensual.get(0).monto());   // absorbe los centavos sobrantes
        assertEquals(new BigDecimal("83.33"), mensual.get(11).monto());
    }

    @Test
    void vigenciaDeSeisMesesSemestralEsUnaCuota() {
        assertEquals(1, PlanCuotas.generar(INICIO, LocalDate.of(2026, 7, 15), "Semestral", new BigDecimal("6000")).size());
    }

    @Test
    void rechazaVigenciaOPrimaInvalidas() {
        assertThrows(IllegalArgumentException.class,
                () -> PlanCuotas.generar(FIN_ANUAL, INICIO, "Contado", new BigDecimal("100")));
        assertThrows(IllegalArgumentException.class,
                () -> PlanCuotas.generar(INICIO, FIN_ANUAL, "Mensual", BigDecimal.ZERO));
    }
}
