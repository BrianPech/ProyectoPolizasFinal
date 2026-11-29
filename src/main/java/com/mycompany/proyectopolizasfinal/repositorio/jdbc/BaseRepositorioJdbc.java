package com.mycompany.proyectopolizasfinal.repositorio.jdbc;

import com.mycompany.proyectopolizasfinal.repositorio.PersistenciaException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Base utilitaria para implementar repositorios JDBC concretos (SELECT/INSERT/UPDATE/DELETE)
 * sin repetir manejo de conexiones, PreparedStatement ni ResultSet.
 */
public abstract class BaseRepositorioJdbc {

    @FunctionalInterface
    public interface MapeadorFila<T> {
        T mapear(ResultSet rs) throws SQLException;
    }

    protected final ConexionBD conexionBD;

    protected BaseRepositorioJdbc(ConexionBD conexionBD) {
        this.conexionBD = conexionBD;
    }

    protected final <T> List<T> consultarLista(String sql, MapeadorFila<T> mapper, Object... params) {
        try (Connection con = conexionBD.abrirConexion();
             PreparedStatement ps = preparar(con, sql, false, params);
             ResultSet rs = ps.executeQuery()) {
            List<T> resultado = new ArrayList<>();
            while (rs.next()) {
                resultado.add(mapper.mapear(rs));
            }
            return resultado;
        } catch (SQLException ex) {
            throw new PersistenciaException("Error en consulta SQL: " + ex.getMessage(), ex);
        }
    }

    protected final <T> Optional<T> consultarUno(String sql, MapeadorFila<T> mapper, Object... params) {
        List<T> lista = consultarLista(sql, mapper, params);
        return lista.isEmpty() ? Optional.empty() : Optional.of(lista.get(0));
    }

    /** Ejecuta un SELECT que devuelve un solo entero (ej. un id); vacío si no hay filas o es NULL. */
    protected final Optional<Integer> consultarEntero(String sql, Object... params) {
        return consultarUno(sql, rs -> {
            int v = rs.getInt(1);
            return rs.wasNull() ? null : v;
        }, params).filter(v -> v != null);
    }

    /** Igual que {@link #consultarEntero} pero lanza un error legible si no encuentra el registro. */
    protected final int requerirId(String mensajeSiNoExiste, String sql, Object... params) {
        return consultarEntero(sql, params)
                .orElseThrow(() -> new PersistenciaException(mensajeSiNoExiste));
    }

    protected static String vacioANull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    protected final int ejecutarInsertConId(String sql, Object... params) {
        try (Connection con = conexionBD.abrirConexion();
             PreparedStatement ps = preparar(con, sql, true, params)) {
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
            throw new PersistenciaException("El INSERT no devolvió llave generada.");
        } catch (SQLException ex) {
            throw new PersistenciaException("Error al insertar en BD: " + ex.getMessage(), ex);
        }
    }

    protected final int ejecutarUpdate(String sql, Object... params) {
        try (Connection con = conexionBD.abrirConexion();
             PreparedStatement ps = preparar(con, sql, false, params)) {
            return ps.executeUpdate();
        } catch (SQLException ex) {
            throw new PersistenciaException("Error al actualizar en BD: " + ex.getMessage(), ex);
        }
    }

    // ------------------------------------------------------------------ transacciones

    /** Operación que usa una sola conexión dentro de una transacción. */
    @FunctionalInterface
    protected interface OperacionTx<T> {
        T ejecutar(Connection con) throws SQLException;
    }

    /**
     * Ejecuta varias sentencias como una unidad: si alguna falla se hace ROLLBACK y no queda
     * nada a medias (por ejemplo, una póliza sin coberturas ni cuotas).
     */
    protected final <T> T enTransaccion(OperacionTx<T> operacion) {
        try (Connection con = conexionBD.abrirConexion()) {
            boolean autoCommit = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                T resultado = operacion.ejecutar(con);
                con.commit();
                return resultado;
            } catch (SQLException | RuntimeException ex) {
                con.rollback();
                throw ex;
            } finally {
                con.setAutoCommit(autoCommit);
            }
        } catch (SQLException ex) {
            throw new PersistenciaException("Error al guardar en BD (no se guardó ningún cambio): " + ex.getMessage(), ex);
        }
    }

    /** INSERT dentro de una transacción; devuelve la llave generada. */
    protected static int ejecutarInsertConIdTx(Connection con, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = preparar(con, sql, true, params)) {
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
            throw new SQLException("El INSERT no devolvió llave generada.");
        }
    }

    /** INSERT/UPDATE/DELETE dentro de una transacción; devuelve las filas afectadas. */
    protected static int ejecutarUpdateTx(Connection con, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = preparar(con, sql, false, params)) {
            return ps.executeUpdate();
        }
    }

    private static PreparedStatement preparar(Connection con, String sql, boolean generatedKeys, Object... params)
            throws SQLException {
        PreparedStatement ps = generatedKeys
                ? con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)
                : con.prepareStatement(sql);
        for (int i = 0; i < params.length; i++) {
            ps.setObject(i + 1, params[i]);
        }
        return ps;
    }
}
