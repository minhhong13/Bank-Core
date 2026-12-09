# database/ – CSDL của DT08 (TV1)

Mọi thay đổi bảng đi qua Liquibase. Làm trên **máy Windows**, kết nối tới Oracle trên laptop qua Tailscale.

## Cài đặt một lần trên Windows

1. **Java 17 trở lên**: mở PowerShell, chạy `java -version`. Chưa có thì cài Eclipse Temurin 17 hoặc 21 (adoptium.net).
2. **Liquibase**: tải bản ZIP cho Windows ở trang tải của Liquibase, giải nén vào `C:\liquibase`, thêm `C:\liquibase` vào biến môi trường PATH. Mở PowerShell mới, chạy `liquibase --version`.
3. **Tailscale** trên máy Windows, đăng nhập cùng tài khoản với laptop. Thử: `Test-NetConnection 100.x.y.z -Port 1521` phải ra `TcpTestSucceeded : True`.
4. Trong thư mục `database/`: chép `liquibase.properties.example` thành `liquibase.properties`, điền địa chỉ Tailscale và mật khẩu `DT08_DEV_OWNER_PASSWORD`.

Nếu Liquibase báo không tìm thấy driver Oracle: tải `ojdbc11.jar` (Maven Central, nhóm `com.oracle.database.jdbc`) và đặt vào `C:\liquibase\lib`.

## Chạy

```powershell
cd <repo>\database
liquibase status            # liệt kê changeset chưa chạy
liquibase update            # chạy chúng vào DT08DEV
liquibase rollback-count 1  # thử hoàn tác changeset cuối, rồi update lại
```

Mỗi changeset phải hoàn tác được: chạy `update` → `rollback-count 1` → `update` mà không lỗi mới tính là xong.

Kiểm tra bằng SQL Developer hoặc sqlplus (`DT08_OWNER` @ `100.x.y.z:1521/DT08DEV`):

```sql
SELECT table_name FROM user_tables ORDER BY 1;
SELECT constraint_name, constraint_type FROM user_constraints WHERE table_name = 'CHI_NHANH';
SELECT * FROM loai_tai_khoan;
```

## Quy tắc

- Mỗi changeset một thay đổi, một file `YYYYMMDD-NN-mo-ta.sql`, id `tv1:YYYYMMDD-NN-mo-ta`, luôn có `--rollback`.
- Thêm file vào **cuối** `db.changelog-master.yaml`, bảng cha trước bảng con.
- **Không sửa** file đã chạy trên FREEPDB1; muốn đổi thì viết changeset mới.
- Thử trên DT08DEV trước. Chạy vào FREEPDB1 chỉ từ nhánh `main` đã gộp, và báo nhóm.
- Đặt tên theo database-conventions.md: `PK_`, `FK_`, `CK_`, `UQ_`, `IDX_` + tên bảng.

## Thứ tự các bảng còn lại (theo khóa ngoại)

Đã có: CHI_NHANH, VAI_TRO, LOAI_TAI_KHOAN, BIEU_LAI_SUAT và dữ liệu danh mục.

| # | Bảng | Phụ thuộc | Phụ lục |
|---|---|---|---|
| 06 | KHACH_HANG | CHI_NHANH | A.2 |
| 07 | NHAN_VIEN | CHI_NHANH | A.3 |
| 08 | NGUOI_DUNG | VAI_TRO, KHACH_HANG, NHAN_VIEN | A.5 |
| 09 | LICH_SU_DANG_NHAP | NGUOI_DUNG | A.6 |
| 10 | TAI_KHOAN | KHACH_HANG, LOAI_TAI_KHOAN, CHI_NHANH | A.8 |
| 11 | TIET_KIEM | TAI_KHOAN, BIEU_LAI_SUAT | A.9 |
| 12 | GIAO_DICH | NGUOI_DUNG, CHI_NHANH, chính nó | A.10 |
| 13 | BUT_TOAN | GIAO_DICH, TAI_KHOAN | A.11 |
| 14 | PHONG_TOA | TAI_KHOAN, NGUOI_DUNG | A.12 |
| 15 | SO_DU_CUOI_NGAY | TAI_KHOAN | A.13 |
| 16 | LAN_CHOT_SO | NGUOI_DUNG | A.16 |
| 17 | YEU_CAU | NGUOI_DUNG | A.17 |
| 18 | NHAT_KY_KIEM_TOAN | (không có khóa ngoại) | A.14 |

Sau 17 bảng mới đến trigger, view, package và GRANT cho `DT08_APP`, `DT08_READ`. Trigger và package cần thêm `splitStatements:false endDelimiter:/` trên dòng `--changeset`.
