# Chỉ mục và kế hoạch thực thi

Đo ngày 26/12/2026 trên DT08DEV, máy chủ của nhóm: Intel Core i5-4310M 2,70 GHz, RAM 6 GB, SSD SATA, Oracle 23ai Free trong Docker.

Dữ liệu khi đo: 3.025 khách hàng, 5.633 tài khoản, 200.096 giao dịch, 400.192 bút toán, 400.187 dòng nhật ký. Sau khi nạp, đối soát toàn hệ thống cân, tổng số dư bằng 0.

Mỗi câu chạy 5 lần, lấy lần cuối. "Khối" là số khối dữ liệu phải đọc (Buffers), không phụ thuộc máy nhanh hay chậm.

| Truy vấn | Khối trước | Khối sau | Thời gian trước (ms) | Thời gian sau (ms) | Kế hoạch sau |
|---|---|---|---|---|---|
| Q1 Sao kê một tài khoản, 20 dòng (UC04) | 1.785 | 314 | 9,00 | 0,52 | INDEX RANGE SCAN IDX_BUT_TOAN_TK_ID_GD_ID |
| Q2 Tài khoản của một khách (UC03) | 52 | 5 | 0,14 | 0,01 | INDEX RANGE SCAN IDX_TAI_KHOAN_KH_ID_…, không đọc bảng |
| Q3 Tài khoản đang hoạt động ở một chi nhánh | 52 | 41 | 0,75 | 0,05 | INDEX FULL SCAN UQ_TAI_KHOAN_SO_TAI_KHOAN, không dùng chỉ mục hàm |
| Q4 Báo cáo một ngày, V_TONG_HOP_NGAY (UC16) | 4.341 | 770 | 56,56 | 78,96 | INDEX RANGE SCAN IDX_GIAO_DICH_NGAY_HACH_TOAN_LOAI_GD |
| Q5 Hạn mức đã dùng trong ngày (BR07) | 1.697 | 226 | 9,21 | 0,29 | INDEX RANGE SCAN IDX_BUT_TOAN_TK_ID_GD_ID |
| Q6 Tra nhật ký trong một giờ (UC14) | 10.621 | 42 | 31,27 | 0,04 | INDEX RANGE SCAN DESCENDING IDX_NHAT_KY_KIEM_TOAN_… |

Trước khi có chỉ mục, cả sáu câu đều đọc hết ít nhất một bảng (TABLE ACCESS FULL). Kế hoạch đầy đủ của cả hai lần đo ở `ket_qua_do_20261226.txt`.

## Quyết định

- **Giữ 4 chỉ mục** ở changeset 52: BUT_TOAN (tk_id, gd_id); TAI_KHOAN (kh_id, trang_thai, so_tai_khoan, so_du); GIAO_DICH (ngay_hach_toan, loai_gd); NHAT_KY_KIEM_TOAN (ten_bang, thoi_gian).
- **Không tạo chỉ mục hàm cho tài khoản đang hoạt động** dù Bảng 3.6 dự kiến. Khoảng ba phần tư tài khoản đang hoạt động nên điều kiện này lọc được ít, Oracle chọn chỉ mục của số tài khoản. Thêm chỉ mục mà không dùng chỉ làm chậm việc ghi.
- **Q4 không nhanh hơn** dù đọc ít khối hơn 5 lần. View phải cộng bút toán quỹ tiền mặt của mọi ngày để biết giao dịch thuộc chi nhánh nào, phần tính toán đó chỉ mục không giảm được. Vẫn giữ chỉ mục vì số khối đọc giảm rõ.

Cùng 4 chỉ mục đã có từ trước (IDX_CHI_NHANH_CN_CHA_ID và ba chỉ mục duy nhất theo hàm của CHI_NHANH, TAI_KHOAN, PHONG_TOA), lược đồ có 8 chỉ mục ngoài khóa chính và ràng buộc UNIQUE.

## Chạy lại

```bash
bash nap_va_do.sh      # trên máy chủ Oracle; nạp dữ liệu nếu chưa có, đo trước, tạo chỉ mục, đo sau
```

Script chỉ chạy trên DT08DEV. Dữ liệu nạp vào nằm lại vì bút toán không cho xóa (BR05). Chạy lại thì không nạp trùng.
