-- ==============================================================================
-- REINICIO TOTAL DESDE 0 - SOLO USUARIO admin / admin (RESTAURANTE 2026)
-- Ejecutado por clean-db.bat / clean-db.sh (opcion [2] / --total).
--
-- ATENCION: OPERACION ALTAMENTE DESTRUCTIVA.
--   - Vacia pedidos, detalle, comandas, pagos, liquidaciones y saldos.
--   - Vacia cierres de caja, auditorias, login_intentos e inventario_movimientos.
--   - Reinicia ledger_fiscal y su ancla genesis (id=1).
--   - Vacia platos, categorias, favoritos, variantes, salas, mesoneros, clientes
--     y preferencias de columnas de tablas.
--   - Elimina TODOS los usuarios y deja UNICAMENTE:
--       correo/usuario: admin
--       clave:          admin   (PBKDF2-HMAC-SHA256, 600000 iteraciones)
--       rol:            Administrador (activo=1)
--   - Limpia revocaciones JTI y PINs de mesoneros huerfanos.
--   - Asegura bootstrap_inicial_completado='1' y restaurante_control='OPERATIVO'.
--
-- Conserva:
--   - Esquema de BD y schema_migrations
--   - config (datos del comercio) y configuracion_sistema base (tasa, IVA, roles)
--
-- Nota: usa DELETE FROM (en vez de truncado DDL) para no exigir privilegio DROP.
-- ==============================================================================

SET FOREIGN_KEY_CHECKS = 0;

-- 1. Vaciar transacciones y auditorias (orden estricto hijo -> padre)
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

SET @existe_inv = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'inventario_movimientos');
SET @sql_inv = IF(@existe_inv > 0, 'DELETE FROM `inventario_movimientos`', 'SELECT 1');
PREPARE stmt_inv FROM @sql_inv;
EXECUTE stmt_inv;
DEALLOCATE PREPARE stmt_inv;

SET @existe_login = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'login_intentos');
SET @sql_login = IF(@existe_login > 0, 'DELETE FROM `login_intentos`', 'SELECT 1');
PREPARE stmt_login FROM @sql_login;
EXECUTE stmt_login;
DEALLOCATE PREPARE stmt_login;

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

-- 2. Vaciar catalogo, variantes, salas, mesoneros, clientes y preferencias UI
SET @existe_var_op = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'plato_variante_opcion');
SET @sql_var_op = IF(@existe_var_op > 0, 'DELETE FROM `plato_variante_opcion`', 'SELECT 1');
PREPARE stmt_var_op FROM @sql_var_op;
EXECUTE stmt_var_op;
DEALLOCATE PREPARE stmt_var_op;

SET @existe_var_gr = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'plato_grupo_variantes');
SET @sql_var_gr = IF(@existe_var_gr > 0, 'DELETE FROM `plato_grupo_variantes`', 'SELECT 1');
PREPARE stmt_var_gr FROM @sql_var_gr;
EXECUTE stmt_var_gr;
DEALLOCATE PREPARE stmt_var_gr;

SET @existe_pc = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'plato_categoria');
SET @sql_pc = IF(@existe_pc > 0, 'DELETE FROM `plato_categoria`', 'SELECT 1');
PREPARE stmt_pc FROM @sql_pc;
EXECUTE stmt_pc;
DEALLOCATE PREPARE stmt_pc;

SET @existe_pf = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'plato_favorito');
SET @sql_pf = IF(@existe_pf > 0, 'DELETE FROM `plato_favorito`', 'SELECT 1');
PREPARE stmt_pf FROM @sql_pf;
EXECUTE stmt_pf;
DEALLOCATE PREPARE stmt_pf;

DELETE FROM `platos`;

SET @existe_cat = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'categorias');
SET @sql_cat = IF(@existe_cat > 0, 'DELETE FROM `categorias`', 'SELECT 1');
PREPARE stmt_cat FROM @sql_cat;
EXECUTE stmt_cat;
DEALLOCATE PREPARE stmt_cat;

SET @existe_mes = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'mesoneros');
SET @sql_mes = IF(@existe_mes > 0, 'DELETE FROM `mesoneros`', 'SELECT 1');
PREPARE stmt_mes FROM @sql_mes;
EXECUTE stmt_mes;
DEALLOCATE PREPARE stmt_mes;

DELETE FROM `clientes`;
DELETE FROM `salas`;

SET @existe_pref = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'preferencias_tabla');
SET @sql_pref = IF(@existe_pref > 0, 'DELETE FROM `preferencias_tabla`', 'SELECT 1');
PREPARE stmt_pref FROM @sql_pref;
EXECUTE stmt_pref;
DEALLOCATE PREPARE stmt_pref;

-- 3. Dejar UNICAMENTE el usuario admin / admin (cumple chk_usuarios_nombre_formato)
DELETE FROM `usuarios`;
ALTER TABLE `usuarios` AUTO_INCREMENT = 1;
INSERT INTO `usuarios` (`id`, `nombre`, `correo`, `pass`, `rol`, `activo`)
VALUES (1, 'Administrador', 'admin', 'pbkdf2-sha256$600000$fqcEvQzE/wqqJ9J6SsCh9w$3TMYaRKYYvAo86sKCx/cgQ7h8IUdX4olw8FugGH+eY8', 'Administrador', 1);
ALTER TABLE `usuarios` AUTO_INCREMENT = 2;

-- 4. Limpiar cortes JTI, PINs de mesoneros y vínculos operativos de mesas unidas; habilitar acceso directo admin/admin
SET @existe_cfg = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'configuracion_sistema');
SET @sql_cfg_del = IF(@existe_cfg > 0, 'DELETE FROM `configuracion_sistema` WHERE `clave` LIKE ''seguridad.revocacion.%'' OR `clave` LIKE ''seguridad.mesonero.pin.%'' OR `clave` LIKE ''mesa.unida.%'' OR `clave` LIKE ''pedido.mesas_unidas.%'' OR `clave` LIKE ''pedido.alias.%'' OR `clave` LIKE ''pedido.prefactura.%'' OR `clave` LIKE ''mesa.por_limpiar.%'' OR `clave` LIKE ''lock.cobro.pedido.%''', 'SELECT 1');
PREPARE stmt_cfg_del FROM @sql_cfg_del;
EXECUTE stmt_cfg_del;
DEALLOCATE PREPARE stmt_cfg_del;

SET @sql_cfg_boot = IF(@existe_cfg > 0, 'INSERT INTO `configuracion_sistema` (`clave`, `valor`, `descripcion`) VALUES (''bootstrap_inicial_completado'', ''1'', ''Indica si se ha completado el asistente de bootstrap inicial'') ON DUPLICATE KEY UPDATE `valor` = ''1''', 'SELECT 1');
PREPARE stmt_cfg_boot FROM @sql_cfg_boot;
EXECUTE stmt_cfg_boot;
DEALLOCATE PREPARE stmt_cfg_boot;

-- 5. Reiniciar contadores AUTO_INCREMENT a 1 en tablas vaciadas
ALTER TABLE `pedidos` AUTO_INCREMENT = 1;
ALTER TABLE `detalle_pedidos` AUTO_INCREMENT = 1;
ALTER TABLE `platos` AUTO_INCREMENT = 1;
ALTER TABLE `clientes` AUTO_INCREMENT = 1;
ALTER TABLE `salas` AUTO_INCREMENT = 1;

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

SET @sql_ai_cat = IF(@existe_cat > 0, 'ALTER TABLE `categorias` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_cat FROM @sql_ai_cat;
EXECUTE stmt_ai_cat;
DEALLOCATE PREPARE stmt_ai_cat;

SET @sql_ai_mes = IF(@existe_mes > 0, 'ALTER TABLE `mesoneros` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_mes FROM @sql_ai_mes;
EXECUTE stmt_ai_mes;
DEALLOCATE PREPARE stmt_ai_mes;

SET @sql_ai_vgr = IF(@existe_var_gr > 0, 'ALTER TABLE `plato_grupo_variantes` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_vgr FROM @sql_ai_vgr;
EXECUTE stmt_ai_vgr;
DEALLOCATE PREPARE stmt_ai_vgr;

SET @sql_ai_vop = IF(@existe_var_op > 0, 'ALTER TABLE `plato_variante_opcion` AUTO_INCREMENT = 1', 'SELECT 1');
PREPARE stmt_ai_vop FROM @sql_ai_vop;
EXECUTE stmt_ai_vop;
DEALLOCATE PREPARE stmt_ai_vop;

-- 6. Asegurar estado operativo del sistema
SET @existe_ctrl = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'restaurante_control');
SET @sql_ctrl = IF(@existe_ctrl > 0, 'UPDATE `restaurante_control` SET `estado` = ''OPERATIVO'', `operacion_id` = NULL WHERE `id` = 1', 'SELECT 1');
PREPARE stmt_ctrl FROM @sql_ctrl;
EXECUTE stmt_ctrl;
DEALLOCATE PREPARE stmt_ctrl;

SET FOREIGN_KEY_CHECKS = 1;
