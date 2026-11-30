package com.mycompany.proyectopolizasfinal.repositorio.jdbc;

import com.mycompany.proyectopolizasfinal.modelo.Cliente;
import com.mycompany.proyectopolizasfinal.modelo.Direccion;
import com.mycompany.proyectopolizasfinal.repositorio.PersistenciaException;
import com.mycompany.proyectopolizasfinal.repositorio.RepositorioCrud;
import com.mycompany.proyectopolizasfinal.util.Formatos;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Tabla {@code cliente}. Las columnas de resumen (pólizas activas, prima, estatus de adeudo)
 * se calculan a partir de {@code poliza} y {@code pago}.
 */
public class ClienteRepositorioJdbc extends BaseRepositorioJdbc implements RepositorioCrud<Cliente> {

    private static final String SELECT_BASE = """
            SELECT c.*,
                   (SELECT COUNT(*) FROM poliza p
                     WHERE p.id_cliente = c.id_cliente AND p.estado IN ('Activa','Por Vencer')) AS polizas_activas,
                   (SELECT COALESCE(SUM(vp.prima_total), 0) FROM poliza p
                     JOIN v_prima_poliza vp ON vp.id_poliza = p.id_poliza
                     WHERE p.id_cliente = c.id_cliente AND p.estado IN ('Activa','Por Vencer')) AS prima_activa,
                   (SELECT COUNT(*) FROM pago g JOIN poliza p ON p.id_poliza = g.id_poliza
                     WHERE p.id_cliente = c.id_cliente AND g.estado = 'Vencido') AS pagos_vencidos
            FROM cliente c
            """;

    public ClienteRepositorioJdbc(ConexionBD conexionBD) {
        super(conexionBD);
    }

    @Override
    public List<Cliente> listar() {
        return consultarLista(SELECT_BASE + " ORDER BY c.id_cliente DESC", this::mapear);
    }

    @Override
    public Optional<Cliente> buscarPorId(int id) {
        return consultarUno(SELECT_BASE + " WHERE c.id_cliente = ?", this::mapear, id);
    }

    @Override
    public Cliente guardar(Cliente c) {
        Direccion d = direccion(c);
        int id = ejecutarInsertConId("""
                INSERT INTO cliente (tipo_persona, nombre, apellidos, rfc, telefono, correo,
                                     calle, numero, colonia, codigo_postal, ciudad, estado,
                                     fecha_registro, activo)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_DATE, ?)
                """,
                tipo(c), c.nombre(), apellidos(c), c.rfc(), c.telefono(), c.correo(),
                d.calle(), d.numero(), d.colonia(), d.codigoPostal(), d.ciudad(), d.estado(),
                activo(c));
        return buscarPorId(id).orElse(c.conId(id));
    }

    @Override
    public Cliente actualizar(Cliente c) {
        Direccion d = direccion(c);
        int filas = ejecutarUpdate("""
                UPDATE cliente SET tipo_persona = ?, nombre = ?, apellidos = ?, rfc = ?, telefono = ?,
                                   correo = ?, calle = ?, numero = ?, colonia = ?, codigo_postal = ?,
                                   ciudad = ?, estado = ?, activo = ?
                WHERE id_cliente = ?
                """,
                tipo(c), c.nombre(), apellidos(c), c.rfc(), c.telefono(), c.correo(),
                d.calle(), d.numero(), d.colonia(), d.codigoPostal(), d.ciudad(), d.estado(),
                activo(c), c.id());
        if (filas == 0) {
            throw new PersistenciaException("No se encontró el cliente con id=" + c.id());
        }
        return buscarPorId(c.id()).orElse(c);
    }

    @Override
    public void eliminar(int id) {
        ejecutarUpdate("DELETE FROM cliente WHERE id_cliente = ?", id);
    }

    private static String tipo(Cliente c) {
        return "Moral".equalsIgnoreCase(c.tipoPersona()) ? "Moral" : "Fisica";
    }

    private static String apellidos(Cliente c) {
        return "Moral".equalsIgnoreCase(c.tipoPersona()) ? null : vacioANull(c.apellidos());
    }

    /** La dirección es obligatoria y su código postal debe tener 5 dígitos (chk_cliente_cp). */
    private static Direccion direccion(Cliente c) {
        Direccion d = c.direccion();
        if (d == null || vacio(d.calle()) || vacio(d.numero()) || vacio(d.colonia())
                || vacio(d.ciudad()) || vacio(d.estado())) {
            throw new PersistenciaException("Completa la dirección del cliente: calle, número, colonia, C.P., ciudad y estado.");
        }
        if (d.codigoPostal() == null || !d.codigoPostal().trim().matches("\\d{5}")) {
            throw new PersistenciaException("El código postal debe tener 5 dígitos.");
        }
        return new Direccion(d.calle().trim(), d.numero().trim(), d.colonia().trim(),
                d.codigoPostal().trim(), d.ciudad().trim(), d.estado().trim());
    }

    private static boolean vacio(String s) {
        return s == null || s.isBlank();
    }

    private static boolean activo(Cliente c) {
        return !"Inactivo".equalsIgnoreCase(c.estatus());
    }

    private Cliente mapear(ResultSet rs) throws SQLException {
        int activas = rs.getInt("polizas_activas");
        String estatus;
        if (!rs.getBoolean("activo")) {
            estatus = "Inactivo";
        } else if (rs.getInt("pagos_vencidos") > 0) {
            estatus = "Con adeudo";
        } else {
            estatus = "Al corriente";
        }
        String resumen = activas == 0 ? "Sin pólizas"
                : activas + (activas == 1 ? " póliza activa" : " pólizas activas");
        String apellidos = rs.getString("apellidos");
        return new Cliente(
                rs.getInt("id_cliente"),
                rs.getString("nombre"),
                apellidos == null ? "" : apellidos,
                rs.getString("rfc"),
                rs.getString("tipo_persona"),
                rs.getString("telefono"),
                rs.getString("correo"),
                new Direccion(rs.getString("calle"), rs.getString("numero"), rs.getString("colonia"),
                        rs.getString("codigo_postal"), rs.getString("ciudad"), rs.getString("estado")),
                activas,
                resumen,
                Formatos.formatearMoneda(rs.getDouble("prima_activa")),
                estatus);
    }
}
