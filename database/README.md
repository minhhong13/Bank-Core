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

- Mỗi changeset một thay đổi, một file `YYYYMMDD-NN-mo-ta.sql`, id `tv1:YYYYMMDD-NN-mo-ta`, luôn có `--rollback`. Riêng package, view và trigger dùng file `YYYYMMDD-NN-mo-ta.yaml` trỏ tới mã nguồn trong `database/package/`, `database/view/`, `database/trigger/` (xem mục Package).
- Dòng `--comment:` giữ ngắn, dưới khoảng 150 ký tự: Liquibase lưu nó vào cột 255 byte, mà chữ có dấu chiếm 2–3 byte. Giải thích dài viết thành các dòng `--` bên dưới.
- Thêm file vào **cuối** `db.changelog-master.yaml`, bảng cha trước bảng con.
- **Không sửa** file đã chạy trên FREEPDB1; muốn đổi thì viết changeset mới. Ngoại lệ là mã nguồn package, view, trigger trong `database/package/`, `database/view/`, `database/trigger/` (xem mục Package).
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
| 28–31 | Phần khai báo PKG_AUTH, PKG_TAI_KHOAN, PKG_GIAO_DICH, PKG_BAO_CAO; 30 có thêm 2 thủ tục nội bộ ở M3 | Bảng 4.1, `CHANGES.md` |
| 32–35 | Thân 4 package: bản M1 là stub, thay dần bằng bản thật (PKG_AUTH ở M2, PKG_GIAO_DICH và PKG_TAI_KHOAN ở M3, `tinh_lai` và PKG_BAO_CAO ở M4) | tài liệu chuẩn, `contract/seed-data.md` |
| 36 | Quyền EXECUTE trên 4 package cho DT08_APP; dừng nếu package chưa biên dịch sạch | mục 3.5 |
| 37 | 3 vai trò CSDL: R_DT08_DOC, R_DT08_GHI_DANH_MUC, R_DT08_GOI_PACKAGE | mục 3.5 |
| 38 | Gán vai trò cho DT08_APP, DT08_READ; thu hồi quyền cấp thẳng của 06, 20, 36 | mục 3.5 |
| 39–41 | View V_SAO_KE, V_TAI_KHOAN_CONG_KHAI, V_TONG_HOP_NGAY | Bảng 3.6 |
| 42 | SELECT trên 3 view cho R_DT08_DOC | mục 3.5 |
| 43–44 | Trigger sổ cái TRG_BUT_TOAN_BAT_BIEN, TRG_GD_CAN_BANG | Bảng 3.6 |
| 45–48 | Trigger kiểm toán TAI_KHOAN, NGUOI_DUNG, LOAI_TAI_KHOAN, BIEU_LAI_SUAT | Bảng 3.6, BR16 |
| 49–51 | Trigger TRG_ND_VAI_TRO, TRG_CN_KHONG_CHU_TRINH, TRG_TIET_KIEM_DAO_HAN | Bảng 3.6, Bảng 3.4 |
| 52 | 4 chỉ mục phục vụ truy vấn; số liệu đo trước và sau ở `explain/README.md` | Bảng 3.6 |

Các thay đổi tên cột, kiểu cột ghi trong `CHANGES.md`. Hai file seed cũ `20261210-21-du-lieu-khoi-tao.sql` và `20261210-22-du-lieu-demo.sql` đã bỏ: chúng dùng tên cột cũ và chưa từng nằm trong `db.changelog-master.yaml`. CSDL nào đã chạy chúng thì `liquibase history` vẫn hiện hai dòng đó, không ảnh hưởng gì.

Đủ 17 bảng. Hai chỉ mục duy nhất theo hàm đã có cùng bảng vì là quy tắc nghiệp vụ: một tài khoản nội bộ mỗi mục đích mỗi chi nhánh (BR20), một phong tỏa đang mở mỗi tài khoản (BR21).

## Vai trò CSDL

Quyền của tài khoản ứng dụng chia theo 3 loại ở mục 3.5, mỗi loại một vai trò. Tài khoản chỉ nhận quyền qua vai trò, không cấp thẳng.

| Vai trò | Quyền | Gán cho |
|---|---|---|
| R_DT08_DOC | SELECT 17 bảng và 3 view | DT08_READ, DT08_APP |
| R_DT08_GHI_DANH_MUC | INSERT, UPDATE KHACH_HANG; INSERT, UPDATE (trang_thai) NHAN_VIEN; INSERT NGUOI_DUNG; UPDATE (hạn mức, phí) LOAI_TAI_KHOAN; INSERT BIEU_LAI_SUAT | DT08_APP |
| R_DT08_GOI_PACKAGE | EXECUTE 4 package | DT08_APP |

Thêm bảng, view hay package mới thì cấp quyền cho vai trò, không cấp cho tài khoản.

## View (`database/view/`)

Mỗi view một file `.sql`, changeset 39–41 trỏ tới chúng với `runOnChange: true` như package. Cột và cách dùng ghi ở đầu mỗi file.

| View | Dùng cho | Ghi chú |
|---|---|---|
| V_SAO_KE | UC04 sao kê | Mỗi dòng một bút toán kèm giao dịch, sắp mới nhất trước theo ngay_hach_toan, gd_id, dong. Backend lọc theo tk_id và khoảng ngày |
| V_TAI_KHOAN_CONG_KHAI | UC11 tra cứu | Tài khoản khách hàng trong phạm vi chi nhánh của phiên (CN_ID trong CTX_NGAN_HANG và chi nhánh cấp dưới), CCCD đã che. Chưa gọi dat_phien thì không có dòng nào |
| V_TONG_HOP_NGAY | UC16 báo cáo | Theo ngày, loại, trạng thái, chi nhánh. Giao dịch tiền mặt tính theo chi nhánh của quỹ trong bút toán (BR20) |

## Trigger (`database/trigger/`)

Mỗi trigger một file `.sql`, changeset trỏ tới chúng với `runOnChange: true` như package. Trigger chặn thao tác thì báo lỗi bằng mã -20023 hoặc -20024 trong `contract/error-codes.md`.

| Trigger | Bảng | Việc | Changeset |
|---|---|---|---|
| TRG_BUT_TOAN_BAT_BIEN | BUT_TOAN | Chặn mọi câu UPDATE, DELETE (BR05), báo -20024 | 43 |
| TRG_GD_CAN_BANG | BUT_TOAN | Compound trigger: hết mỗi câu INSERT, từng gd_id vừa chèn phải có ít nhất 2 dòng, có cả Nợ và Có, tổng Nợ bằng tổng Có (BR01), báo -20024 | 44 |
| TRG_KIEM_TOAN_TAI_KHOAN | TAI_KHOAN | Ghi NHAT_KY_KIEM_TOAN cho mọi thay đổi, gồm số dư và trạng thái (BR16) | 45 |
| TRG_KIEM_TOAN_NGUOI_DUNG | NGUOI_DUNG | Như trên, bỏ qua cột mat_khau_hash (BR13, BR16) | 46 |
| TRG_KIEM_TOAN_CAU_HINH_LTK | LOAI_TAI_KHOAN | Như trên, gồm hạn mức và phí (BR16, UC18) | 47 |
| TRG_KIEM_TOAN_CAU_HINH_BLS | BIEU_LAI_SUAT | Như trên, mỗi dòng lãi suất mới (BR16, UC18) | 48 |
| TRG_ND_VAI_TRO | NGUOI_DUNG | Trước khi thêm hoặc đổi vai trò: người dùng của khách hàng có vai trò KHACH_HANG, người dùng của nhân viên có vai trò nhân viên (BR23), báo -20023 | 49 |
| TRG_CN_KHONG_CHU_TRINH | CHI_NHANH | Sau câu thêm chi nhánh hoặc sửa cn_cha_id: mọi chi nhánh phải đi ngược lên được hội sở, báo -20024 | 50 |
| TRG_TIET_KIEM_DAO_HAN | TIET_KIEM | Chặn sửa ngay_dao_han sau khi tạo (Bảng 3.4), báo -20024. Câu UPDATE giữ nguyên giá trị thì cho qua | 51 |

Oracle chỉ cho mỗi trigger gắn một bảng, nên TRG_KIEM_TOAN_CAU_HINH của Bảng 3.6 làm thành 2 trigger: TRG_KIEM_TOAN_CAU_HINH_LTK và TRG_KIEM_TOAN_CAU_HINH_BLS. Tài liệu chuẩn không đặt tên cho trigger chặn sửa ngày đáo hạn, tên TRG_TIET_KIEM_DAO_HAN ghi ở `CHANGES.md`.

Nhật ký kiểm toán (NHAT_KY_KIEM_TOAN, cho UC14 của TV2, TV3):
- Mỗi dòng bị thêm, sửa, xóa có một dòng nhật ký. `ten_bang` là tên bảng, `khoa_ban_ghi` là khóa chính (tk_id, nd_id, ltk_id, bls_id), `hanh_dong` là INSERT, UPDATE hoặc DELETE.
- UPDATE chỉ ghi các cột đổi giá trị, ví dụ chuyển tiền: `gia_tri_cu` `{"so_du":18000000}`, `gia_tri_moi` `{"so_du":17500000}`. Câu UPDATE không đổi giá trị nào thì không có dòng. INSERT có `gia_tri_cu` NULL và `gia_tri_moi` đủ các cột; DELETE ngược lại.
- Tên cột trong JSON viết thường như tên cột của bảng. Cột ngày giờ là chuỗi `YYYY-MM-DDTHH24:MI:SS.FF6` giữ nguyên giá trị trong bảng, cột DATE là `YYYY-MM-DD`. `thoi_gian` của dòng nhật ký theo giờ Việt Nam (BR24).
- `nguoi_thuc_hien` là CLIENT_IDENTIFIER do PKG_AUTH.dat_phien đặt (tên đăng nhập). Chưa gọi dat_phien thì là tên tài khoản CSDL, ví dụ DT08_OWNER khi chạy script.
- Mỗi giao dịch tiền có một dòng cho từng tài khoản đổi số dư, kể cả tài khoản nội bộ. Đăng nhập sai cũng có dòng (so_lan_sai, khoa_den) vì PKG_AUTH ghi NGUOI_DUNG. Đổi mật khẩu có dòng với phien_ban_token, không có mật khẩu băm.
- Dòng nhật ký nằm trong cùng giao dịch: backend ROLLBACK thì dòng nhật ký cũng mất.

TRG_ND_VAI_TRO báo -20023 cho cả câu INSERT NGUOI_DUNG của backend (UC05, UC17) và cho PKG_AUTH.doi_vai_tro. Dòng chú thích của doi_vai_tro trong `pkg_auth.pks` chưa ghi mã này; bổ sung khi có đợt sửa phần khai báo PKG_AUTH, không đổi riêng để khỏi biên dịch lại package.

Bút toán không sửa, xóa được, kể cả bằng DT08_OWNER. Ngày đáo hạn tiết kiệm cũng không sửa được, test cần tài khoản đã đáo hạn thì thêm dòng TIET_KIEM mới thay vì sửa dòng cũ. Test trên DT08DEV kết thúc bằng ROLLBACK, không dọn dữ liệu bằng DELETE.

## Package (`database/package/`)

Mỗi package có hai file mã nguồn: `.pks` (phần khai báo) và `.pkb` (thân). Changeset 28–35 là file `.yaml` dùng `sqlFile` trỏ tới chúng, có `runOnChange: true`: sửa file mã nguồn rồi chạy `update` thì Liquibase tự chạy lại `CREATE OR REPLACE`, không viết changeset mới. Package, view và trigger là các ngoại lệ của quy tắc không sửa file đã chạy.

- **`.pks` đã chốt ở M1.** Chỉ sửa theo quy trình đổi hợp đồng ở mục 5.4 tài liệu chuẩn: pull request có đủ ba người duyệt, ghi `CHANGES.md`. Mọi thay đổi trong `contract/` cũng vậy. Thêm thủ tục mới thì được; đổi tên, kiểu, thứ tự tham số phải hẹn ngày áp dụng.
- **`.pkb` thay dần**: stub ở M1; PKG_AUTH (M2), PKG_GIAO_DICH (M3, `tinh_lai` ở M4), PKG_TAI_KHOAN (M3), PKG_BAO_CAO (M4). Cả bốn package đã là bản thật.
- **PKG_GIAO_DICH bản thật** (chuyen_tien, nap_tien, rut_tien, hoan_tac, cap_quy, kiem_tra_han_muc):
  - Gọi `PKG_AUTH.dat_phien` trước. `p_nguoi_id` phải trùng người dùng của phiên và vai trò phải đúng như ghi ở `.pks`, sai thì -20022.
  - Thủ tục không COMMIT: backend COMMIT khi thành công, ROLLBACK khi có lỗi (BR25). Lỗi nào cũng làm mất luôn dòng YEU_CAU, nên gửi lại cùng mã được xử lý như yêu cầu mới.
  - Gửi lại cùng mã tham chiếu, cùng nội dung thì nhận lại đúng `o_gd_id`, số dư lần đầu; khác loại, khác người hoặc khác nội dung thì -20015 (BR04). `cap_quy` không có loại YEU_CAU nên so trùng theo `GIAO_DICH.ma_tham_chieu`.
  - chuyen_tien, rut_tien, kiem_tra_han_muc kiểm tra cả phạm vi (BR14): khách hàng chỉ dùng tài khoản nguồn của mình, giao dịch viên chỉ dùng tài khoản thuộc chi nhánh mình và chi nhánh cấp dưới; sai thì -20022. hoan_tac kiểm tra mọi tài khoản khách hàng trong giao dịch gốc.
  - `tinh_lai` là giai đoạn 1 của chốt sổ (UC19), backend không gọi. Mỗi tài khoản tiết kiệm một giao dịch TINH_LAI mã `LAI-yyyymmdd-tk_id`, xong thì COMMIT; lỗi thì ROLLBACK riêng tài khoản đó, đếm vào `o_so_loi` và ghi vào `LAN_CHOT_SO.chi_tiet_loi` của lần chốt đang chạy. Vì tự COMMIT nên không gọi khi đang có thay đổi chưa lưu. Chạy lại cùng ngày không ghi lãi trùng; ngày chưa kết thúc thì trả 0, 0 và không ghi gì.
  - Mỗi thủ tục chỉ báo đúng các mã ghi ở dòng chú thích trong `.pks`. Số tiền 999999999 không còn là giá trị thử lỗi như stub.
  - `nap_tien_mo_tai_khoan` và `tat_toan` (thêm ở M3, ghi trong `CHANGES.md`) chỉ PKG_TAI_KHOAN gọi được nhờ `ACCESSIBLE BY`: Bảng 3.4 chỉ cho PKG_GIAO_DICH cập nhật so_du, nên tiền gửi ban đầu và tất toán phải ghi qua PKG_GIAO_DICH. Backend gọi thẳng sẽ bị Oracle từ chối (PLS-00904).
- **PKG_TAI_KHOAN bản thật** (mo_tai_khoan, phong_toa, mo_phong_toa, dong_tai_khoan, lay_so_du, tim_khach_hang):
  - Cùng cách kiểm tra quyền và mã tham chiếu như PKG_GIAO_DICH. phong_toa, mo_phong_toa không cần mã tham chiếu (BR04).
  - mo_tai_khoan sinh số tài khoản theo quy ước trong `contract/seed-data.md` (chữ số loại, 3 chữ số cn_id, 6 chữ số thứ tự). Tiền gửi ban đầu là một giao dịch NAP_TIEN mang cùng mã tham chiếu với yêu cầu mở tài khoản. Gửi lại cùng mã thì nhận lại tài khoản đã mở, không mở thêm (TC05).
  - dong_tai_khoan với tiết kiệm cần đã tới ngày đáo hạn (-20008) và ngày trước ngày đáo hạn đã chốt sổ HOAN_TAT trong LAN_CHOT_SO (-20021).
  - lay_so_du, phong_toa, mo_phong_toa, dong_tai_khoan kiểm tra phạm vi (BR14) như chuyen_tien; tài khoản nhận tiền tất toán ở chi nhánh nào cũng được.
  - tim_khach_hang trả tối đa 50 khách; tài khoản của từng khách lấy từ V_TAI_KHOAN_CONG_KHAI nên chỉ có tài khoản trong phạm vi chi nhánh. Số tài khoản ngoài phạm vi không khớp với ai (UC11 4a). Từ khóa dưới 2 ký tự do backend báo INVALID_REQUEST (UC11 2a).
  - Lý do phong tỏa, mở phong tỏa bắt buộc, tối đa 200 byte (tiếng Việt có dấu tốn 2–3 byte mỗi chữ). Backend kiểm tra trước khi gọi; package không đổi lỗi Oracle ORA-01400, ORA-12899 sang mã nghiệp vụ.
- **PKG_BAO_CAO.chot_so_cuoi_ngay bản thật** (UC19):
  - Backend gọi ngoài mọi giao dịch Spring (`Propagation.NOT_SUPPORTED`) vì thủ tục tự COMMIT từng bước (BR25). Gọi `dat_phien` với QUAN_TRI trước.
  - Chốt lần lượt từng ngày, bắt đầu từ ngày CAP_QUY đầu tiên (01/12/2026 với dữ liệu seed), chỉ ngày đã kết thúc theo giờ Việt Nam. Sai thứ tự, ngày chưa kết thúc hoặc phiên khác đang chốt sổ thì -20020; ngày đã xong thì -20012.
  - Một tài khoản lỗi không làm dừng cả lần chạy và không báo lỗi Oracle: `o_so_loi` lớn hơn 0, LAN_CHOT_SO là CO_LOI, danh sách nằm ở `chi_tiet_loi`. Gọi lại cùng ngày thì chỉ làm phần còn thiếu.
  - `o_so_tk` là số tài khoản xử lý trong lần gọi đó: số tài khoản vừa chốt số dư, hoặc số sổ tiết kiệm vừa ghi lãi nếu dừng ở giai đoạn 1.
  - Khóa EOD dùng `DBMS_LOCK`, cần quyền ở mục 11 của `server/README.md`.
- **PKG_BAO_CAO.doi_soat, tong_so_du_he_thong bản thật** (UC15), chỉ KIEM_TOAN_VIEN gọi được:
  - Backend mở giao dịch chỉ đọc rồi mới gọi (BR25). Con trỏ không có dòng nào là CÂN; mỗi dòng một chênh lệch, đủ 8 cột như ghi ở `pkg_bao_cao.pks`. Mã `ma_kiem_tra` theo UC15:

    | Mã | Kiểm tra |
    |---|---|
    | a | Giao dịch có ít nhất hai bút toán, tổng Nợ bằng tổng Có |
    | b | Bút toán đúng cấu trúc của loại giao dịch; HOAN_TAC đảo đúng giao dịch gốc; DA_HOAN_TAC khi và chỉ khi có giao dịch đảo |
    | c | `so_du` và `so_du_sau` của bút toán cuối bằng tổng sổ cái |
    | d | Trạng thái PHONG_TOA khớp bản ghi phong tỏa đang mở |
    | e | SO_DU_CUOI_NGAY khớp sổ cái đến hết ngày đó |
    | f | Tài khoản tiết kiệm có đúng một bản ghi TIET_KIEM, loại khác không có |
    | g | Đúng một hội sở, đủ tài khoản nội bộ |

  - Một giao dịch có thể sai cả (a) và (b), khi đó có hai dòng. Mã chi nhánh không tồn tại trả một dòng mã g, không trả rỗng.
  - `tong_so_du_he_thong` chỉ gọi khi đối soát toàn hệ thống (UC15 bước 7).
- **Backend gọi package** bằng tài khoản DT08_APP, ghi kèm schema chủ: `DT08_OWNER.PKG_GIAO_DICH.CHUYEN_TIEN(...)`, hoặc chạy `ALTER SESSION SET CURRENT_SCHEMA = DT08_OWNER` khi mở kết nối.
- **Oracle tạo package, trigger có lỗi biên dịch mà Liquibase không báo lỗi.** Changeset 36 kiểm tra đủ 8 đối tượng VALID trước khi cấp quyền. Trigger lỗi biên dịch trên một bảng làm mọi câu ghi vào bảng đó hỏng (ORA-04098). Sau mỗi lần sửa mã nguồn và chạy `update`, kiểm tra lại:

```sql
SELECT object_name, object_type, status FROM user_objects WHERE object_type IN ('PACKAGE', 'PACKAGE BODY', 'VIEW', 'TRIGGER') ORDER BY 2, 1;
SELECT name, type, line, position, text FROM user_errors ORDER BY name, type, sequence;
```

## Việc tiếp theo (theo checklist mốc của tài liệu chuẩn)

1. **M2** đã đủ: changelog 17 bảng chạy sạch, Phụ lục A khớp changelog, vai trò CSDL và GRANT (37, 38), PKG_AUTH bản thật.
2. **M3** đã đủ phần CSDL: 3 view (39–42), 9 trigger (43–51), thân thật PKG_GIAO_DICH và PKG_TAI_KHOAN.
3. **M4** đã có tính lãi, chốt sổ, đối soát, chỉ mục và EXPLAIN (`explain/`), kịch bản deadlock và test (`test/`).
