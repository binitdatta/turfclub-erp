#!/usr/bin/env bash
# Installs the Turf Club ERP schema (sql/01..22) into a local MySQL 8 instance.
# Usage:  ./install-db.sh            -> apply scripts (fresh instance expected)
#         ./install-db.sh --reset    -> DROP all Turf Club databases first, then apply
# Env:    MYSQL_HOST (localhost) MYSQL_PORT (3306) MYSQL_USER (root) MYSQL_PWD (localroot)
set -euo pipefail
cd "$(dirname "$0")"

MYSQL_HOST="${MYSQL_HOST:-localhost}"
MYSQL_PORT="${MYSQL_PORT:-3306}"
MYSQL_USER="${MYSQL_USER:-root}"
export MYSQL_PWD="${MYSQL_PWD:-localroot}"
MYSQL=(mysql --host="$MYSQL_HOST" --port="$MYSQL_PORT" --user="$MYSQL_USER" --default-character-set=utf8mb4)

DBS="audit_compliance integration reference_data treasury financial_ar financial_ap financial_gl procurement inventory hospitality membership prizes_settlement wagering racing_operations racing_participants horse_registry identity_security enterprise_core"

if [[ "${1:-}" == "--reset" ]]; then
  echo "Dropping Turf Club databases..."
  for db in $DBS; do "${MYSQL[@]}" -e "SET FOREIGN_KEY_CHECKS=0; DROP DATABASE IF EXISTS \`$db\`;"; done
fi

for file in sql/[0-9][0-9]_*.sql; do
  echo "Applying $file"
  "${MYSQL[@]}" < "$file"
done

echo "Done. Table count:"
"${MYSQL[@]}" -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema IN ('$(echo $DBS | sed "s/ /','/g")') AND table_type='BASE TABLE';"
