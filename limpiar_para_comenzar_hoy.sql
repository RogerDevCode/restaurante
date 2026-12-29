-- ==============================================================================
-- LIMPIEZA DE TRANSACCIONES E HISTORIAL PARA COMENZAR DESDE 0 (RESTAURANTE 2026)
-- Ejecutado por clean-db.bat (Windows), clean-db.sh (Linux/Unix) y RestauranteLauncher.
--
-- Conserva intactos:
--   - Platos con precios, impuestos, stock actual y categorias
--   - Salas y mesas (quedan 100% libres)
--   - Categorias y favoritos del catalogo
--   - Grupos y opciones de variantes por plato (v24)
--   - Mesoneros activos
--   - Clientes registrados (incluyendo Consumidor Final)
--   - Usuarios, roles, accesos y preferencias de columnas de tablas
--   - Configuracion fiscal, tasa de cambio, datos del comercio y schema_migrations
--
-- Vacia (en orden estricto hijo -> padre) y reinicia AUTO_INCREMENT a 1:
--   - Comandas y marchas de cocina (comandas_marchas_detalle, comandas_marchas)
--   - Pedidos y detalle de pedidos
--   - Movimientos de saldo, pagos y liquidaciones de pedidos
--   - Cierres de caja diarios (Corte X y Z)
--   - Auditoria de pedidos y cambios de precio
--   - Movimientos de inventario (inventario_movimientos)
--   - Intentos fallidos de login (login_intentos)
--   - Ledger fiscal (reinicia el ancla genesis id=1)
--
-- Nota: usa DELETE FROM (en vez de truncado DDL) para no exigir privilegio DROP.
-- ==============================================================================

SET FOREIGN_KEY_CHECKS = 0;

-- 1. Vaciar pedidos, comandas, cobros y liquidaciones (orden hijo -> padre)
SET @existe_cmd = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'comandas_marchas_detalle');
SET @sql_cmd = IF(@existe_cmd > 0, 'DELETE FROM `comandas_marchas_detalle`', 'SELECT 1');
PREPARE stmt_cmd FROM @sql_cmd;
EXECUTE stmt_cmd;
DEALLOCATE PREPARE stmt_cmd;

SET @existe_cm = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'comandas_marchas');
SET @sql_cm = IF(@existe_cm > 0, 'DELETE FROM `comandas_marchas`', 'SELECT 1');
PREPARE stmt_cm FROM @sql_cm;
EXECUTE stmt_cm;
DEALLOCATE PREPARE stmt_cm;

DELETE FROM `detalle_pedidos`;

SET @existe_saldos = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'pedido_saldos_movimientos');
SET @sql_saldos = IF(@existe_saldos > 0, 'DELETE FROM `pedido_saldos_movimientos`', 'SELECT 1');
PREPARE stmt_saldos FROM @sql_saldos;
EXECUTE stmt_saldos;
DEALLOCATE PREPARE stmt_saldos;

SET @existe_pagos = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'pedido_pagos');
SET @sql_pagos = IF(@existe_pagos > 0, 'DELETE FROM `pedido_pagos`', 'SELECT 1');
PREPARE stmt_pagos FROM @sql_pagos;
EXECUTE stmt_pagos;
DEALLOCATE PREPARE stmt_pagos;

SET @existe_liq = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'pedido_liquidaciones');
SET @sql_liq = IF(@existe_liq > 0, 'DELETE FROM `pedido_liquidaciones`', 'SELECT 1');
PREPARE stmt_liq FROM @sql_liq;
EXECUTE stmt_liq;
DEALLOCATE PREPARE stmt_liq;

DELETE FROM `pedidos`;

-- 2. Vaciar cierres, auditorias e intentos de acceso (se preserva preferencias_tabla)
SET @existe_cierres = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'cierres_caja');
SET @sql_cierres = IF(@existe_cierres > 0, 'DELETE FROM `cierres_caja`', 'SELECT 1');
PREPARE stmt_cierres FROM @sql_cierres;
EXECUTE stmt_cierres;
DEALLOCATE PREPARE stmt_cierres;

SET @existe_aud_ped = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'auditoria_pedidos');
SET @sql_aud_ped = IF(@existe_aud_ped > 0, 'DELETE FROM `auditoria_pedidos`', 'SELECT 1');
PREPARE stmt_aud_ped FROM @sql_aud_ped;
EXECUTE stmt_aud_ped;
DEALLOCATE PREPARE stmt_aud_ped;

SET @existe_aud_pre = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'auditoria_cambios_precio');
SET @sql_aud_pre = IF(@existe_aud_pre > 0, 'DELETE FROM `auditoria_cambios_precio`', 'SELECT 1');
PREPARE stmt_aud_pre FROM @sql_aud_pre;
EXECUTE stmt_aud_pre;
DEALLOCATE PREPARE stmt_aud_pre;

SET @existe_login = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'login_intentos');
SET @sql_login = IF(@existe_login > 0, 'DELETE FROM `login_intentos`', 'SELECT 1');
PREPARE stmt_login FROM @sql_login;
EXECUTE stmt_login;
DEALLOCATE PREPARE stmt_login;

-- 3. Vaciar movimientos de inventario y reiniciar ledger fiscal (si existen)
SET @existe_inv = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'inventario_movimientos');
SET @sql_inv = IF(@existe_inv > 0, 'DELETE FROM `inventario_movimientos`', 'SELECT 1');
PREPARE stmt_inv FROM @sql_inv;
EXECUTE stmt_inv;
DEALLOCATE PREPARE stmt_inv;

SET @existe_ledger = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'ledger_fiscal');
SET @sql_ledger = IF(@existe_ledger > 0, 'DELETE FROM `ledger_fiscal`', 'SELECT 1');
PREPARE stmt_ledger FROM @sql_ledger;
EXECUTE stmt_ledger;
DEALLOCATE PREPARE stmt_ledger;

SET @existe_ancla = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'ledger_fiscal_ancla');
SET @sql_ancla = IF(@existe_ancla > 0, 'DELETE FROM `ledger_fiscal_ancla`', 'SELECT 1');
PREPARE stmt_ancla FROM @sql_ancla;
EXECUTE stmt_ancla;
DEALLOCATE PREPARE stmt_ancla;

SET @sql_ancla_seed = IF(@existe_ancla > 0, 'INSERT INTO `ledger_fiscal_ancla` (`id`, `secuencia`, `hash_actual`) VALUES (1, 0, ''0000000000000000000000000000000000000000000000000000000000000000'')', 'SELECT 1');
PREPARE stmt_ancla_seed FROM @sql_ancla_seed;
EXECUTE stmt_ancla_seed;
DEALLOCATE PREPARE stmt_ancla_seed;

-- 4. Reiniciar contadores AUTO_INCREMENT a 1 en tablas vaciadas
ALTER TABLE `pedidos` AUTO_INCREMENT = 1;
ALTER TABLE `detalle_pedidos` AUTO_INCREMENT = 1;

SET @sql_ai_cm = IF(@existe_cm > 0, 'ALTER TABLE `comandas_marchas` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_cm FROM @sql_ai_cm;
EXECUTE stmt_ai_cm;
DEALLOCATE PREPARE stmt_ai_cm;

SET @sql_ai_cmd = IF(@existe_cmd > 0, 'ALTER TABLE `comandas_marchas_detalle` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_cmd FROM @sql_ai_cmd;
EXECUTE stmt_ai_cmd;
DEALLOCATE PREPARE stmt_ai_cmd;

SET @sql_ai_liq = IF(@existe_liq > 0, 'ALTER TABLE `pedido_liquidaciones` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_liq FROM @sql_ai_liq;
EXECUTE stmt_ai_liq;
DEALLOCATE PREPARE stmt_ai_liq;

SET @sql_ai_saldos = IF(@existe_saldos > 0, 'ALTER TABLE `pedido_saldos_movimientos` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_saldos FROM @sql_ai_saldos;
EXECUTE stmt_ai_saldos;
DEALLOCATE PREPARE stmt_ai_saldos;

SET @sql_ai_pagos = IF(@existe_pagos > 0, 'ALTER TABLE `pedido_pagos` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_pagos FROM @sql_ai_pagos;
EXECUTE stmt_ai_pagos;
DEALLOCATE PREPARE stmt_ai_pagos;

SET @sql_ai_cierres = IF(@existe_cierres > 0, 'ALTER TABLE `cierres_caja` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_cierres FROM @sql_ai_cierres;
EXECUTE stmt_ai_cierres;
DEALLOCATE PREPARE stmt_ai_cierres;

SET @sql_ai_aud_ped = IF(@existe_aud_ped > 0, 'ALTER TABLE `auditoria_pedidos` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_aud_ped FROM @sql_ai_aud_ped;
EXECUTE stmt_ai_aud_ped;
DEALLOCATE PREPARE stmt_ai_aud_ped;

SET @sql_ai_aud_pre = IF(@existe_aud_pre > 0, 'ALTER TABLE `auditoria_cambios_precio` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_aud_pre FROM @sql_ai_aud_pre;
EXECUTE stmt_ai_aud_pre;
DEALLOCATE PREPARE stmt_ai_aud_pre;

SET @sql_ai_inv = IF(@existe_inv > 0, 'ALTER TABLE `inventario_movimientos` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_inv FROM @sql_ai_inv;
EXECUTE stmt_ai_inv;
DEALLOCATE PREPARE stmt_ai_inv;

-- 5. Actualizar fecha de catalogo de platos activos al dia de hoy
UPDATE `platos` SET `fecha` = CURRENT_DATE() WHERE `activo` = 1;

-- 6. Asegurar estado operativo del sistema (limpia lock de mantenimiento y vínculos de mesas unidas huérfanos)
SET @existe_cfg = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'configuracion_sistema');
SET @sql_cfg_mesas = IF(@existe_cfg > 0, 'DELETE FROM `configuracion_sistema` WHERE `clave` LIKE ''mesa.unida.%'' OR `clave` LIKE ''pedido.mesas_unidas.%'' OR `clave` LIKE ''pedido.alias.%'' OR `clave` LIKE ''pedido.prefactura.%'' OR `clave` LIKE ''mesa.por_limpiar.%'' OR `clave` LIKE ''lock.cobro.pedido.%''', 'SELECT 1');
PREPARE stmt_cfg_mesas FROM @sql_cfg_mesas;
EXECUTE stmt_cfg_mesas;
DEALLOCATE PREPARE stmt_cfg_mesas;

SET @existe_ctrl = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'restaurante_control');
SET @sql_ctrl = IF(@existe_ctrl > 0, 'UPDATE `restaurante_control` SET `estado` = ''OPERATIVO'', `operacion_id` = NULL WHERE `id` = 1', 'SELECT 1');
PREPARE stmt_ctrl FROM @sql_ctrl;
EXECUTE stmt_ctrl;
DEALLOCATE PREPARE stmt_ctrl;

SET FOREIGN_KEY_CHECKS = 1;
