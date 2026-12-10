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

- Mỗi changeset một thay đổi, một file `YYYYMMDD-NN-mo-ta.sql`, id `tv1:YYYYMMDD-NN-mo-ta`, luôn có `--rollback`. Riêng package dùng file `YYYYMMDD-NN-mo-ta.yaml` trỏ tới mã nguồn trong `database/package/` (xem mục Package).
- Dòng `--comment:` giữ ngắn, dưới khoảng 150 ký tự: Liquibase lưu nó vào cột 255 byte, mà chữ có dấu chiếm 2–3 byte. Giải thích dài viết thành các dòng `--` bên dưới.
- Thêm file vào **cuối** `db.changelog-master.yaml`, bảng cha trước bảng con.
- **Không sửa** file đã chạy trên FREEPDB1; muốn đổi thì viết changeset mới. Ngoại lệ là mã nguồn package trong `database/package/` (xem mục Package).
- Thử trên DT08DEV trước. Chạy vào FREEPDB1 chỉ từ nhánh `main` đã gộp, và báo nhóm.
- Dữ liệu demo nằm trong changeset riêng có `context:demo`. `update` không truyền `--contexts` thì nạp cả dữ liệu demo.
- Đặt tên ràng buộc đúng mẫu của tài liệu chuẩn: `PK_<BẢNG>`, `FK_<BẢNG>_<BẢNG CHA>`, `CK_<BẢNG>_<CỘT>`, `UQ_<BẢNG>_<CỘT>`, `IDX_<BẢNG>_<CỘT>`. Ràng buộc hoặc chỉ mục trên nhiều cột thì ghi đủ các cột theo thứ tự trong bảng. Bảng có hai khóa ngoại tới cùng một bảng cha thì thêm tên cột khóa ngoại vào cuối.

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
| 21 | Đổi tên ràng buộc và chỉ mục của 01–20 cho đúng mẫu đặt tên | tài liệu chuẩn |
| 22 | Xóa dữ liệu seed cũ nếu có, bảng rỗng thì identity đếm lại từ 1 | |
| 23 | Đổi kiểu khóa đại diện và khóa ngoại trỏ tới chúng về `NUMBER(10)` | tài liệu chuẩn |
| 24 | Đổi tên 6 cột khóa ngoại về đúng tên khóa chính chúng trỏ tới | tài liệu chuẩn |
| 25 | Dữ liệu khởi tạo (mọi môi trường): 3 chi nhánh, quản trị viên, 6 tài khoản nội bộ, cấp quỹ | BR20, BR22 |
| 26 | Dữ liệu demo (`context:demo`): nhân viên, khách hàng, tài khoản, giao dịch mẫu | `contract/seed-data.md` |
| 27 | Application context `CTX_NGAN_HANG`, chỉ PKG_AUTH đặt được | BR27 |
| 28–31 | Phần khai báo PKG_AUTH, PKG_TAI_KHOAN, PKG_GIAO_DICH, PKG_BAO_CAO | Bảng 4.1 |
| 32–35 | Thân 4 package: bản M1 là stub | tài liệu chuẩn, `contract/seed-data.md` |
| 36 | Quyền EXECUTE trên 4 package cho DT08_APP; dừng nếu package chưa biên dịch sạch | mục 3.5 |

Các thay đổi tên cột, kiểu cột ghi trong `CHANGES.md`. Hai file seed cũ `20261210-21-du-lieu-khoi-tao.sql` và `20261210-22-du-lieu-demo.sql` đã bỏ: chúng dùng tên cột cũ và chưa từng nằm trong `db.changelog-master.yaml`. CSDL nào đã chạy chúng thì `liquibase history` vẫn hiện hai dòng đó, không ảnh hưởng gì.

Đủ 17 bảng. Hai chỉ mục duy nhất theo hàm đã có cùng bảng vì là quy tắc nghiệp vụ: một tài khoản nội bộ mỗi mục đích mỗi chi nhánh (BR20), một phong tỏa đang mở mỗi tài khoản (BR21).

## Package (`database/package/`)

Mỗi package có hai file mã nguồn: `.pks` (phần khai báo) và `.pkb` (thân). Changeset 28–35 là file `.yaml` dùng `sqlFile` trỏ tới chúng, có `runOnChange: true`: sửa file mã nguồn rồi chạy `update` thì Liquibase tự chạy lại `CREATE OR REPLACE`, không viết changeset mới. Đây là ngoại lệ duy nhất của quy tắc không sửa file đã chạy.

- **`.pks` đã chốt ở M1.** Chỉ sửa theo quy trình đổi chuẩn của tài liệu chuẩn: mở issue, pull request có TV3 duyệt, ghi `CHANGES.md`. Thêm thủ tục mới thì được; đổi tên, kiểu, thứ tự tham số phải hẹn ngày áp dụng.
- **`.pkb` thay dần**: stub ở M1, PKG_AUTH thật trước M2, PKG_TAI_KHOAN và PKG_GIAO_DICH ở M3, PKG_BAO_CAO và `tinh_lai` ở M4.
- **Stub M1** trả dữ liệu cố định theo `contract/seed-data.md`, không đọc, không ghi bảng, chưa kiểm tra vai trò. Số tiền 999999999 báo -20001; tài khoản không có trong seed (ví dụ tk_id 0, số 0000000000) báo -20005. Giá trị trả về của từng thủ tục ghi ở đầu mỗi file `.pkb`. `dat_phien`, `xoa_phien` đã là bản thật.
- **Backend gọi package** bằng tài khoản DT08_APP, ghi kèm schema chủ: `DT08_OWNER.PKG_GIAO_DICH.CHUYEN_TIEN(...)`, hoặc chạy `ALTER SESSION SET CURRENT_SCHEMA = DT08_OWNER` khi mở kết nối.
- **Oracle tạo package có lỗi biên dịch mà Liquibase không báo lỗi.** Changeset 36 kiểm tra đủ 8 đối tượng VALID trước khi cấp quyền. Sau mỗi lần sửa `.pkb` và chạy `update`, kiểm tra lại:

```sql
SELECT object_name, object_type, status FROM user_objects WHERE object_name LIKE 'PKG\_%' ESCAPE '\' ORDER BY 1, 2;
SELECT name, type, line, position, text FROM user_errors ORDER BY name, type, sequence;
```

## Việc tiếp theo (theo checklist mốc của tài liệu chuẩn)

1. **Trước M2**: thân thật PKG_AUTH (đăng nhập, đổi mật khẩu, đổi vai trò, khóa người dùng).
2. **M2**: changelog 17 bảng chạy sạch; Phụ lục A khớp changelog; vai trò CSDL và GRANT.
3. **M3**: thân PKG_TAI_KHOAN, PKG_GIAO_DICH; 7 trigger; các view.
4. **M4**: chốt sổ; PKG_BAO_CAO; chỉ mục và EXPLAIN; kịch bản deadlock; đủ test package.

Trigger viết thành file SQL có `splitStatements:false endDelimiter:/` trên dòng `--changeset`, như changeset 22.
