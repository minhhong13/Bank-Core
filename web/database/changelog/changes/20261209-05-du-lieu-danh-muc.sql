--liquibase formatted sql

--changeset tv1:20261209-05-du-lieu-danh-muc
--comment: Dữ liệu danh mục cần ở mọi môi trường (không phải dữ liệu demo). Các con số hạn mức, phí, lãi suất là giá trị giả định – nhóm chốt lại rồi sửa bằng changeset mới.
INSERT INTO vai_tro (ma_vai_tro, mo_ta) VALUES ('KHACH_HANG',     'Khách hàng dùng app Android');
INSERT INTO vai_tro (ma_vai_tro, mo_ta) VALUES ('GIAO_DICH_VIEN', 'Nhân viên quầy tại chi nhánh');
INSERT INTO vai_tro (ma_vai_tro, mo_ta) VALUES ('KIEM_TOAN_VIEN', 'Chỉ đọc: nhật ký, đối soát, báo cáo');
INSERT INTO vai_tro (ma_vai_tro, mo_ta) VALUES ('QUAN_TRI',       'Quản trị người dùng, cấu hình, chốt sổ');

-- Thanh toán: giữ tối thiểu 50.000 đ; tối đa 500 triệu mỗi giao dịch, 1 tỷ mỗi ngày; miễn phí chuyển (kịch bản demo, BR17).
INSERT INTO loai_tai_khoan (ma_loai, ten_loai, so_du_toi_thieu, han_muc_moi_gd, han_muc_ngay, phi_chuyen_tien)
VALUES ('THANH_TOAN', 'Tài khoản thanh toán', 50000, 500000000, 1000000000, 0);
-- Tiết kiệm: gửi ban đầu tối thiểu 1 triệu (BR19); không rút lẻ, không chuyển đi nên không cần hạn mức.
INSERT INTO loai_tai_khoan (ma_loai, ten_loai, so_du_toi_thieu, han_muc_moi_gd, han_muc_ngay, phi_chuyen_tien)
VALUES ('TIET_KIEM', 'Tài khoản tiết kiệm có kỳ hạn', 1000000, NULL, NULL, 0);
-- Nội bộ: quỹ tiền mặt, thu phí, chi lãi, nguồn vốn; không giới hạn.
INSERT INTO loai_tai_khoan (ma_loai, ten_loai, so_du_toi_thieu, han_muc_moi_gd, han_muc_ngay, phi_chuyen_tien)
VALUES ('NOI_BO', 'Tài khoản nội bộ', 0, NULL, NULL, 0);

INSERT INTO bieu_lai_suat (ky_han_thang, lai_suat_nam, hieu_luc_tu) VALUES (1,  3.00, DATE '2026-11-01');
INSERT INTO bieu_lai_suat (ky_han_thang, lai_suat_nam, hieu_luc_tu) VALUES (3,  3.50, DATE '2026-11-01');
INSERT INTO bieu_lai_suat (ky_han_thang, lai_suat_nam, hieu_luc_tu) VALUES (6,  5.50, DATE '2026-11-01');
INSERT INTO bieu_lai_suat (ky_han_thang, lai_suat_nam, hieu_luc_tu) VALUES (12, 6.00, DATE '2026-11-01');
--rollback DELETE FROM bieu_lai_suat; DELETE FROM loai_tai_khoan; DELETE FROM vai_tro;
