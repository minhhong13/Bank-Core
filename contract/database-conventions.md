# Quy ước CSDL DT08

TV1 ban hành, TV1 và TV2 theo. Nội dung chép đúng mục "contract/database-conventions.md" trong tài liệu chuẩn của nhóm.

Thiết kế gốc là Bảng 3.2, Phụ lục A và các BR trong báo cáo; từ M2, changelog Liquibase là nguồn đúng duy nhất của lược đồ.

## Đặt tên

- **Bảng:** chữ in hoa, tiếng Việt không dấu, số ít: `TAI_KHOAN`, `GIAO_DICH`. View bắt đầu bằng `V_`, package bằng `PKG_`, trigger bằng `TRG_`.
- **Cột:** chữ thường, snake_case. Khóa chính `<viết tắt>_id` (`tk_id`, `gd_id`); khóa ngoại trùng tên khóa chính nó trỏ tới, trừ khi cần phân biệt (`cn_cha_id`, `nguoi_mo_id`).
- **Ràng buộc:** `PK_<BẢNG>`, `FK_<BẢNG>_<BẢNG CHA>`, `CK_<BẢNG>_<CỘT>`, `UQ_<BẢNG>_<CỘT>`, `IDX_<BẢNG>_<CỘT>`. Nhìn tên trong thông báo lỗi Oracle là biết ràng buộc nào.
- **Trong package:** tham số `p_`, tham số OUT `o_`, biến cục bộ `l_`, hằng số `c_`.

Cách TV1 áp mẫu ràng buộc cho hai trường hợp tài liệu chưa nói rõ:

- Ràng buộc hoặc chỉ mục trên nhiều cột: `<CỘT>` gồm đủ các cột theo thứ tự trong bảng, nối bằng `_`. Ví dụ `CK_TAI_KHOAN_KH_ID_SO_DU`, `UQ_BIEU_LAI_SUAT_KY_HAN_THANG_HIEU_LUC_TU`.
- Chỉ mục thường (`IDX_`) trên nhiều cột: ghi theo thứ tự cột trong chỉ mục, vì thứ tự đó quyết định truy vấn nào dùng được. Ví dụ `IDX_BUT_TOAN_TK_ID_GD_ID`.
- Bảng có hai khóa ngoại tới cùng một bảng cha: thêm tên cột khóa ngoại vào cuối. Ví dụ `FK_PHONG_TOA_NGUOI_DUNG_ND_ID`, `FK_PHONG_TOA_NGUOI_DUNG_NGUOI_MO_ID`.

## Loại dữ liệu

| Loại dữ liệu | Kiểu chuẩn |
|---|---|
| Khóa đại diện | `NUMBER(10) GENERATED AS IDENTITY` |
| Tiền | `NUMBER(18)`, nguyên đồng |
| Lãi suất | `NUMBER(5,2)`, đơn vị % năm |
| Trạng thái, loại | `VARCHAR2` + `NOT NULL` + `CHECK` liệt kê giá trị |
| Ngày nghiệp vụ | `DATE` + `CHECK` cột = `TRUNC(cột)` |
| Thời điểm | `TIMESTAMP DEFAULT SYSTIMESTAMP` |
| JSON | `CLOB` + `CHECK (cột IS JSON)` |

## Liquibase

Mỗi changeset một thay đổi; id dạng `YYYYMMDD-NN-mo-ta`, có author và phần rollback; dữ liệu demo nằm trong changeset riêng với `context="demo"` (trong file SQL viết `context:demo`).

## Đổi lược đồ

Changelog 17 bảng chốt ở M2. Sau đó thêm cột hoặc bảng thì được; đổi tên, xóa, đổi kiểu phải báo TV2 trước và ghi `database/CHANGES.md`, đồng thời cập nhật Phụ lục A.
