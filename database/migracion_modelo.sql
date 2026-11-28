-- =====================================================================
--  polizas_db — MIGRACIÓN de una base existente a la tabla MODELO
--  Úsalo solo si polizas_db ya está creada y tiene vehículos registrados.
--  (Si vas a recrear la base desde cero, usa database/polizas_db.sql.)
--
--  Qué hace:
--    1. Crea el catálogo modelo.
--    2. Lo llena con las combinaciones (marca, modelo) que ya existen
--       en vehiculo, sin repetir.
--    3. Agrega vehiculo.id_modelo y lo enlaza con su modelo.
--    4. Quita vehiculo.id_marca y vehiculo.modelo (ya se obtienen por JOIN).
--
--  ANTES DE EJECUTAR haz un respaldo; en MySQL los ALTER TABLE confirman
--  la transacción y no se pueden revertir con ROLLBACK:
--    mysqldump -u root polizas_db > polizas_db_respaldo.sql
--  Compatible con MySQL 8 / MariaDB 10.4+ (XAMPP)
-- =====================================================================
USE polizas_db;

-- 1) Catálogo modelo ---------------------------------------------------
CREATE TABLE IF NOT EXISTS modelo (
  id_modelo INT         NOT NULL AUTO_INCREMENT,
  id_marca  INT         NOT NULL,
  nombre    VARCHAR(50) NOT NULL COMMENT 'Versa, Corolla, Silverado, etc.',
  activo    BOOLEAN     NOT NULL DEFAULT TRUE,
  PRIMARY KEY (id_modelo),
  UNIQUE KEY uq_modelo_marca_nombre (id_marca, nombre),
  CONSTRAINT fk_modelo_marca FOREIGN KEY (id_marca)
    REFERENCES marca (id_marca) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB COMMENT='Catálogo de modelos por marca (elimina vehiculo → modelo → marca)';

-- 2) Pasar los modelos que ya existen en vehiculo ----------------------
--    TRIM evita duplicados por espacios; la intercalación utf8mb4_unicode_ci
--    ya trata "versa" y "Versa" como el mismo valor.
INSERT IGNORE INTO modelo (id_marca, nombre)
SELECT DISTINCT v.id_marca, TRIM(v.modelo)
FROM vehiculo v
WHERE v.modelo IS NOT NULL AND TRIM(v.modelo) <> '';

-- 3) Nueva llave foránea en vehiculo -----------------------------------
ALTER TABLE vehiculo
  ADD COLUMN id_modelo INT NULL AFTER id_vehiculo;

UPDATE vehiculo v
JOIN modelo mo
  ON mo.id_marca = v.id_marca
 AND mo.nombre   = TRIM(v.modelo)
SET v.id_modelo = mo.id_modelo;

-- Verificación: debe devolver 0. Si no, revisa esos vehículos antes de seguir
-- (normalmente es un modelo vacío); el siguiente ALTER fallará mientras haya NULL.
SELECT COUNT(*) AS vehiculos_sin_modelo FROM vehiculo WHERE id_modelo IS NULL;

ALTER TABLE vehiculo
  MODIFY COLUMN id_modelo INT NOT NULL,
  ADD CONSTRAINT fk_vehiculo_modelo FOREIGN KEY (id_modelo)
    REFERENCES modelo (id_modelo) ON DELETE RESTRICT ON UPDATE CASCADE;

-- 4) Quitar las columnas que generaban la dependencia transitiva -------
ALTER TABLE vehiculo DROP FOREIGN KEY fk_vehiculo_marca;
ALTER TABLE vehiculo
  DROP COLUMN id_marca,
  DROP COLUMN modelo;

-- 5) Vista de apoyo para la aplicación ---------------------------------
CREATE OR REPLACE VIEW v_vehiculo AS
SELECT v.id_vehiculo,
       v.id_modelo,
       mo.id_marca,
       ma.nombre_marca,
       mo.nombre AS modelo,
       v.placas,
       v.numero_serie_vin,
       v.anio,
       v.color,
       v.uso,
       v.activo
FROM vehiculo v
JOIN modelo mo ON mo.id_modelo = v.id_modelo
JOIN marca  ma ON ma.id_marca  = mo.id_marca;

-- 6) Comprobación final ------------------------------------------------
SELECT ma.nombre_marca, mo.nombre AS modelo, COUNT(v.id_vehiculo) AS vehiculos
FROM modelo mo
JOIN marca ma ON ma.id_marca = mo.id_marca
LEFT JOIN vehiculo v ON v.id_modelo = mo.id_modelo
GROUP BY ma.nombre_marca, mo.nombre
ORDER BY ma.nombre_marca, mo.nombre;
