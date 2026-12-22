#!/bin/bash
# Sao lưu schema DT08_OWNER của bản dùng chung (FREEPDB1) bằng Data Pump, giữ 7 bản gần nhất,
# rồi chép bản mới ra ngoài laptop nếu có cấu hình rclone.
# Cron mỗi đêm 2:30 (crontab -e):
#   30 2 * * * /opt/dt08-db/backup.sh >> /opt/dt08-db/backups/backup.log 2>&1
set -euo pipefail
cd "$(dirname "$0")"
set -a; source .env; set +a

STAMP=$(date +%Y%m%d_%H%M)
DUMP="dt08_${STAMP}.dmp"

echo "[$(date '+%F %T')] Bat dau sao luu ${DUMP}"
docker exec dt08-oracle expdp "dt08_backup/${DT08_BACKUP_PASSWORD}@//localhost:1521/FREEPDB1" \
  schemas=DT08_OWNER directory=DT08_BACKUP_DIR dumpfile="${DUMP}" logfile="dt08_${STAMP}.log"

# File rỗng hoặc không có = lỗi; giữ nguyên các bản cũ
test -s "backups/${DUMP}" || { echo "LOI: khong co file ${DUMP}"; exit 1; }

# Giữ 7 bản gần nhất
ls -1t backups/dt08_*.dmp | tail -n +8 | xargs -r rm -f
ls -1t backups/dt08_*.log | tail -n +8 | xargs -r rm -f

if [ -n "${RCLONE_REMOTE:-}" ]; then
  rclone copy "backups/${DUMP}" "${RCLONE_REMOTE}"
  echo "Da chep len ${RCLONE_REMOTE}"
fi
echo "[$(date '+%F %T')] Xong"
