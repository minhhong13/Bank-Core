--liquibase formatted sql

--changeset tv1:20261227-52-chi-muc
--comment: 4 chỉ mục phục vụ truy vấn (Bảng 3.6), chọn sau khi đo trước và sau trên 200.096 giao dịch, 400.192 bút toán.
-- Số liệu và kế hoạch thực thi ở database/explain/. Chỉ mục hàm cho tài khoản đang hoạt động (dự kiến ở Bảng 3.6) đã đo
-- nhưng Oracle không dùng nên không tạo. IF NOT EXISTS: DT08DEV đã có sẵn 4 chỉ mục này từ lúc đo.
-- Sao kê theo tài khoản (UC04), hạn mức trong ngày (BR07), số dư cuối ngày của từng tài khoản (UC19)
CREATE INDEX IF NOT EXISTS idx_but_toan_tk_id_gd_id ON but_toan (tk_id, gd_id);
-- Covering: danh sách tài khoản của một khách chỉ đọc chỉ mục, không đọc bảng (UC03)
CREATE INDEX IF NOT EXISTS idx_tai_khoan_kh_id_trang_thai_so_tai_khoan_so_du ON tai_khoan (kh_id, trang_thai, so_tai_khoan, so_du);
-- Báo cáo theo ngày hạch toán (UC16)
CREATE INDEX IF NOT EXISTS idx_giao_dich_ngay_hach_toan_loai_gd ON giao_dich (ngay_hach_toan, loai_gd);
-- Lọc nhật ký kiểm toán theo bảng và khoảng thời gian (UC14)
CREATE INDEX IF NOT EXISTS idx_nhat_ky_kiem_toan_ten_bang_thoi_gian ON nhat_ky_kiem_toan (ten_bang, thoi_gian);
--rollback DROP INDEX idx_nhat_ky_kiem_toan_ten_bang_thoi_gian;
--rollback DROP INDEX idx_giao_dich_ngay_hach_toan_loai_gd;
--rollback DROP INDEX idx_tai_khoan_kh_id_trang_thai_so_tai_khoan_so_du;
--rollback DROP INDEX idx_but_toan_tk_id_gd_id;
