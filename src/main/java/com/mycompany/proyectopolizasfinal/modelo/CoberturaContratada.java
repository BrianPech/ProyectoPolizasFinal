package com.mycompany.proyectopolizasfinal.modelo;

/**
 * Una cobertura contratada dentro de una póliza (fila de {@code poliza_cobertura}).
 * Los nombres coinciden con el catálogo {@code cobertura}.
 */
public record CoberturaContratada(String nombre, double sumaAsegurada, double deducible, double prima) {

    public static final String DANOS = "Daños Materiales";
    public static final String ROBO = "Robo Total";
    public static final String RC = "Responsabilidad Civil";
    public static final String GASTOS = "Gastos Médicos";

    /** Suma asegurada estándar de Responsabilidad Civil (límite por evento). */
    public static final double SUMA_RC = 3_000_000;
    /** Suma asegurada estándar de Gastos Médicos a ocupantes. */
    public static final double SUMA_GASTOS = 200_000;

    /**
     * Condiciones estándar de cada cobertura: Daños Materiales y Robo Total amparan el valor
     * del vehículo con deducible de 5 % y 10 %; RC y Gastos Médicos tienen suma fija y sin
     * deducible. La prima la captura el agente por cobertura; la prima total de la póliza es
     * la suma de estas primas (vista v_prima_poliza).
     */
    public static CoberturaContratada estandar(String nombre, double valorVehiculo, double prima) {
        return switch (nombre) {
            case DANOS -> new CoberturaContratada(DANOS, valorVehiculo, 5, prima);
            case ROBO -> new CoberturaContratada(ROBO, valorVehiculo, 10, prima);
            case RC -> new CoberturaContratada(RC, SUMA_RC, 0, prima);
            case GASTOS -> new CoberturaContratada(GASTOS, SUMA_GASTOS, 0, prima);
            default -> throw new IllegalArgumentException("Cobertura desconocida: " + nombre);
        };
    }
}
