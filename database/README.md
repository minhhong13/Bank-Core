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
liquibase rollback-count --count=1  # thử hoàn tác changeset cuối, rồi update lại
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
- Dòng `--comment:` giữ ngắn, dưới khoảng 150 ký tự: Liquibase lưu nó vào cột 255 byte, mà chữ có dấu chiếm 2–3 byte. Giải thích dài viết thành các dòng `--` bên dưới.
- Thêm file vào **cuối** `db.changelog-master.yaml`, bảng cha trước bảng con.
- **Không sửa** file đã chạy trên FREEPDB1; muốn đổi thì viết changeset mới.
- Thử trên DT08DEV trước. Chạy vào FREEPDB1 chỉ từ nhánh `main` đã gộp, và báo nhóm.
- Đặt tên theo database-conventions.md: `PK_`, `FK_`, `CK_`, `UQ_`, `IDX_` + tên bảng.

## Các changeset đã có

| # | Nội dung | Theo báo cáo |
|---|---|---|
| 01–04 | CHI_NHANH, VAI_TRO, LOAI_TAI_KHOAN, BIEU_LAI_SUAT | A.1, A.4, A.7, A.15 |
| 05 | Dữ liệu danh mục: 4 vai trò, 3 loại tài khoản, biểu lãi suất | |
| 06 | Quyền trên 4 bảng danh mục | mục 3.5 |
| 07–09 | KHACH_HANG, NHAN_VIEN, NGUOI_DUNG | A.2, A.3, A.5 |
| 10 | LICH_SU_DANG_NHAP | A.6 |
| 11–12 | TAI_KHOAN, TIET_KIEM | A.8, A.9 |
| 13–14 | GIAO_DICH, BUT_TOAN | A.10, A.11 |
| 15–17 | PHONG_TOA, SO_DU_CUOI_NGAY, LAN_CHOT_SO | A.12, A.13, A.16 |
| 18–19 | YEU_CAU, NHAT_KY_KIEM_TOAN | A.17, A.14 |
| 20 | Quyền trên 13 bảng mới | mục 3.5 |

Đủ 17 bảng. Hai chỉ mục duy nhất theo hàm đã có cùng bảng vì là quy tắc nghiệp vụ: một tài khoản nội bộ mỗi mục đích mỗi chi nhánh (BR20), một phong tỏa đang mở mỗi tài khoản (BR21).

## Việc tiếp theo

1. **Trigger** (mục 3.6): bút toán bất biến, cân Nợ – Có, ghi nhật ký kiểm toán, vai trò khớp loại người dùng, cây chi nhánh không có chu trình, chặn sửa `ngay_dao_han`.
2. **View**: V_SAO_KE, V_TAI_KHOAN_CONG_KHAI, V_TONG_HOP_NGAY.
3. **Package**: context CTX_NGAN_HANG, chữ ký (`.pks`) trước để backend gọi thử, thân thật sau; cấp EXECUTE cho `DT08_APP`.
4. **Dữ liệu demo**: ≥ 10.000 giao dịch, ≥ 100.000 bút toán.
5. **Chỉ mục hiệu năng**: BUT_TOAN (tk_id, gd_id), TAI_KHOAN (kh_id, trang_thai, so_tai_khoan, so_du), chỉ mục hàm cho tài khoản đang hoạt động, GIAO_DICH (ngay_hach_toan, loai_gd), NHAT_KY_KIEM_TOAN (ten_bang, thoi_gian). Chụp EXPLAIN PLAN trước, tạo chỉ mục, chụp lại.

Trigger và package cần thêm `splitStatements:false endDelimiter:/` trên dòng `--changeset`.
