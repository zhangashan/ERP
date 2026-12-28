#!/usr/bin/env bash
# ============================================================================
# Smart ERP - MySQL 8 / MariaDB 一键初始化与重置脚本
# 用法:
#   bash scripts/init-mysql.sh          # 幂等初始化数据库、建表并导入种子数据
#   bash scripts/init-mysql.sh --reset  # 清空重建 smart_erp 数据库并重新导入
# ============================================================================
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env"

if [[ -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck disable=SC1090
  source "${ENV_FILE}"
  set +a
fi

DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
DB_NAME="${DB_NAME:-smart_erp}"
DB_USER="${DB_USER:-smart_erp_user}"
DB_PASSWORD="${DB_PASSWORD:-SmartErp@2026}"

RESET_MODE=0
if [[ "${1:-}" == "--reset" ]]; then
  RESET_MODE=1
fi

# Ensure local MariaDB/MySQL service is running if available
if command -v service >/dev/null 2>&1; then
  if service mariadb status >/dev/null 2>&1 || sudo service mariadb start >/dev/null 2>&1; then
    echo "[OK] 本地 MariaDB 服务运行中"
  elif service mysql status >/dev/null 2>&1 || sudo service mysql start >/dev/null 2>&1; then
    echo "[OK] 本地 MySQL 服务运行中"
  fi
fi

if [[ "${RESET_MODE}" -eq 1 ]]; then
  echo "[WARN] 重置模式：删除并重建数据库 ${DB_NAME}..."
  mysql -h "${DB_HOST}" -P "${DB_PORT}" -u "${DB_USER}" -p"${DB_PASSWORD}" -e "DROP DATABASE IF EXISTS \`${DB_NAME}\`; CREATE DATABASE \`${DB_NAME}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
else
  mysql -h "${DB_HOST}" -P "${DB_PORT}" -u "${DB_USER}" -p"${DB_PASSWORD}" -e "CREATE DATABASE IF NOT EXISTS \`${DB_NAME}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
fi

echo "[STEP 1/2] 执行标准 MySQL 8 DDL: database/schema.mysql.sql"
mysql -h "${DB_HOST}" -P "${DB_PORT}" -u "${DB_USER}" -p"${DB_PASSWORD}" "${DB_NAME}" < "${ROOT_DIR}/database/schema.mysql.sql"

echo "[STEP 2/2] 导入幂等种子数据: database/seed.sql"
mysql -h "${DB_HOST}" -P "${DB_PORT}" -u "${DB_USER}" -p"${DB_PASSWORD}" "${DB_NAME}" < "${ROOT_DIR}/database/seed.sql"

echo "[VERIFY] 核心表统计："
mysql -h "${DB_HOST}" -P "${DB_PORT}" -u "${DB_USER}" -p"${DB_PASSWORD}" "${DB_NAME}" -e "
SELECT 'sys_roles' AS table_name, COUNT(*) AS row_count FROM sys_roles
UNION ALL SELECT 'sys_menus', COUNT(*) FROM sys_menus
UNION ALL SELECT 'sys_role_menus', COUNT(*) FROM sys_role_menus
UNION ALL SELECT 'sys_users', COUNT(*) FROM sys_users
UNION ALL SELECT 'warehouses', COUNT(*) FROM warehouses
UNION ALL SELECT 'products', COUNT(*) FROM products
UNION ALL SELECT 'product_boms', COUNT(*) FROM product_boms
UNION ALL SELECT 'inventories', COUNT(*) FROM inventories
UNION ALL SELECT 'inventory_logs', COUNT(*) FROM inventory_logs
UNION ALL SELECT 'purchase_orders', COUNT(*) FROM purchase_orders
UNION ALL SELECT 'assembly_orders', COUNT(*) FROM assembly_orders
UNION ALL SELECT 'sales_orders', COUNT(*) FROM sales_orders
UNION ALL SELECT 'system_settings', COUNT(*) FROM system_settings;
"
echo "[DONE] Smart ERP 数据库初始化完成！"
