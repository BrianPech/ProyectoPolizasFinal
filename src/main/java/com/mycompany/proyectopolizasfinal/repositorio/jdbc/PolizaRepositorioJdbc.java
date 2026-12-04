package com.mycompany.proyectopolizasfinal.repositorio.jdbc;

import com.mycompany.proyectopolizasfinal.modelo.CoberturaContratada;
import com.mycompany.proyectopolizasfinal.modelo.Poliza;
import com.mycompany.proyectopolizasfinal.repositorio.ContextoSesion;
import com.mycompany.proyectopolizasfinal.repositorio.PersistenciaException;
import com.mycompany.proyectopolizasfinal.repositorio.RepositorioCrud;
import com.mycompany.proyectopolizasfinal.util.Formatos;
import com.mycompany.proyectopolizasfinal.util.PlanCuotas;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Tabla {@code poliza} (con sus llaves a cliente, vehículo, aseguradora, tipo y agente),
 * sus coberturas en {@code poliza_cobertura}, sus cuotas en {@code pago} y su trámite de
 * cancelación en {@code cancelacion_poliza}.
 * <p>
 * Al emitir, la póliza, sus coberturas y sus cuotas se guardan en una sola transacción:
 * o se guarda todo o no se guarda nada (DER: incluye 1 : 1..* y genera cuotas 1 : 1..*).
 * <p>
 * El asistente de pólizas captura cliente y vehículo como texto, así que aquí se resuelven:
 * <ul>
 *   <li>Cliente: por nombre completo, nombre/razón social o RFC.</li>
 *   <li>Vehículo: por placas o VIN (acepta "Nissan Versa · ABC-123").</li>
 *   <li>Aseguradora y tipo de póliza: por nombre en sus catálogos.</li>
 *   <li>Agente vendedor: el usuario con sesión abierta.</li>
 * </ul>
 */
public class PolizaRepositorioJdbc extends BaseRepositorioJdbc implements RepositorioCrud<Poliza> {

    private static final String SELECT_BASE = """
            SELECT p.*,
                   TRIM(CONCAT(c.nombre, ' ', COALESCE(c.apellidos, ''))) AS cliente,
                   CONCAT(m.nombre_marca, ' ', mo.nombre, ' · ', v.placas) AS vehiculo,
                   a.nombre AS aseguradora,
                   t.nombre_tipo AS tipo,
                   COALESCE(vp.prima_total, 0) AS prima_total,
                   cp.id_cancelacion, cp.motivo, cp.devolucion_prima
            FROM poliza p
            LEFT JOIN v_prima_poliza vp ON vp.id_poliza = p.id_poliza
            JOIN cliente c ON c.id_cliente = p.id_cliente
            JOIN vehiculo v ON v.id_vehiculo = p.id_vehiculo
            JOIN modelo mo ON mo.id_modelo = v.id_modelo
            JOIN marca m ON m.id_marca = mo.id_marca
            JOIN compania_aseguradora a ON a.id_aseguradora = p.id_aseguradora
            JOIN tipo_poliza t ON t.id_tipo_poliza = p.id_tipo_poliza
            LEFT JOIN cancelacion_poliza cp ON cp.id_poliza = p.id_poliza
            """;

    private static final String SELECT_COBERTURAS = """
            SELECT pc.id_poliza, c.nombre, pc.suma_asegurada, pc.deducible, pc.prima_cobertura
            FROM poliza_cobertura pc
            JOIN cobertura c ON c.id_cobertura = pc.id_cobertura
            """;

    public PolizaRepositorioJdbc(ConexionBD conexionBD) {
        super(conexionBD);
    }

    @Override
    public List<Poliza> listar() {
        List<Poliza> polizas = consultarLista(SELECT_BASE + " ORDER BY p.id_poliza DESC", this::mapear);
        Map<Integer, List<CoberturaContratada>> coberturas = consultarLista(
                SELECT_COBERTURAS + " ORDER BY pc.id_poliza, pc.id_poliza_cobertura", this::mapearCobertura)
                .stream()
                .collect(Collectors.groupingBy(Map.Entry::getKey, LinkedHashMap::new,
                        Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
        List<Poliza> resultado = new ArrayList<>(polizas.size());
        for (Poliza p : polizas) {
            resultado.add(p.conCoberturas(coberturas.getOrDefault(p.id(), List.of())));
        }
        return resultado;
    }

    @Override
    public Optional<Poliza> buscarPorId(int id) {
        return consultarUno(SELECT_BASE + " WHERE p.id_poliza = ?", this::mapear, id)
                .map(p -> p.conCoberturas(consultarLista(
                        SELECT_COBERTURAS + " WHERE pc.id_poliza = ? ORDER BY pc.id_poliza_cobertura",
                        this::mapearCobertura, id).stream().map(Map.Entry::getValue).toList()));
    }

    @Override
    public Poliza guardar(Poliza p) {
        int idAgente = ContextoSesion.idUsuarioActual();
        if (idAgente <= 0) {
            throw new PersistenciaException(
                    "Para emitir pólizas inicia sesión con un usuario registrado en la base de datos.");
        }
        int idCliente = idCliente(p.cliente());
        int idVehiculo = idVehiculo(p.vehiculo());
        int idAseguradora = requerirId(
                "La aseguradora '" + p.aseguradora() + "' no existe. Regístrala en Catálogos.",
                "SELECT id_aseguradora FROM compania_aseguradora WHERE nombre = ?", p.aseguradora());
        int idTipo = requerirId(
                "El tipo de póliza '" + p.tipo() + "' no existe. Regístralo en Catálogos.",
                "SELECT id_tipo_poliza FROM tipo_poliza WHERE nombre_tipo = ?", p.tipo());

        String periodicidad = periodicidad(p.detalleVigencia());
        LocalDate vencimiento = Formatos.parsearFechaCorta(p.vigencia());
        if (vencimiento == null) {
            throw new PersistenciaException("Fecha de vencimiento inválida: " + p.vigencia());
        }
        // El asistente envía la fecha de inicio; si no llega, se asume una vigencia de un año.
        LocalDate inicio = p.fechaInicio() != null ? p.fechaInicio() : vencimiento.minusYears(1);

        // Coberturas: toda póliza incluye al menos una (DER: incluye 1 : 1..*).
        List<CoberturaContratada> coberturas = p.coberturas();
        if (coberturas.isEmpty()) {
            throw new PersistenciaException("Selecciona al menos una cobertura para la póliza.");
        }
        List<Integer> idsCobertura = new ArrayList<>(coberturas.size());
        for (CoberturaContratada c : coberturas) {
            idsCobertura.add(requerirId(
                    "La cobertura '" + c.nombre() + "' no existe en el catálogo. Regístrala en Catálogos.",
                    "SELECT id_cobertura FROM cobertura WHERE nombre = ?", c.nombre()));
        }

        // Prima total = suma de las primas de las coberturas (3FN: no se guarda en poliza).
        BigDecimal prima = BigDecimal.ZERO;
        for (CoberturaContratada c : coberturas) {
            if (c.prima() <= 0) {
                throw new PersistenciaException("La cobertura '" + c.nombre() + "' debe tener una prima mayor a 0.");
            }
            prima = prima.add(BigDecimal.valueOf(c.prima()));
        }
        prima = prima.setScale(2, RoundingMode.HALF_UP);

        // Cuotas: según la vigencia y la periodicidad (DER: genera cuotas 1 : 1..*).
        List<PlanCuotas.Cuota> cuotas;
        try {
            cuotas = PlanCuotas.generar(inicio, vencimiento, periodicidad, prima);
        } catch (IllegalArgumentException ex) {
            throw new PersistenciaException(ex.getMessage(), ex);
        }

        int id = enTransaccion(con -> {
            int idPoliza = ejecutarInsertConIdTx(con, """
                    INSERT INTO poliza (numero_poliza, id_tipo_poliza, id_cliente, id_vehiculo, id_aseguradora,
                                        id_usuario, periodicidad_pago, fecha_emision, fecha_inicio,
                                        fecha_vencimiento, estado)
                    VALUES (?, ?, ?, ?, ?, ?, ?, CURRENT_DATE, ?, ?, ?)
                    """,
                    p.numero(), idTipo, idCliente, idVehiculo, idAseguradora, idAgente, periodicidad,
                    inicio, vencimiento, estado(p.estado()));
            for (int i = 0; i < coberturas.size(); i++) {
                CoberturaContratada c = coberturas.get(i);
                ejecutarUpdateTx(con, """
                        INSERT INTO poliza_cobertura (id_poliza, id_cobertura, suma_asegurada, deducible, prima_cobertura)
                        VALUES (?, ?, ?, ?, ?)
                        """, idPoliza, idsCobertura.get(i), c.sumaAsegurada(), c.deducible(), c.prima());
            }
            for (PlanCuotas.Cuota q : cuotas) {
                ejecutarUpdateTx(con, """
                        INSERT INTO pago (id_poliza, numero_cuota, monto, fecha_vencimiento_cuota, estado)
                        VALUES (?, ?, ?, ?, 'Pendiente')
                        """, idPoliza, q.numero(), q.monto(), q.fechaLimite());
            }
            return idPoliza;
        });
        return buscarPorId(id).orElse(p.conId(id));
    }

    @Override
    public Poliza actualizar(Poliza p) {
        boolean tieneCancelacion = consultarEntero(
                "SELECT id_cancelacion FROM cancelacion_poliza WHERE id_poliza = ?", p.id()).isPresent();
        if (p.esCancelacion() && !tieneCancelacion) {
            registrarCancelacion(p);
        }
        int filas = ejecutarUpdate("UPDATE poliza SET estado = ? WHERE id_poliza = ?", estado(p.estado()), p.id());
        if (filas == 0) {
            throw new PersistenciaException("No se encontró la póliza con id=" + p.id());
        }
        return buscarPorId(p.id()).orElse(p);
    }

    @Override
    public void eliminar(int id) {
        ejecutarUpdate("DELETE FROM poliza WHERE id_poliza = ?", id);
    }

    /**
     * {@link Poliza#conCancelacion} guarda el motivo en detalleVigencia ("Motivo: ...")
     * y la devolución en vigencia ("Devol. $1,200"). Estado "Cancelada" = solicitud aprobada.
     */
    private void registrarCancelacion(Poliza p) {
        int idUsuario = ContextoSesion.idUsuarioActual();
        if (idUsuario <= 0) {
            throw new PersistenciaException(
                    "Para cancelar pólizas inicia sesión con un usuario registrado en la base de datos.");
        }
        String motivo = p.detalleVigencia() == null ? "" : p.detalleVigencia().replaceFirst("^Motivo:\\s*", "");
        String vig = p.vigencia() == null ? "" : p.vigencia();
        double devolucion = Formatos.parsearMonto(vig.contains("$") ? vig.substring(vig.indexOf('$')) : vig);
        boolean aprobada = "Cancelada".equalsIgnoreCase(p.estado());
        ejecutarUpdate("""
                INSERT INTO cancelacion_poliza (id_poliza, id_usuario_solicita, id_usuario_autoriza,
                                                fecha_solicitud, fecha_resolucion, motivo,
                                                devolucion_prima, estado_solicitud)
                VALUES (?, ?, ?, NOW(), ?, ?, ?, ?)
                """,
                p.id(), idUsuario, aprobada ? idUsuario : null,
                aprobada ? java.time.LocalDateTime.now() : null,
                motivo.isBlank() ? "Sin motivo" : motivo, devolucion, aprobada ? "Aprobada" : "Pendiente");
    }

    private int idCliente(String texto) {
        String t = texto == null ? "" : texto.trim();
        return requerirId(
                "No existe el cliente '" + t + "'. Regístralo primero en Clientes (usa su nombre completo o RFC).",
                """
                SELECT id_cliente FROM cliente
                WHERE TRIM(CONCAT(nombre, ' ', COALESCE(apellidos, ''))) = ? OR nombre = ? OR rfc = ?
                ORDER BY activo DESC, id_cliente LIMIT 1
                """, t, t, t);
    }

    private int idVehiculo(String texto) {
        String t = texto == null ? "" : texto.trim();
        String clave = t.contains("·") ? t.substring(t.lastIndexOf('·') + 1).trim() : t;
        return requerirId(
                "No existe el vehículo '" + t + "'. Regístralo primero en Vehículos (indica sus placas o VIN).",
                """
                SELECT id_vehiculo FROM vehiculo
                WHERE placas = ? OR numero_serie_vin = ? OR placas = ? OR numero_serie_vin = ?
                ORDER BY activo DESC, id_vehiculo LIMIT 1
                """, clave, clave, t, t);
    }

    private static String periodicidad(String valor) {
        if (valor != null) {
            for (String p : new String[]{"Contado", "Semestral", "Trimestral", "Mensual"}) {
                if (p.equalsIgnoreCase(valor.trim())) {
                    return p;
                }
            }
        }
        return "Contado";
    }

    private static String estado(String estado) {
        if (estado != null) {
            for (String e : new String[]{"Activa", "Por Vencer", "Vencida", "Cancelada"}) {
                if (e.equalsIgnoreCase(estado.trim())) {
                    return e;
                }
            }
        }
        return "Activa";
    }

    private Map.Entry<Integer, CoberturaContratada> mapearCobertura(ResultSet rs) throws SQLException {
        return Map.entry(rs.getInt("id_poliza"), new CoberturaContratada(
                rs.getString("nombre"),
                rs.getDouble("suma_asegurada"),
                rs.getDouble("deducible"),
                rs.getDouble("prima_cobertura")));
    }

    private Poliza mapear(ResultSet rs) throws SQLException {
        boolean cancelacion = rs.getObject("id_cancelacion") != null;
        String vigencia;
        String detalle;
        if (cancelacion) {
            vigencia = "Devol. " + Formatos.formatearMoneda(rs.getDouble("devolucion_prima"));
            detalle = "Motivo: " + rs.getString("motivo");
        } else {
            vigencia = Formatos.formatearFechaCorta(rs.getObject("fecha_vencimiento", LocalDate.class));
            detalle = rs.getString("periodicidad_pago");
        }
        return new Poliza(
                rs.getInt("id_poliza"),
                rs.getString("numero_poliza"),
                rs.getString("cliente"),
                rs.getString("vehiculo"),
                rs.getString("aseguradora"),
                rs.getString("tipo"),
                vigencia,
                detalle,
                Formatos.formatearMoneda(rs.getDouble("prima_total")),
                rs.getString("estado"),
                true,
                rs.getObject("id_poliza_anterior") != null,
                cancelacion);
    }
}
