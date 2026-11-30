package com.mycompany.proyectopolizasfinal.vistas.clientes;

import com.formdev.flatlaf.FlatClientProperties;
import com.mycompany.proyectopolizasfinal.componentes.ModalFormularioBase;
import com.mycompany.proyectopolizasfinal.modelo.Cliente;
import com.mycompany.proyectopolizasfinal.modelo.Direccion;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.function.Consumer;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Modal flotante para crear o editar un registro de `cliente` según `db_scheme.md`.
 * La dirección se captura en partes (calle, número, colonia, C.P., ciudad y estado) porque
 * cada una es una columna de la tabla (1FN).
 */
public class ModalCliente extends ModalFormularioBase {

    private final Consumer<Cliente> onGuardar;
    private final Cliente existente;

    private final JComboBox<String> cmbTipo = crearCombo(new String[]{"Fisica", "Moral"});
    private final JTextField txtNombre = crearCampoTexto("Nombre o Razón Social (máx. 100)");
    private final JTextField txtApellidos = crearCampoTexto("Apellidos (opcional si es Moral, máx. 100)");
    private final JTextField txtRfc = crearCampoTexto("12 o 13 caracteres (ej. PEMJ880412H19)");
    private final JTextField txtTelefono = crearCampoTexto("Ej. 55 4120 8831 (máx. 20)");
    private final JTextField txtCorreo = crearCampoTexto("correo@dominio.com (máx. 100)");
    private final JTextField txtCalle = crearCampoTexto("Calle o avenida");
    private final JTextField txtNumero = crearCampoTexto("Núm. (S/N)");
    private final JTextField txtColonia = crearCampoTexto("Colonia o fraccionamiento");
    private final JTextField txtCp = crearCampoTexto("C.P.");
    private final JTextField txtCiudad = crearCampoTexto("Ciudad o municipio");
    private final JTextField txtEstado = crearCampoTexto("Ej. Quintana Roo");
    private final JCheckBox chkActivo = new JCheckBox("Cliente activo", true);

    public ModalCliente(Window owner, Cliente existente, Consumer<Cliente> onGuardar) {
        super(owner,
                existente == null ? "Nuevo Cliente" : "Editar Cliente",
                existente == null ? "Registrar cliente" : "Editar cliente",
                "Tabla cliente (tipo_persona, RFC, contacto, dirección en partes, activo)",
                "user.svg",
                560,
                655);
        this.existente = existente;
        this.onGuardar = onGuardar;

        agregarCampo(0, "Tipo persona *", cmbTipo);
        agregarCampo(1, "Nombre / Razón social *", txtNombre);
        agregarCampo(2, "Apellidos", txtApellidos);
        agregarCampo(3, "RFC *", txtRfc);
        agregarCampo(4, "Teléfono *", txtTelefono);
        agregarCampo(5, "Correo *", txtCorreo);
        agregarCampo(6, "Calle y número *", fila(txtCalle, 0.72, txtNumero, 0.28));
        agregarCampo(7, "Colonia *", txtColonia);
        agregarCampo(8, "C.P. y ciudad *", fila(txtCp, 0.28, txtCiudad, 0.72));
        agregarCampo(9, "Estado *", txtEstado);

        chkActivo.setOpaque(false);
        chkActivo.setFocusPainted(false);
        chkActivo.putClientProperty(FlatClientProperties.STYLE, "font: -1;");
        agregarCampo(10, "Activo", chkActivo);

        cmbTipo.addActionListener(_ -> actualizarEstadoApellidos());
        if (existente != null) {
            cargarDatos(existente);
            btnGuardar.setText("Guardar cambios");
        } else {
            btnGuardar.setText("Registrar Cliente");
        }
        actualizarEstadoApellidos();
        finalizarLayout(owner);
    }

    /** Dos campos en un mismo renglón (por ejemplo, calle y número). */
    private static JPanel fila(JComponent a, double pesoA, JComponent b, double pesoB) {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = pesoA;
        g.insets = new Insets(0, 0, 0, 8);
        p.add(a, g);
        g.gridx = 1;
        g.weightx = pesoB;
        g.insets = new Insets(0, 0, 0, 0);
        p.add(b, g);
        return p;
    }

    private void cargarDatos(Cliente c) {
        cmbTipo.setSelectedItem(c.tipoPersona());
        txtNombre.setText(c.nombre());
        txtApellidos.setText(c.apellidos() != null ? c.apellidos() : "");
        txtRfc.setText(c.rfc());
        txtTelefono.setText(c.telefono());
        txtCorreo.setText(c.correo());
        Direccion d = c.direccion();
        if (d != null) {
            txtCalle.setText(texto(d.calle()));
            txtNumero.setText(texto(d.numero()));
            txtColonia.setText(texto(d.colonia()));
            txtCp.setText(texto(d.codigoPostal()));
            txtCiudad.setText(texto(d.ciudad()));
            txtEstado.setText(texto(d.estado()));
        }
        chkActivo.setSelected(!"Inactivo".equalsIgnoreCase(c.estatus()));
    }

    private static String texto(String s) {
        return s == null ? "" : s;
    }

    private void actualizarEstadoApellidos() {
        boolean fisica = "Fisica".equals(cmbTipo.getSelectedItem());
        txtApellidos.setEnabled(fisica);
        if (!fisica) {
            txtApellidos.setText("");
        }
    }

    @Override
    protected boolean validarYGuardar() {
        limpiarErrores(txtNombre, txtApellidos, txtRfc, txtTelefono, txtCorreo,
                txtCalle, txtNumero, txtColonia, txtCp, txtCiudad, txtEstado);
        String nombre = txtNombre.getText().trim();
        if (nombre.isEmpty() || nombre.length() > 100) {
            return mostrarError("Ingresa un nombre válido (1 a 100 caracteres).", txtNombre);
        }
        String apellidos = txtApellidos.getText().trim();
        if (apellidos.length() > 100) {
            return mostrarError("Los apellidos no deben exceder 100 caracteres.", txtApellidos);
        }
        String rfc = txtRfc.getText().trim().toUpperCase();
        if (rfc.length() < 12 || rfc.length() > 13) {
            return mostrarError("El RFC debe tener 12 o 13 caracteres.", txtRfc);
        }
        String tel = txtTelefono.getText().trim();
        if (tel.isEmpty() || tel.length() > 20) {
            return mostrarError("Ingresa un teléfono válido (máx. 20 caracteres).", txtTelefono);
        }
        String correo = txtCorreo.getText().trim();
        if (correo.isEmpty() || correo.length() > 100 || !correo.contains("@")) {
            return mostrarError("Ingresa un correo válido (máx. 100 caracteres).", txtCorreo);
        }
        String calle = txtCalle.getText().trim();
        if (calle.isEmpty() || calle.length() > 100) {
            return mostrarError("Ingresa la calle (1 a 100 caracteres).", txtCalle);
        }
        String numero = txtNumero.getText().trim();
        if (numero.isEmpty()) {
            numero = "S/N";
        } else if (numero.length() > 20) {
            return mostrarError("El número no debe exceder 20 caracteres.", txtNumero);
        }
        String colonia = txtColonia.getText().trim();
        if (colonia.isEmpty() || colonia.length() > 80) {
            return mostrarError("Ingresa la colonia (1 a 80 caracteres).", txtColonia);
        }
        String cp = txtCp.getText().trim();
        if (!cp.matches("\\d{5}")) {
            return mostrarError("El código postal debe tener 5 dígitos.", txtCp);
        }
        String ciudad = txtCiudad.getText().trim();
        if (ciudad.isEmpty() || ciudad.length() > 80) {
            return mostrarError("Ingresa la ciudad o municipio (1 a 80 caracteres).", txtCiudad);
        }
        String estado = txtEstado.getText().trim();
        if (estado.isEmpty() || estado.length() > 50) {
            return mostrarError("Ingresa el estado (1 a 50 caracteres).", txtEstado);
        }

        int polizas = existente != null ? existente.polizasActivas() : 0;
        String resumen = existente != null ? existente.resumenPolizas() : "Sin pólizas";
        String prima = existente != null ? existente.primaAnual() : "$0";
        String estatus;
        if (!chkActivo.isSelected()) {
            estatus = "Inactivo";
        } else if (existente != null && !"Inactivo".equalsIgnoreCase(existente.estatus())) {
            estatus = existente.estatus();
        } else {
            estatus = "Al corriente";
        }

        if (onGuardar != null) {
            onGuardar.accept(new Cliente(
                    existente != null ? existente.id() : 0,
                    nombre,
                    "Fisica".equals(cmbTipo.getSelectedItem()) ? apellidos : "",
                    rfc,
                    (String) cmbTipo.getSelectedItem(),
                    tel,
                    correo,
                    new Direccion(calle, numero, colonia, cp, ciudad, estado),
                    polizas,
                    resumen,
                    prima,
                    estatus
            ));
        }
        return true;
    }
}
