# Quy ước CSDL DT08

TV1 ban hành. TV1 theo khi viết changeset và package, TV2 theo khi viết truy vấn. Thiết kế gốc là Bảng 3.2, Phụ lục A và các BR trong báo cáo. Từ mốc M2, changelog Liquibase trong `database/changelog/` là nguồn đúng duy nhất của lược đồ.

## Đặt tên

- **Bảng:** tiếng Việt không dấu, số ít: `TAI_KHOAN`, `GIAO_DICH`. Oracle không phân biệt hoa thường nên trong SQL viết thường cũng được.
- **View** bắt đầu bằng `V_`, **package** bằng `PKG_`, **trigger** bằng `TRG_`.
- **Cột:** chữ thường, snake_case. Khóa chính là `<viết tắt>_id` (`tk_id`, `gd_id`). Khóa ngoại trùng tên khóa chính nó trỏ tới, trừ khi cần phân biệt (`cn_cha_id`, `nguoi_mo_id`, `nguoi_thuc_hien_id`).
- **Ràng buộc và chỉ mục:** bắt đầu bằng loại rồi tên bảng, để nhìn thông báo lỗi Oracle là biết ràng buộc nào. Giữ trong 30 ký tự cho dễ đọc.

| Loại | Mẫu | Ví dụ |
|---|---|---|
| Khóa chính | `PK_<BẢNG>` | `PK_TAI_KHOAN` |
| Khóa ngoại | `FK_<BẢNG>_<bảng cha hoặc vai trò, viết gọn>` | `FK_TAI_KHOAN_KH`, `FK_PHONG_TOA_NGUOI_MO` |
| CHECK | `CK_<BẢNG>_<cột hoặc tên quy tắc>` | `CK_TAI_KHOAN_SO_DU`, `CK_GIAO_DICH_HOAN_TAC` |
| UNIQUE | `UQ_<BẢNG>_<cột>` | `UQ_TAI_KHOAN_SO` |
| Chỉ mục duy nhất theo hàm | `UQ_<BẢNG>_<quy tắc>` | `UQ_TAI_KHOAN_NOI_BO`, `UQ_PHONG_TOA_DANG_MO` |
| Chỉ mục thường | `IDX_<BẢNG>_<cột>` | `IDX_CHI_NHANH_CHA` |

- **Trong package:** tham số `p_`, tham số OUT `o_`, biến cục bộ `l_`, hằng số `c_`.

## Kiểu dữ liệu

| Dữ liệu | Kiểu |
|---|---|
| Khóa đại diện | `NUMBER(10) GENERATED ALWAYS AS IDENTITY`. Bảng danh mục nhỏ dùng `NUMBER(5)`, bảng nhiều dòng (GIAO_DICH, BUT_TOAN, nhật ký) dùng `NUMBER(18)` |
| Tiền | `NUMBER(18)`, nguyên đồng |
| Lãi suất | `NUMBER(5,2)`, đơn vị % năm |
| Trạng thái, loại | `VARCHAR2` + `NOT NULL` + `CHECK` liệt kê giá trị |
| Ngày nghiệp vụ | `DATE` + `CHECK (cột = TRUNC(cột))` |
| Thời điểm | `TIMESTAMP DEFAULT SYSTIMESTAMP` |
| JSON | `CLOB` + `CHECK (cột IS JSON)` |
| Chữ | `VARCHAR2(n)` tính theo **byte**. Chữ có dấu chiếm 2–3 byte, nên `VARCHAR2(100)` chứa chắc chắn khoảng 33 ký tự tiếng Việt, thường được 50–70 |

Vì cột chữ tính theo byte, backend và giao diện kiểm tra độ dài theo byte UTF-8 (hoặc giới hạn ký tự đủ thấp). Nếu không, Oracle báo ORA-12899.

## Liquibase

- Mỗi changeset một thay đổi, một file `YYYYMMDD-NN-mo-ta.sql`, id `tv1:YYYYMMDD-NN-mo-ta`, luôn có `--rollback`. Thêm file vào **cuối** `db.changelog-master.yaml`.
- Dòng `--comment:` dưới khoảng 150 ký tự vì Liquibase lưu nó vào cột 255 byte. Giải thích dài viết thành các dòng `--` bên dưới.
- Không viết dấu `;` trong dòng chú thích, và không bắt đầu chú thích bằng các từ Liquibase hiểu là lệnh (`rollback`, `comment`, `changeset`, `precondition`).
- **Không sửa** changeset đã chạy trên FREEPDB1; muốn đổi thì viết changeset mới.
- Thử trên DT08DEV trước: `update` → `rollback-count` → `update` không lỗi mới mở pull request. Chạy vào FREEPDB1 chỉ từ `main` đã gộp, rồi báo nhóm.
- Dữ liệu demo nằm trong changeset riêng có `context:demo`. Chạy `update` không truyền `--contexts` thì nạp cả dữ liệu demo; muốn bỏ thì chạy với `--contexts=khong-demo` (tên tùy ý, miễn khác `demo`).
- **PL/SQL** (trigger, package, thủ tục): mỗi changeset một đối tượng, dòng changeset thêm `splitStatements:false endDelimiter:/`. Khối PL/SQL kết thúc bằng `END;` rồi một dòng chỉ có `/`. Dòng `--rollback` của changeset loại này không có dấu `;` ở cuối.

## Viết package

- Không `COMMIT` hay `ROLLBACK` (BR25). Ngoại lệ: `chot_so_cuoi_ngay`, và phần ghi đăng nhập thất bại của `PKG_AUTH` (giao dịch tự trị).
- Đầu mỗi thủ tục: kiểm tra vai trò lấy từ context `CTX_NGAN_HANG` (BR27), kiểm tra số tiền là số nguyên trên tham số (BR07).
- Khóa tài khoản theo `tk_id` tăng dần (BR08). Lấy ngày nghiệp vụ qua một hàm dùng chung theo BR24, sau khi đã khóa xong.
- Chỉ báo lỗi bằng mã có trong `error-codes.md`.
- Mỗi thủ tục có một dòng chú thích: làm gì, mã lỗi có thể báo, BR liên quan.

## Trigger

- Chỉ có các trigger trong Bảng 3.6 của báo cáo. Thêm trigger thì cập nhật báo cáo cùng lúc.
- Trigger chặn dữ liệu sai báo mã trong khoảng -20100 đến -20199 (lỗi toàn vẹn nội bộ, xem `error-codes.md`).

## Viết truy vấn (TV2)

- Bảng nằm trong schema `DT08_OWNER`: ghi `DT08_OWNER.TEN_BANG`, hoặc chạy `ALTER SESSION SET CURRENT_SCHEMA = DT08_OWNER` trước.
- Liệt kê cột, không dùng `SELECT *`.
- Ngày cho sao kê, báo cáo, hạn mức là `ngay_hach_toan`. `thoi_gian` chỉ là thời điểm ghi thực tế (BR24).
- Số dư hiện tại lấy ở `TAI_KHOAN.so_du`; số dư sau từng giao dịch trong sao kê lấy ở `BUT_TOAN.so_du_sau`.
- Tài khoản nội bộ có `kh_id` NULL và có `muc_dich_noi_bo`. Báo cáo khách hàng thì lọc bỏ chúng.
- Giao dịch bị hoàn tác có `trang_thai = 'DA_HOAN_TAC'`. Giao dịch đảo có `loai_gd = 'HOAN_TAC'` và `gd_goc_id` trỏ về giao dịch gốc.
- Tiền mặt theo chi nhánh tính từ bút toán vào tài khoản quỹ của chi nhánh, không dựa vào `cn_thuc_hien_id` (BR20).
- Truy vấn phải chạy được trên dữ liệu trong `seed-data.md` và có kèm kết quả mẫu.

## Đổi lược đồ sau M2

Thêm cột hoặc bảng thì được. Đổi tên, xóa, đổi kiểu phải báo TV2 trước, ghi vào `database/CHANGES.md`, đồng thời cập nhật Phụ lục A của báo cáo.
