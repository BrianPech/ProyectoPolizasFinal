# Pendientes del equipo — normalización y correcciones

Rama: `feature/conexion-mysql` · Actualizado: 29 de noviembre de 2026

## Qué cambió

- **Normalización (3FN):** se eliminó la dependencia transitiva `vehiculo → modelo → marca` con la tabla nueva **`modelo`**. `vehiculo` ahora guarda solo `id_modelo`; la marca se obtiene a través del modelo. La base pasa a **15 tablas**.
- **DER corregido:** cardinalidades de *renueva a* (0..1 : 0..1), *genera cuotas* (1 : 1..\*) y *cobra* (0..1 : 0..\*); `id_poliza_anterior` es UNIQUE.
- **Emisión de pólizas:** ahora se guardan las **coberturas** y se generan las **cuotas** en una sola transacción. El asistente pide la **suma asegurada del vehículo** en el paso 2.
- **Normalización de la revisión (1FN y 3FN):**
  - `cliente.direccion` se dividió en `calle`, `numero`, `colonia`, `codigo_postal`, `ciudad` y `estado`.
  - `reporte.parametros_filtros` pasó a la tabla nueva `reporte_parametro` (una fila por parámetro).
  - `poliza.prima_total` ya no se guarda: es la suma de `prima_cobertura` (vista `v_prima_poliza`). El asistente pide la **prima de cada cobertura**.
  - `aviso_vencimiento`: se quitó `dias_restantes` (se calcula) y ahora es **arco exclusivo**: renovación guarda solo `id_poliza`, cobro solo `id_pago`.
  - Tipos: `reporte.tipo` ENUM, VIN `CHAR(17)` (exactamente 17), `anio` YEAR, `numero_cuota` TINYINT UNSIGNED.
  - La base pasa a **16 tablas**.
- **Commits:** `8514093` (tabla modelo), `b54f9c1` (UNIQUE de renovación), `b75e715` (coberturas y cuotas) y el de la normalización.

## Lo que tiene que hacer cada uno

1. **Bajar los cambios**
   ```
   git checkout feature/conexion-mysql
   git pull
   ```

2. **Actualizar la base de datos** (si no, el módulo de vehículos falla). Escoger una opción:
   - **A. Datos de prueba (más fácil):** importar `database/polizas_db.sql` en phpMyAdmin. Crea las 16 tablas y 21 modelos de ejemplo.
   - **B. Conservar los datos** (en este orden):
     1. Respaldo (Shell de XAMPP):
        ```
        mysqldump -u root --result-file=polizas_db_respaldo.sql polizas_db
        ```
     2. Si su base todavía no tiene la tabla `modelo`: importar `database/migracion_modelo.sql` (pestaña **Importar**). Debe salir `vehiculos_sin_modelo = 0`.
     3. Si todavía no lo corrieron, en la pestaña **SQL**:
        ```sql
        ALTER TABLE poliza ADD UNIQUE KEY uq_poliza_anterior (id_poliza_anterior);
        ```
     4. Importar `database/migracion_normalizacion.sql`. Las dos primeras consultas deben salir vacías (VIN que no tengan 17 caracteres y reportes con tipo no válido); si no, corrijan esos datos antes. La dirección de sus clientes se reparte como se pueda y lo que falte queda como «Sin especificar» / C.P. `00000`: corríjanlo editando el cliente en la app.
     5. Las pólizas que no tenían coberturas quedan con prima 0 (la migración las lista). Es normal en datos de prueba.

3. **Recompilar en NetBeans.** El `pom.xml` pide Java 26; si tienen JDK 25 y no compila, cambien `maven.compiler.release` a `25` solo en su copia (no lo suban).

4. **Probar Vehículos:** registrar uno con marca y modelo (ej. Nissan / Versa). El modelo se da de alta solo si no existe.

5. **Probar Pólizas:** emitir una póliza nueva con suma asegurada (ej. 350000) y la **prima de cada cobertura** en el paso 2; en el paso 3 la prima total aparece sola. También prueben **Clientes** (la dirección ahora va en partes; el C.P. debe tener 5 dígitos) y **Vehículos** (el VIN debe tener 17 caracteres).

6. **Revisar el detalle de esa póliza:**
   - Pestaña **Coberturas:** las que marcaron, con suma y deducible.
   - Pestaña **Pagos y cuotas:** sus cuotas (anual Semestral = 2 cuotas «Pendiente»).

7. Las pólizas emitidas **antes** de este cambio no tienen coberturas ni cuotas. Es normal.

## Documento

8. Usar **`Sistema de Gestion de Polizas (Fase 4) - corregido.docx`** como la versión actual. Si alguien editó el documento por su lado, que copie sus cambios a esta versión (no al revés).

9. **Falta poner las capturas** de la Fase 4 en los recuadros «[ Insertar captura … ]»:
   - §4.4 Clientes, §5.4 Vehículos y §6.4 Pólizas.
   - Para §6.4: el paso 2 del asistente con la suma asegurada y las pestañas **Coberturas** y **Pagos y cuotas** del detalle.

## Para explicar en la entrega

- **1FN:** la dirección del cliente y los parámetros del reporte ya no van en un solo campo: cada dato es una columna o una fila.
- **3FN:** ya no hay dependencias transitivas. `vehiculo → modelo → marca` se resolvió con la tabla `modelo`; `aviso_vencimiento` usa arco exclusivo (CHECK `chk_aviso_arco`), y `prima_total` y `dias_restantes` se calculan en lugar de guardarse.
- `poliza.estado` y `pago.estado` se siguen guardando porque «Cancelada» / «Cancelado» no se pueden deducir de las fechas.
- `deducible` se queda como `DECIMAL(5,2)` porque es un porcentaje (0 a 100), no un monto en dinero.
- `reporte.tipo` tiene además `CHECK (tipo <> '')`: el MySQL de XAMPP no usa modo estricto y, sin ese CHECK, un tipo que no está en el ENUM se guardaría vacío.
- El documento corregido ya refleja esta normalización: DER de 16 entidades, §3.4 a §3.6, modelo relacional, script, pruebas de la §6.2 (11 pruebas) y Fase 4.
