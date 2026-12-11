-- ==============================================================================
-- LIMPIEZA DE TRANSACCIONES E HISTORIAL PARA COMENZAR HOY (RESTAURANTE 2026)
-- Conserva intactos:
--   - 87 Platos reales con precios, impuestos y categorias
--   - Salas y mesas (quedan 100% libres)
--   - Categorias del catalogo
--   - Mesoneros activos
--   - Clientes registrados (incluyendo Consumidor Final)
--   - Usuarios y accesos
--   - Grupos y opciones de variantes por plato (catalogo, v24)
--   - Configuracion fiscal, tasa de cambio y datos del comercio
--
-- Vacia y reinicia a 1:
--   - Pedidos y detalles de pedido
--   - Pagos, liquidaciones y saldos de pedidos
--   - Cierres de caja diarios (Corte X y Z)
--   - Historial de auditoria de pedidos y precios
--   - Intentos fallidos de login
-- ==============================================================================

SET FOREIGN_KEY_CHECKS = 0;

-- 1. Vaciar pedidos y consumo
TRUNCATE TABLE `comandas_marchas_detalle`;
TRUNCATE TABLE `comandas_marchas`;
TRUNCATE TABLE `detalle_pedidos`;
TRUNCATE TABLE `pedido_pagos`;
TRUNCATE TABLE `pedido_liquidaciones`;
TRUNCATE TABLE `pedido_saldos_movimientos`;
TRUNCATE TABLE `pedidos`;

-- 2. Vaciar historial contable, auditorias y preferencias
TRUNCATE TABLE `cierres_caja`;
TRUNCATE TABLE `auditoria_pedidos`;
TRUNCATE TABLE `auditoria_cambios_precio`;
TRUNCATE TABLE `login_intentos`;
TRUNCATE TABLE `preferencias_tabla`;

-- 2b. Vaciar ledger fiscal e inventario_movimientos si existen
SET @existe_inv = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'inventario_movimientos');
SET @sql_inv = IF(@existe_inv > 0, 'TRUNCATE TABLE `inventario_movimientos`', 'SELECT 1');
PREPARE stmt_inv FROM @sql_inv;
EXECUTE stmt_inv;
DEALLOCATE PREPARE stmt_inv;

SET @existe_ledger = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'ledger_fiscal');
SET @sql_ledger = IF(@existe_ledger > 0, 'TRUNCATE TABLE `ledger_fiscal`', 'SELECT 1');
PREPARE stmt_ledger FROM @sql_ledger;
EXECUTE stmt_ledger;
DEALLOCATE PREPARE stmt_ledger;

SET @existe_ancla = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'ledger_fiscal_ancla');
SET @sql_ancla = IF(@existe_ancla > 0, 'DELETE FROM `ledger_fiscal_ancla`', 'SELECT 1');
PREPARE stmt_ancla FROM @sql_ancla;
EXECUTE stmt_ancla;
DEALLOCATE PREPARE stmt_ancla;

-- 3. Reiniciar contadores AUTO_INCREMENT a 1
ALTER TABLE `pedidos` AUTO_INCREMENT = 1;
ALTER TABLE `detalle_pedidos` AUTO_INCREMENT = 1;
ALTER TABLE `comandas_marchas` AUTO_INCREMENT = 1;
ALTER TABLE `comandas_marchas_detalle` AUTO_INCREMENT = 1;
ALTER TABLE `pedido_liquidaciones` AUTO_INCREMENT = 1;
ALTER TABLE `pedido_saldos_movimientos` AUTO_INCREMENT = 1;
ALTER TABLE `pedido_pagos` AUTO_INCREMENT = 1;
ALTER TABLE `cierres_caja` AUTO_INCREMENT = 1;

-- 4. Actualizar fecha de catalogo de platos al dia de hoy
UPDATE `platos` SET `fecha` = CURRENT_DATE() WHERE `activo` = 1;

-- 5. Asegurar estado operativo del sistema
UPDATE `restaurante_control` SET `estado` = 'OPERATIVO' WHERE `id` = 1;

SET FOREIGN_KEY_CHECKS = 1;
