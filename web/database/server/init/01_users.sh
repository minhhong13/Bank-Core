#!/bin/bash
# Tạo tài khoản CSDL cho DT08. Image gvenzl chạy file này MỘT LẦN, khi CSDL được tạo lần đầu
# (volume oracle-data còn trống). Muốn chạy lại thì phải xóa volume – mất toàn bộ dữ liệu.
#
# Quyền trên bảng, package (GRANT SELECT/EXECUTE cho DT08_APP, DT08_READ) KHÔNG đặt ở đây:
# bảng chưa tồn tại lúc này. Các GRANT đó nằm trong changeset Liquibase của TV1 (mục 3.5 báo cáo).
set -euo pipefail

run_sql() {   # $1 = tên PDB, phần còn lại đọc từ stdin
  { echo "whenever sqlerror exit failure"; echo "alter session set container = $1;"; cat; } \
    | sqlplus -s / as sysdba
}

create_owner_and_app() {   # $1 PDB, $2 mật khẩu owner, $3 mật khẩu app
  run_sql "$1" <<SQL
-- Chủ sở hữu bảng, package; Liquibase kết nối bằng tài khoản này
create user dt08_owner identified by "$2";
grant create session, create table, create view, create procedure, create trigger,
      create sequence, create type, create synonym, unlimited tablespace to dt08_owner;
grant create any context, drop any context to dt08_owner;   -- CTX_NGAN_HANG (BR27)
grant create role to dt08_owner;                             -- 3 vai trò CSDL (changeset 37)
grant execute on sys.dbms_lock to dt08_owner;                -- khóa EOD (BR22)

-- Tài khoản backend dùng; chỉ được cấp thêm quyền qua Liquibase
create user dt08_app identified by "$3";
grant create session to dt08_app;
SQL
}

create_owner_and_app FREEPDB1 "$DT08_INT_OWNER_PASSWORD" "$DT08_INT_APP_PASSWORD"
create_owner_and_app DT08DEV  "$DT08_DEV_OWNER_PASSWORD" "$DT08_DEV_APP_PASSWORD"

# Tài khoản chỉ đọc cho TV2 có ở cả hai PDB, để changeset GRANT chạy được trên DT08DEV như trên FREEPDB1
for pdb in FREEPDB1 DT08DEV; do
run_sql "$pdb" <<SQL
create user dt08_read identified by "$DT08_INT_READ_PASSWORD";
grant create session to dt08_read;
SQL
done

# Chỉ bản dùng chung mới có tài khoản sao lưu
run_sql FREEPDB1 <<SQL
create user dt08_backup identified by "$DT08_BACKUP_PASSWORD";
grant create session, datapump_exp_full_database, datapump_imp_full_database to dt08_backup;
create or replace directory dt08_backup_dir as '/opt/oracle/backup';
grant read, write on directory dt08_backup_dir to dt08_backup;
SQL

echo "DT08: da tao tai khoan cho FREEPDB1 va DT08DEV"
