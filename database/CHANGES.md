# Thay đổi lược đồ CSDL

Ghi theo quy trình đổi chuẩn trong tài liệu chuẩn của nhóm. Mới nhất ở trên.

## 2026-12-11 – Tên 3 trigger khác Bảng 3.6 (M3)

**Vì sao:** Oracle cho mỗi trigger gắn một bảng, nên TRG_KIEM_TOAN_CAU_HINH (Bảng 3.6, cho LOAI_TAI_KHOAN và BIEU_LAI_SUAT) làm thành 2 trigger. Bảng 3.4 cần trigger chặn sửa TIET_KIEM.ngay_dao_han nhưng tài liệu chuẩn không đặt tên.

**Ai bị ảnh hưởng:** không ai phải sửa gì. Backend và web không gọi trigger theo tên. Nhật ký kiểm toán phân biệt bằng cột ten_bang.

**Áp dụng:** changeset 47, 48, 51.

| Tài liệu chuẩn | Tên trong CSDL | Bảng |
|---|---|---|
| TRG_KIEM_TOAN_CAU_HINH | TRG_KIEM_TOAN_CAU_HINH_LTK | LOAI_TAI_KHOAN |
| TRG_KIEM_TOAN_CAU_HINH | TRG_KIEM_TOAN_CAU_HINH_BLS | BIEU_LAI_SUAT |
| Trigger chặn sửa ngày đáo hạn (Bảng 3.4) | TRG_TIET_KIEM_DAO_HAN | TIET_KIEM |

## 2026-12-11 – Thêm 2 thủ tục nội bộ vào phần khai báo PKG_GIAO_DICH (M3)

**Vì sao:** UC07 bước 6 yêu cầu ghi tiền gửi ban đầu bằng thủ tục nội bộ dùng chung với nap_tien. Bảng 3.4 chỉ cho PKG_GIAO_DICH cập nhật so_du, nên tất toán (UC13) cũng phải ghi qua PKG_GIAO_DICH. PKG_TAI_KHOAN chỉ gọi được thủ tục của package khác khi thủ tục đó có trong phần khai báo. Mục 5.4 cho phép thêm thủ tục; 22 thủ tục của Bảng 4.1 giữ nguyên tên, kiểu và thứ tự tham số.

**Ai bị ảnh hưởng:** không ai phải sửa gì. Hai thủ tục có `ACCESSIBLE BY (PACKAGE pkg_tai_khoan)`, backend gọi thẳng sẽ bị Oracle từ chối (PLS-00904).

**Áp dụng:** changeset 30 (khai báo), 33, 34 (thân) chạy lại theo runOnChange.

| Thủ tục | Dùng cho | Lỗi |
|---|---|---|
| `nap_tien_mo_tai_khoan(p_tk_id, p_so_tien, p_ma_tham_chieu, p_nguoi_id; OUT o_gd_id)` | Tiền gửi ban đầu khi mở tài khoản (UC07 bước 6) | -20003, -20005, -20007, -20013, -20015, -20022 |
| `tat_toan(p_tk_id, p_tk_nhan_id, p_ma_tham_chieu, p_nguoi_id; OUT o_gd_id)` | Giao dịch TAT_TOAN khi đóng tài khoản (UC13 bước 5) | -20015, -20016, -20022 |

## 2026-12-11 – Thêm mã lỗi -20023, -20024 cho trigger (contract/error-codes.md)

**Vì sao:** bảng mã lỗi -20001 đến -20022 chưa có mã nào cho trigger. UC17 bước 2b cần TRG_ND_VAI_TRO từ chối khi vai trò không khớp loại người dùng để backend trả INVALID_REQUEST. Các trigger giữ toàn vẹn dữ liệu (TRG_BUT_TOAN_BAT_BIEN, TRG_GD_CAN_BANG, TRG_CN_KHONG_CHU_TRINH, trigger chặn sửa ngày đáo hạn) cần một mã riêng. Mục 5.4 cho phép thêm mã lỗi; mã cũ không đổi số, không đổi tên.

**Ai bị ảnh hưởng:** TV3 (lớp đổi lỗi Oracle sang lỗi API thêm 2 mã; cột code và HTTP do TV3 chốt), TV2 (câu chữ thông báo hiển thị).

**Áp dụng:** -20024 dùng từ changeset 43, 44. -20023 dùng khi có TRG_ND_VAI_TRO.

| Mã Oracle | code (API) | HTTP | Khi nào |
|---|---|---|---|
| -20023 | INVALID_REQUEST | 400 | Vai trò không khớp loại người dùng (BR23) |
| -20024 | INTEGRITY_VIOLATION | 500 | Trigger chặn thao tác làm sai toàn vẹn dữ liệu, chỉ xảy ra khi code sai hoặc sửa tay dữ liệu |

## 2026-12-10 – Sửa lược đồ cho đúng tài liệu chuẩn (changeset 21–24)

**Vì sao:** changelog 01–20 lệch tài liệu chuẩn ở tên ràng buộc, kiểu khóa đại diện và tên cột khóa ngoại. Theo quyết định của nhóm, CSDL sửa theo tài liệu chuẩn; báo cáo v7 sửa Phụ lục A cho khớp.

**Ai bị ảnh hưởng:** TV2 (truy vấn dùng tên cột), TV3 (backend dùng tên cột).

**Áp dụng trên FREEPDB1:** ngay sau khi pull request được gộp; TV1 báo nhóm khi chạy xong.

- **21** – Đổi tên 71 ràng buộc và chỉ mục theo mẫu `PK_<BẢNG>`, `FK_<BẢNG>_<BẢNG CHA>`, `CK_<BẢNG>_<CỘT>`, `UQ_<BẢNG>_<CỘT>`, `IDX_<BẢNG>_<CỘT>`.
- **22** – Xóa dữ liệu seed cũ (nếu có) để làm được changeset 23. Seed nạp lại ở changeset 25, 26 theo tên cột mới.
- **23** – Khóa đại diện về `NUMBER(10)`:

| Cột | Kiểu cũ | Kiểu mới |
|---|---|---|
| VAI_TRO.vt_id, NGUOI_DUNG.vt_id | NUMBER(5) | NUMBER(10) |
| LOAI_TAI_KHOAN.ltk_id, TAI_KHOAN.ltk_id | NUMBER(5) | NUMBER(10) |
| LICH_SU_DANG_NHAP.ls_id | NUMBER(18) | NUMBER(10) |
| GIAO_DICH.gd_id, GIAO_DICH.gd_goc_id, BUT_TOAN.gd_id | NUMBER(18) | NUMBER(10) |
| PHONG_TOA.pt_id | NUMBER(18) | NUMBER(10) |
| NHAT_KY_KIEM_TOAN.nk_id | NUMBER(18) | NUMBER(10) |

- **24** – Đổi tên cột khóa ngoại về đúng tên khóa chính chúng trỏ tới:

| Bảng | Tên cũ | Tên mới |
|---|---|---|
| KHACH_HANG | cn_quan_ly_id | cn_id |
| GIAO_DICH | nguoi_thuc_hien_id | nd_id |
| GIAO_DICH | cn_thuc_hien_id | cn_id |
| PHONG_TOA | nguoi_thuc_hien_id | nd_id |
| LAN_CHOT_SO | nguoi_chay_id | nd_id |
| YEU_CAU | nguoi_thuc_hien_id | nd_id |

  PHONG_TOA giữ `nguoi_mo_id` vì có hai khóa ngoại tới NGUOI_DUNG (ví dụ trong tài liệu chuẩn). Khóa ngoại tương ứng đổi tên thành `FK_PHONG_TOA_NGUOI_DUNG_ND_ID`.
