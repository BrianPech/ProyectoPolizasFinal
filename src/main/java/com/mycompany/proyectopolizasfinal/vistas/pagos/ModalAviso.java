package com.mycompany.proyectopolizasfinal.vistas.pagos;

import com.mycompany.proyectopolizasfinal.componentes.ModalFormularioBase;
import com.mycompany.proyectopolizasfinal.modelo.MovimientoPago;
import com.mycompany.proyectopolizasfinal.util.Formatos;
import java.awt.Window;
import java.time.LocalDate;
import java.util.function.Consumer;
import javax.swing.JComboBox;
import javax.swing.JTextField;

/**
 * Modal flotante para registrar o enviar un aviso en `aviso_vencimiento` según `db_scheme.md`.
 */
public class ModalAviso extends ModalFormularioBase {

    private final Consumer<MovimientoPago> onGuardar;

    private final JTextField txtPoliza = crearCampoTexto("Ej. POL-2026-0139 · María López");
    private final JComboBox<String> cmbTipoAviso = crearCombo(new String[]{"Renovacion_Poliza", "Cobro_Cuota"});
    private final JComboBox<String> cmbMedio = crearCombo(new String[]{"Correo", "Notificación en Pantalla"});
    private final JComboBox<String> cmbEstado = crearCombo(new String[]{"Enviado", "Pendiente", "Contactado", "Renovado"});

    public ModalAviso(Window owner, String polizaInicial, Consumer<MovimientoPago> onGuardar) {
        super(owner,
                "Enviar Aviso",
                "Registrar aviso de vencimiento",
                "Tabla aviso_vencimiento (tipo_aviso, medio_envio y estado; los días se calculan)",
                "send.svg",
                540,
                380);
        this.onGuardar = onGuardar;

        agregarCampo(0, "Póliza / Cliente *", txtPoliza);
        agregarCampo(1, "Tipo de aviso *", cmbTipoAviso);
        agregarCampo(2, "Medio de envío *", cmbMedio);
        agregarCampo(3, "Estado", cmbEstado);

        if (polizaInicial != null && !polizaInicial.isBlank()) {
            txtPoliza.setText(polizaInicial);
        }
        btnGuardar.setText("Registrar Aviso");
        finalizarLayout(owner);
    }

    @Override
    protected boolean validarYGuardar() {
        limpiarErrores(txtPoliza);
        if (estaVacio(txtPoliza)) {
            return mostrarError("Indica la póliza o cliente destinatario.", txtPoliza);
        }

        String tipo = (String) cmbTipoAviso.getSelectedItem();
        String concepto = "Cobro_Cuota".equals(tipo) ? "Aviso de cobro de cuota" : "Aviso de renovación";

        if (onGuardar != null) {
            onGuardar.accept(new MovimientoPago(
                    0,
                    concepto,
                    txtPoliza.getText().trim(),
                    "Aviso",
                    (String) cmbMedio.getSelectedItem(),
                    "Generado hoy",
                    Formatos.formatearFechaCorta(LocalDate.now()),
                    "Días calculados al guardar",
                    "—",
                    (String) cmbEstado.getSelectedItem()
            ));
        }
        return true;
    }
}
