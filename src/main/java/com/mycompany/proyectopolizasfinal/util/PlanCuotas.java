package com.mycompany.proyectopolizasfinal.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Calcula las cuotas de una póliza según su vigencia y su periodicidad de pago.
 * <p>
 * La periodicidad indica cada cuántos meses se paga (Contado = un solo pago). El número de
 * cuotas es la vigencia dividida entre ese intervalo, redondeando hacia arriba: una póliza
 * anual Semestral tiene 2 cuotas, Trimestral 4 y Mensual 12. La prima se reparte en centavos;
 * si no es exacta, la primera cuota absorbe la diferencia para que la suma sea la prima total.
 */
public final class PlanCuotas {

    public record Cuota(int numero, BigDecimal monto, LocalDate fechaLimite) {
    }

    /** pago.numero_cuota es TINYINT UNSIGNED: admite hasta 255 cuotas por póliza. */
    public static final int MAX_CUOTAS = 255;

    private PlanCuotas() {
    }

    /** Meses entre una cuota y la siguiente; 0 para Contado (un solo pago). */
    public static int mesesEntreCuotas(String periodicidad) {
        if (periodicidad == null) {
            return 0;
        }
        return switch (periodicidad.trim()) {
            case "Semestral" -> 6;
            case "Trimestral" -> 3;
            case "Mensual" -> 1;
            default -> 0;
        };
    }

    public static List<Cuota> generar(LocalDate inicio, LocalDate fin, String periodicidad, BigDecimal primaTotal) {
        if (inicio == null || fin == null || !fin.isAfter(inicio)) {
            throw new IllegalArgumentException("La fecha de vencimiento debe ser posterior a la de inicio.");
        }
        if (primaTotal == null || primaTotal.signum() <= 0) {
            throw new IllegalArgumentException("La prima total debe ser mayor que cero.");
        }
        int intervalo = mesesEntreCuotas(periodicidad);
        int numCuotas = 1;
        if (intervalo > 0) {
            long meses = ChronoUnit.MONTHS.between(inicio, fin);
            if (inicio.plusMonths(meses).isBefore(fin)) {
                meses++;                                   // un mes incompleto cuenta como periodo
            }
            numCuotas = (int) Math.max(1, (meses + intervalo - 1) / intervalo);
        }

        if (numCuotas > MAX_CUOTAS) {
            throw new IllegalArgumentException("La vigencia genera " + numCuotas + " cuotas; el máximo es " + MAX_CUOTAS + ".");
        }
        long centavos = primaTotal.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
        long base = centavos / numCuotas;
        long resto = centavos % numCuotas;
        if (base == 0) {
            throw new IllegalArgumentException("La prima es demasiado baja para dividirse en " + numCuotas + " cuotas.");
        }

        List<Cuota> cuotas = new ArrayList<>(numCuotas);
        for (int i = 0; i < numCuotas; i++) {
            long monto = base + (i == 0 ? resto : 0);
            cuotas.add(new Cuota(i + 1, BigDecimal.valueOf(monto, 2), inicio.plusMonths((long) i * intervalo)));
        }
        return cuotas;
    }
}
