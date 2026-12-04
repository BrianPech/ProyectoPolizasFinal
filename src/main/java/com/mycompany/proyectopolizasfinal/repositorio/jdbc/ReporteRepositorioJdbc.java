package com.mycompany.proyectopolizasfinal.repositorio.jdbc;

import com.mycompany.proyectopolizasfinal.modelo.Reporte;
import com.mycompany.proyectopolizasfinal.repositorio.ContextoSesion;
import com.mycompany.proyectopolizasfinal.repositorio.PersistenciaException;
import com.mycompany.proyectopolizasfinal.repositorio.RepositorioCrud;
import com.mycompany.proyectopolizasfinal.util.Formatos;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Tablas {@code reporte} y {@code reporte_parametro}. Los datos del historial que no son
 * columnas de {@code reporte} (folio, categoría, rango, registros, estado y filtros) se guardan
 * como filas clave/valor en {@code reporte_parametro} (1FN: un valor por campo).
 */
public class ReporteRepositorioJdbc extends BaseRepositorioJdbc implements RepositorioCrud<Reporte> {

    /** Valores del ENUM reporte.tipo. */
    public static final List<String> TIPOS = List.of(
            "Pólizas Vigentes", "Vencimientos y Renovaciones", "Cobranza y Pagos", "Cancelaciones");

    private static final String SELECT_BASE = """
            SELECT r.id_reporte, r.tipo, r.fecha_generacion, u.nombre AS usuario_nombre, u.usuario AS username
            FROM reporte r
            JOIN usuario u ON u.id_usuario = r.id_usuario
            """;

    private static final String SELECT_PARAMETROS = "SELECT id_reporte, clave, valor FROM reporte_parametro";

    /** Columnas propias de reporte, antes de combinarlas con sus parámetros. */
    private record Fila(int id, String tipo, LocalDateTime fecha, String usuarioNombre, String username) {
    }

    private record Parametro(int idReporte, String clave, String valor) {
    }

    public ReporteRepositorioJdbc(ConexionBD conexionBD) {
        super(conexionBD);
    }

    @Override
    public List<Reporte> listar() {
        List<Fila> filas = consultarLista(SELECT_BASE + " ORDER BY r.fecha_generacion DESC, r.id_reporte DESC", this::mapearFila);
        Map<Integer, Map<String, String>> parametros = new HashMap<>();
        for (Parametro p : consultarLista(SELECT_PARAMETROS + " ORDER BY id_reporte, id_parametro", this::mapearParametro)) {
            parametros.computeIfAbsent(p.idReporte(), _ -> new LinkedHashMap<>()).put(p.clave(), p.valor());
        }
        List<Reporte> resultado = new ArrayList<>(filas.size());
        for (Fila f : filas) {
            resultado.add(construir(f, parametros.getOrDefault(f.id(), Map.of())));
        }
        return resultado;
    }

    @Override
    public Optional<Reporte> buscarPorId(int id) {
        return consultarUno(SELECT_BASE + " WHERE r.id_reporte = ?", this::mapearFila, id)
                .map(f -> {
                    Map<String, String> p = new LinkedHashMap<>();
                    for (Parametro par : consultarLista(SELECT_PARAMETROS + " WHERE id_reporte = ? ORDER BY id_parametro",
                            this::mapearParametro, id)) {
                        p.put(par.clave(), par.valor());
                    }
                    return construir(f, p);
                });
    }

    @Override
    public Reporte guardar(Reporte r) {
        int idUsuario = consultarEntero("SELECT id_usuario FROM usuario WHERE usuario = ?", r.username())
                .orElse(ContextoSesion.idUsuarioActual());
        if (idUsuario <= 0) {
            throw new PersistenciaException(
                    "Para generar reportes inicia sesión con un usuario registrado en la base de datos.");
        }
        String tipo = tipo(r);
        int id = enTransaccion(con -> {
            int idReporte = ejecutarInsertConIdTx(con,
                    "INSERT INTO reporte (id_usuario, tipo, fecha_generacion) VALUES (?, ?, NOW())", idUsuario, tipo);
            insertarParametros(con, idReporte, r);
            return idReporte;
        });
        return buscarPorId(id).orElse(r.conId(id));
    }

    @Override
    public Reporte actualizar(Reporte r) {
        String tipo = tipo(r);
        int filas = enTransaccion(con -> {
            int n = ejecutarUpdateTx(con, "UPDATE reporte SET tipo = ? WHERE id_reporte = ?", tipo, r.id());
            if (n > 0) {
                ejecutarUpdateTx(con, "DELETE FROM reporte_parametro WHERE id_reporte = ?", r.id());
                insertarParametros(con, r.id(), r);
            }
            return n;
        });
        if (filas == 0) {
            throw new PersistenciaException("No se encontró el reporte con id=" + r.id());
        }
        return buscarPorId(r.id()).orElse(r);
    }

    @Override
    public void eliminar(int id) {
        ejecutarUpdate("DELETE FROM reporte WHERE id_reporte = ?", id);   // sus parámetros se borran en cascada
    }

    private static String tipo(Reporte r) {
        if (r.tipo() == null || !TIPOS.contains(r.tipo())) {
            throw new PersistenciaException("Tipo de reporte no válido: '" + r.tipo() + "'. Tipos: " + String.join(", ", TIPOS) + ".");
        }
        return r.tipo();
    }

    /** Una fila por parámetro (clave, valor). */
    private static void insertarParametros(Connection con, int idReporte, Reporte r) throws SQLException {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("folio", r.folio());
        p.put("categoria", r.categoria());
        p.put("rango", r.rangoFechas());
        p.put("registros", String.valueOf(r.registros()));
        p.put("estado", r.estado());
        p.put("filtros", r.parametrosFiltros());
        for (Map.Entry<String, String> e : p.entrySet()) {
            ejecutarUpdateTx(con, "INSERT INTO reporte_parametro (id_reporte, clave, valor) VALUES (?, ?, ?)",
                    idReporte, e.getKey(), limpio(e.getValue()));
        }
    }

    private static String limpio(String s) {
        String t = s == null ? "" : s.replace('\n', ' ').replace('\r', ' ').trim();
        return t.length() > 255 ? t.substring(0, 255) : t;
    }

    private Fila mapearFila(ResultSet rs) throws SQLException {
        return new Fila(rs.getInt("id_reporte"), rs.getString("tipo"),
                rs.getObject("fecha_generacion", LocalDateTime.class),
                rs.getString("usuario_nombre"), rs.getString("username"));
    }

    private Parametro mapearParametro(ResultSet rs) throws SQLException {
        return new Parametro(rs.getInt("id_reporte"), rs.getString("clave"), rs.getString("valor"));
    }

    private static Reporte construir(Fila f, Map<String, String> p) {
        LocalDateTime fecha = f.fecha();
        String fechaTxt = fecha == null ? "-"
                : Formatos.formatearFechaCorta(fecha.toLocalDate())
                        + String.format(" · %02d:%02d", fecha.getHour(), fecha.getMinute());
        int registros;
        try {
            registros = Integer.parseInt(p.getOrDefault("registros", "0"));
        } catch (NumberFormatException ex) {
            registros = 0;
        }
        return new Reporte(
                f.id(),
                p.getOrDefault("folio", String.format("RPT-%04d", f.id())),
                f.tipo(),
                p.getOrDefault("categoria", "Operación"),
                fechaTxt,
                f.usuarioNombre(),
                f.username(),
                p.getOrDefault("rango", "-"),
                p.getOrDefault("filtros", ""),
                registros,
                p.getOrDefault("estado", "Generado"));
    }
}
