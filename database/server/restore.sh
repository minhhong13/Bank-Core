#!/bin/bash
# Phục hồi bản dùng chung từ một file sao lưu (UC20).
#   ./restore.sh dt08_20261208_0230.dmp          -> bước 1: nạp vào schema tạm DT08_RESTORE để kiểm tra
#   ./restore.sh dt08_20261208_0230.dmp --apply  -> bước 2: thay DT08_OWNER bằng bản sao lưu
# Trước bước 2: báo nhóm và dừng backend của TV3. Sau bước 2: chạy UC15 đối soát.
set -euo pipefail
cd "$(dirname "$0")"
set -a; source .env; set +a

DUMP="${1:?Cach dung: ./restore.sh <file.dmp> [--apply]}"
[ -f "backups/${DUMP}" ] || { echo "Khong thay backups/${DUMP}"; exit 1; }
CONN="dt08_backup/${DT08_BACKUP_PASSWORD}@//localhost:1521/FREEPDB1"

sys_sql() {
  { echo "alter session set container = FREEPDB1;"; cat; } \
    | docker exec -i dt08-oracle sqlplus -s / as sysdba
}

if [ "${2:-}" = "--apply" ]; then
  read -r -p "Se XOA schema DT08_OWNER hien tai va nap lai tu ${DUMP}. Go 'dong y' de tiep tuc: " ok
  [ "$ok" = "dong y" ] || { echo "Da huy"; exit 1; }
  sys_sql <<SQL
drop user dt08_owner cascade;
SQL
  docker exec dt08-oracle impdp "$CONN" schemas=DT08_OWNER directory=DT08_BACKUP_DIR \
    dumpfile="${DUMP}" logfile="restore_$(date +%Y%m%d_%H%M).log"
  echo "Xong. Chay UC15 doi soat truoc khi bat lai backend."
else
  sys_sql <<SQL
begin execute immediate 'drop user dt08_restore cascade'; exception when others then null; end;
/
SQL
  docker exec dt08-oracle impdp "$CONN" schemas=DT08_OWNER remap_schema=DT08_OWNER:DT08_RESTORE \
    directory=DT08_BACKUP_DIR dumpfile="${DUMP}" logfile="check_$(date +%Y%m%d_%H%M).log"
  echo "Da nap vao DT08_RESTORE. Kiem tra so ban ghi, so du; dung roi thi chay lai voi --apply."
fi
