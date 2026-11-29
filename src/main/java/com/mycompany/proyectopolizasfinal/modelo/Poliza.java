package com.mycompany.proyectopolizasfinal.modelo;

import java.time.LocalDate;
import java.util.List;

/**
 * Modelo de póliza de seguro.
 * <p>
 * {@code fechaInicio} y {@code coberturas} los llena el asistente de emisión y el repositorio
 * al leer de la base; el resto de las pantallas puede usar el constructor corto.
 */
public record Poliza(
        int id,
        String numero,
        String cliente,
        String vehiculo,
        String aseguradora,
        String tipo,
        String vigencia,
        String detalleVigencia,
        String prima,
        String estado,
        boolean esAuto,
        boolean esRenovacion,
        boolean esCancelacion,
        LocalDate fechaInicio,
        List<CoberturaContratada> coberturas) {

    public Poliza {
        coberturas = coberturas == null ? List.of() : List.copyOf(coberturas);
    }

    /** Constructor sin fecha de inicio ni coberturas (listados, pruebas y datos en memoria). */
    public Poliza(int id, String numero, String cliente, String vehiculo, String aseguradora, String tipo,
            String vigencia, String detalleVigencia, String prima, String estado,
            boolean esAuto, boolean esRenovacion, boolean esCancelacion) {
        this(id, numero, cliente, vehiculo, aseguradora, tipo, vigencia, detalleVigencia, prima, estado,
                esAuto, esRenovacion, esCancelacion, null, List.of());
    }

    public Poliza conId(int nuevoId) {
        return new Poliza(nuevoId, numero, cliente, vehiculo, aseguradora, tipo,
                vigencia, detalleVigencia, prima, estado, esAuto, esRenovacion, esCancelacion,
                fechaInicio, coberturas);
    }

    public Poliza conCoberturas(List<CoberturaContratada> lista) {
        return new Poliza(id, numero, cliente, vehiculo, aseguradora, tipo,
                vigencia, detalleVigencia, prima, estado, esAuto, esRenovacion, esCancelacion,
                fechaInicio, lista);
    }

    public Poliza conCancelacion(Cancelacion res) {
        return new Poliza(
                id, numero, cliente, vehiculo, aseguradora, tipo,
                "Devol. " + res.devolucionFormateada(),
                "Motivo: " + res.motivo(),
                prima,
                "Aprobada".equals(res.estadoSolicitud()) ? "Cancelada" : "Por Vencer",
                esAuto, esRenovacion, true,
                fechaInicio, coberturas);
    }
}
