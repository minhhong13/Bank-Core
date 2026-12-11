# Thay đổi lược đồ CSDL

Ghi theo quy trình đổi chuẩn trong tài liệu chuẩn của nhóm. Mới nhất ở trên.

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
