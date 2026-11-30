package com.mycompany.proyectopolizasfinal.modelo;

import java.util.ArrayList;
import java.util.List;

/**
 * Dirección del cliente en partes atómicas (1FN): cada dato es una columna de {@code cliente}.
 */
public record Direccion(String calle, String numero, String colonia, String codigoPostal,
        String ciudad, String estado) {

    /** Para datos que solo traen un texto libre (pruebas y datos en memoria). */
    public static Direccion soloTexto(String texto) {
        return new Direccion(texto == null ? "" : texto, "S/N", "", "", "", "");
    }

    /** Dirección en una sola línea para mostrarla en pantalla: "Av. Juárez 120, Col. Centro, C.P. 77710, ...". */
    public String texto() {
        List<String> partes = new ArrayList<>();
        String calleNum = (vacio(calle) ? "" : calle.trim())
                + (vacio(numero) || "S/N".equalsIgnoreCase(numero.trim()) ? "" : " " + numero.trim());
        if (!calleNum.isBlank()) partes.add(calleNum.trim());
        if (!vacio(colonia)) partes.add("Col. " + colonia.trim());
        if (!vacio(codigoPostal)) partes.add("C.P. " + codigoPostal.trim());
        if (!vacio(ciudad)) partes.add(ciudad.trim());
        if (!vacio(estado)) partes.add(estado.trim());
        return String.join(", ", partes);
    }

    private static boolean vacio(String s) {
        return s == null || s.isBlank();
    }
}
