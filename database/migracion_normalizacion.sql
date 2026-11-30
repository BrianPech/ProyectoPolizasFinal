-- =====================================================================
--  polizas_db — MIGRACIÓN: normalización (1FN / 3FN) y tipos de datos
--  Úsala en una base que YA tiene la tabla modelo (migracion_modelo.sql).
--  Si vas a crear la base desde cero, usa database/polizas_db.sql.
--
--  1FN  cliente.direccion        -> calle, numero, colonia, codigo_postal, ciudad, estado
--  1FN  reporte.parametros_filtros -> tabla reporte_parametro (clave, valor)
--  3FN  poliza.prima_total        -> se elimina; vista v_prima_poliza = SUM(prima_cobertura)
--  3FN  aviso_vencimiento         -> se elimina dias_restantes (DATEDIFF al consultar) y
--                                    arco exclusivo: id_poliza (renovación) XOR id_pago (cobro)
--  Tipos: reporte.tipo ENUM, numero_serie_vin CHAR(17), anio YEAR,
--         numero_cuota TINYINT UNSIGNED. deducible se queda DECIMAL(5,2) (es porcentaje).
--
--  ANTES DE EJECUTAR haz un respaldo (los ALTER TABLE no se pueden deshacer):
--    mysqldump -u root --result-file=polizas_db_respaldo.sql polizas_db
--  Compatible con MariaDB 10.4+ (XAMPP) / MySQL 8
-- =====================================================================
USE polizas_db;
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 0) Revisión previa: cada consulta debe devolver 0 filas.
--    Si alguna devuelve datos, corrígelos antes de continuar, o el ALTER fallará.
-- ---------------------------------------------------------------------
SELECT id_vehiculo, placas, numero_serie_vin AS vin_que_no_tiene_17
FROM vehiculo WHERE CHAR_LENGTH(numero_serie_vin) <> 17;

SELECT id_reporte, tipo AS tipo_no_valido
FROM reporte
WHERE tipo NOT IN ('Pólizas Vigentes','Vencimientos y Renovaciones','Cobranza y Pagos','Cancelaciones');

-- ---------------------------------------------------------------------
-- 1) cliente.direccion -> columnas atómicas (1FN)
--    Se toma lo que se pueda del texto anterior ("Calle 123, Ciudad, Estado");
--    lo que no venga se marca como "Sin especificar" / "00000" para corregirlo en la app.
-- ---------------------------------------------------------------------
ALTER TABLE cliente
  ADD COLUMN calle         VARCHAR(100) NULL AFTER correo,
  ADD COLUMN numero        VARCHAR(20)  NULL AFTER calle,
  ADD COLUMN colonia       VARCHAR(80)  NULL AFTER numero,
  ADD COLUMN codigo_postal CHAR(5)      NULL AFTER colonia,
  ADD COLUMN ciudad        VARCHAR(80)  NULL AFTER codigo_postal,
  ADD COLUMN estado        VARCHAR(50)  NULL AFTER ciudad;

UPDATE cliente
SET calle  = LEFT(TRIM(REGEXP_REPLACE(TRIM(SUBSTRING_INDEX(direccion, ',', 1)), '\\s*[0-9]+[A-Za-z]?$', '')), 100),
    numero = COALESCE(NULLIF(REGEXP_SUBSTR(TRIM(SUBSTRING_INDEX(direccion, ',', 1)), '[0-9]+[A-Za-z]?$'), ''), 'S/N'),
    colonia = 'Sin especificar',
    codigo_postal = COALESCE(NULLIF(REGEXP_SUBSTR(direccion, '\\b[0-9]{5}\\b'), ''), '00000'),
    ciudad = IF(direccion LIKE '%,%',
                LEFT(TRIM(SUBSTRING_INDEX(SUBSTRING_INDEX(direccion, ',', 2), ',', -1)), 80),
                'Sin especificar'),
    estado = IF(CHAR_LENGTH(direccion) - CHAR_LENGTH(REPLACE(direccion, ',', '')) >= 2,
                LEFT(TRIM(SUBSTRING_INDEX(direccion, ',', -1)), 50),
                'Sin especificar');
UPDATE cliente SET calle = 'Sin especificar' WHERE calle IS NULL OR calle = '';

ALTER TABLE cliente
  MODIFY calle         VARCHAR(100) NOT NULL,
  MODIFY numero        VARCHAR(20)  NOT NULL COMMENT 'Número exterior e interior; S/N si no tiene',
  MODIFY colonia       VARCHAR(80)  NOT NULL,
  MODIFY codigo_postal CHAR(5)      NOT NULL,
  MODIFY ciudad        VARCHAR(80)  NOT NULL,
  MODIFY estado        VARCHAR(50)  NOT NULL COMMENT 'Entidad federativa',
  ADD CONSTRAINT chk_cliente_cp CHECK (codigo_postal REGEXP '^[0-9]{5}$'),
  DROP COLUMN direccion;

-- ---------------------------------------------------------------------
-- 2) vehiculo: VIN CHAR(17) de longitud fija y año tipo YEAR
-- ---------------------------------------------------------------------
ALTER TABLE vehiculo DROP CONSTRAINT chk_vehiculo_vin;
ALTER TABLE vehiculo DROP CONSTRAINT chk_vehiculo_anio;
ALTER TABLE vehiculo
  MODIFY numero_serie_vin CHAR(17) NOT NULL COMMENT 'VIN estándar de 17 caracteres',
  MODIFY anio YEAR NOT NULL,
  ADD CONSTRAINT chk_vehiculo_vin  CHECK (CHAR_LENGTH(numero_serie_vin) = 17),
  ADD CONSTRAINT chk_vehiculo_anio CHECK (anio BETWEEN 1901 AND 2100);

-- ---------------------------------------------------------------------
-- 3) poliza.prima_total -> se calcula con SUM(prima_cobertura) (3FN)
--    Si una póliza tiene coberturas con prima 0 (versión anterior), su prima total
--    se pasa a la primera cobertura para no perder el monto.
-- ---------------------------------------------------------------------
UPDATE poliza_cobertura pc
JOIN (SELECT p.id_poliza, p.prima_total, MIN(c.id_poliza_cobertura) AS primera
      FROM poliza p
      JOIN poliza_cobertura c ON c.id_poliza = p.id_poliza
      GROUP BY p.id_poliza, p.prima_total
      HAVING SUM(c.prima_cobertura) = 0 AND p.prima_total > 0) x
  ON pc.id_poliza_cobertura = x.primera
SET pc.prima_cobertura = x.prima_total;

-- Aviso: pólizas sin coberturas; su prima total quedará en 0 porque no hay dónde guardarla.
SELECT p.numero_poliza, p.prima_total AS prima_que_quedara_en_0
FROM poliza p
WHERE NOT EXISTS (SELECT 1 FROM poliza_cobertura c WHERE c.id_poliza = p.id_poliza)
  AND p.prima_total > 0;

ALTER TABLE poliza DROP CONSTRAINT chk_poliza_prima;
ALTER TABLE poliza DROP COLUMN prima_total;

ALTER TABLE poliza_cobertura
  MODIFY deducible       DECIMAL(5,2)  NOT NULL COMMENT 'Porcentaje deducible (0 a 100); no es un monto en dinero',
  MODIFY prima_cobertura DECIMAL(10,2) NOT NULL COMMENT 'Prima de esta cobertura; su suma es la prima total de la póliza';

CREATE OR REPLACE VIEW v_prima_poliza AS
SELECT p.id_poliza,
       COALESCE(SUM(pc.prima_cobertura), 0) AS prima_total
FROM poliza p
LEFT JOIN poliza_cobertura pc ON pc.id_poliza = p.id_poliza
GROUP BY p.id_poliza;

-- ---------------------------------------------------------------------
-- 4) pago.numero_cuota -> TINYINT UNSIGNED
-- ---------------------------------------------------------------------
ALTER TABLE pago MODIFY numero_cuota TINYINT UNSIGNED NOT NULL DEFAULT 1;

-- ---------------------------------------------------------------------
-- 5) aviso_vencimiento: sin dias_restantes y con arco exclusivo (3FN)
-- ---------------------------------------------------------------------
ALTER TABLE aviso_vencimiento DROP CONSTRAINT chk_aviso_tipo;
ALTER TABLE aviso_vencimiento MODIFY id_poliza INT NULL COMMENT 'Solo en avisos de renovación';
UPDATE aviso_vencimiento SET id_poliza = NULL WHERE tipo_aviso = 'Cobro_Cuota';
ALTER TABLE aviso_vencimiento
  MODIFY id_pago INT NULL COMMENT 'Solo en avisos de cobro; la póliza se obtiene por pago',
  DROP COLUMN dias_restantes,
  ADD CONSTRAINT chk_aviso_arco CHECK (
    (tipo_aviso = 'Cobro_Cuota'       AND id_pago IS NOT NULL AND id_poliza IS NULL) OR
    (tipo_aviso = 'Renovacion_Poliza' AND id_poliza IS NOT NULL AND id_pago IS NULL)
  );

-- ---------------------------------------------------------------------
-- 6) reporte: parámetros en tabla hija (1FN) y tipo ENUM
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS reporte_parametro (
  id_parametro INT          NOT NULL AUTO_INCREMENT,
  id_reporte   INT          NOT NULL,
  clave        VARCHAR(30)  NOT NULL COMMENT 'folio, categoria, rango, registros, estado, filtros',
  valor        VARCHAR(255) NOT NULL,
  PRIMARY KEY (id_parametro),
  UNIQUE KEY uq_reporte_parametro (id_reporte, clave),
  CONSTRAINT fk_parametro_reporte FOREIGN KEY (id_reporte)
    REFERENCES reporte (id_reporte) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB COMMENT='Parámetros y filtros de cada reporte generado';

-- Cada línea "clave=valor" del campo anterior pasa a ser una fila.
INSERT IGNORE INTO reporte_parametro (id_reporte, clave, valor)
WITH RECURSIVE lineas AS (
  SELECT id_reporte,
         SUBSTRING_INDEX(parametros_filtros, '\n', 1) AS linea,
         SUBSTRING(parametros_filtros, CHAR_LENGTH(SUBSTRING_INDEX(parametros_filtros, '\n', 1)) + 2) AS resto
  FROM reporte
  UNION ALL
  SELECT id_reporte,
         SUBSTRING_INDEX(resto, '\n', 1),
         SUBSTRING(resto, CHAR_LENGTH(SUBSTRING_INDEX(resto, '\n', 1)) + 2)
  FROM lineas
  WHERE resto <> ''
)
SELECT id_reporte,
       LEFT(TRIM(SUBSTRING_INDEX(linea, '=', 1)), 30),
       LEFT(TRIM(SUBSTRING(linea, LOCATE('=', linea) + 1)), 255)
FROM lineas
WHERE LOCATE('=', linea) > 1;

ALTER TABLE reporte
  MODIFY tipo ENUM('Pólizas Vigentes','Vencimientos y Renovaciones','Cobranza y Pagos','Cancelaciones') NOT NULL,
  DROP COLUMN parametros_filtros;
-- Sin modo estricto, MySQL guarda '' cuando el valor no está en el ENUM: se rechaza con un CHECK
ALTER TABLE reporte ADD CONSTRAINT chk_reporte_tipo CHECK (tipo <> '');

-- ---------------------------------------------------------------------
-- 7) Vista de vehículos (se recrea por el cambio de tipos) y comprobación final
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_vehiculo AS
SELECT v.id_vehiculo, v.id_modelo, mo.id_marca, ma.nombre_marca, mo.nombre AS modelo,
       v.placas, v.numero_serie_vin, v.anio, v.color, v.uso, v.activo
FROM vehiculo v
JOIN modelo mo ON mo.id_modelo = v.id_modelo
JOIN marca  ma ON ma.id_marca  = mo.id_marca;

SELECT id_cliente, calle, numero, colonia, codigo_postal, ciudad, estado FROM cliente;
SELECT p.numero_poliza, vp.prima_total FROM poliza p JOIN v_prima_poliza vp ON vp.id_poliza = p.id_poliza;
