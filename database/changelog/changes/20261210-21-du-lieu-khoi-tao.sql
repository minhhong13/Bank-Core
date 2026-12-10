--liquibase formatted sql

--changeset tv1:20261210-21-du-lieu-khoi-tao
--comment: Dữ liệu khởi tạo cho mọi môi trường: cây chi nhánh, quản trị viên, 6 tài khoản nội bộ, cấp quỹ (BR20, BR22).
-- Khớp từng con số với contract/seed-data.md. Ngày bắt đầu hoạt động là 2026-12-01 (ngày CAP_QUY),
-- chốt sổ bắt đầu từ ngày này (BR22). Mật khẩu demo của dung.pham là Demo1234, chỉ dùng cho môi trường học tập.
-- Mỗi giao dịch ghi mọi bút toán bằng một câu INSERT (BR01).
INSERT INTO chi_nhanh (ma_chi_nhanh, ten_chi_nhanh, dia_chi, cn_cha_id)
VALUES ('HSO01', 'Hội sở chính', 'Hoàn Kiếm, Hà Nội', NULL);

INSERT INTO chi_nhanh (ma_chi_nhanh, ten_chi_nhanh, dia_chi, cn_cha_id)
SELECT 'CN001', 'Chi nhánh Cầu Giấy', 'Cầu Giấy, Hà Nội', cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'HSO01';

INSERT INTO chi_nhanh (ma_chi_nhanh, ten_chi_nhanh, dia_chi, cn_cha_id)
SELECT 'CN002', 'Chi nhánh Đống Đa', 'Đống Đa, Hà Nội', cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'HSO01';

INSERT INTO nhan_vien (ma_nhan_vien, ho_ten, cn_id)
SELECT 'NV0001', 'Phạm Thị Dung', cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'HSO01';

INSERT INTO nguoi_dung (ten_dang_nhap, mat_khau_hash, vt_id, nv_id)
SELECT 'dung.pham', '$2a$10$hzsWnawpgPC/.BfbFgwSNuAvrPfdUZwan2q5NlHNPDaXhFW1f4Um2', vt.vt_id, nv.nv_id
FROM vai_tro vt CROSS JOIN nhan_vien nv
WHERE vt.ma_vai_tro = 'QUAN_TRI' AND nv.ma_nhan_vien = 'NV0001';

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '9001000001', NULL, 'QUY_TIEN_MAT', l.ltk_id, c.cn_id, TIMESTAMP '2026-12-01 07:00:00'
FROM loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE l.ma_loai = 'NOI_BO' AND c.ma_chi_nhanh = 'HSO01';

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '9001000002', NULL, 'THU_PHI', l.ltk_id, c.cn_id, TIMESTAMP '2026-12-01 07:00:00'
FROM loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE l.ma_loai = 'NOI_BO' AND c.ma_chi_nhanh = 'HSO01';

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '9001000003', NULL, 'CHI_LAI', l.ltk_id, c.cn_id, TIMESTAMP '2026-12-01 07:00:00'
FROM loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE l.ma_loai = 'NOI_BO' AND c.ma_chi_nhanh = 'HSO01';

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '9001000004', NULL, 'NGUON_VON', l.ltk_id, c.cn_id, TIMESTAMP '2026-12-01 07:00:00'
FROM loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE l.ma_loai = 'NOI_BO' AND c.ma_chi_nhanh = 'HSO01';

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '9002000001', NULL, 'QUY_TIEN_MAT', l.ltk_id, c.cn_id, TIMESTAMP '2026-12-01 07:00:00'
FROM loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE l.ma_loai = 'NOI_BO' AND c.ma_chi_nhanh = 'CN001';

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '9003000001', NULL, 'QUY_TIEN_MAT', l.ltk_id, c.cn_id, TIMESTAMP '2026-12-01 07:00:00'
FROM loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE l.ma_loai = 'NOI_BO' AND c.ma_chi_nhanh = 'CN002';

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT 'CAPQUY-20261201-HSO01', 'CAP_QUY', 2000000000, 'Cap quy ban dau', nd_id, TIMESTAMP '2026-12-01 07:30:00', DATE '2026-12-01', NULL
FROM nguoi_dung WHERE ten_dang_nhap = 'dung.pham';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '9001000001' AS so_tk, 'NO' AS loai, 2000000000 AS so_tien, -2000000000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '9001000004', 'CO', 2000000000, 2000000000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = 'CAPQUY-20261201-HSO01';

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT 'CAPQUY-20261201-CN001', 'CAP_QUY', 1000000000, 'Cap quy ban dau', nd_id, TIMESTAMP '2026-12-01 07:31:00', DATE '2026-12-01', NULL
FROM nguoi_dung WHERE ten_dang_nhap = 'dung.pham';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '9002000001' AS so_tk, 'NO' AS loai, 1000000000 AS so_tien, -1000000000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '9001000004', 'CO', 1000000000, 3000000000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = 'CAPQUY-20261201-CN001';

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT 'CAPQUY-20261201-CN002', 'CAP_QUY', 1000000000, 'Cap quy ban dau', nd_id, TIMESTAMP '2026-12-01 07:32:00', DATE '2026-12-01', NULL
FROM nguoi_dung WHERE ten_dang_nhap = 'dung.pham';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '9003000001' AS so_tk, 'NO' AS loai, 1000000000 AS so_tien, -1000000000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '9001000004', 'CO', 1000000000, 4000000000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = 'CAPQUY-20261201-CN002';

-- so_du là dữ liệu phi chuẩn hóa: đặt đúng bằng tổng bút toán (Có cộng, Nợ trừ), như PKG_GIAO_DICH sẽ làm.
UPDATE tai_khoan t
SET so_du = (SELECT NVL(SUM(CASE b.loai_but_toan WHEN 'CO' THEN b.so_tien ELSE -b.so_tien END), 0)
             FROM but_toan b WHERE b.tk_id = t.tk_id)
WHERE t.so_tai_khoan IN ('9001000001', '9001000002', '9001000003', '9001000004', '9002000001', '9003000001');
--rollback DELETE FROM but_toan WHERE gd_id IN (SELECT gd_id FROM giao_dich WHERE ma_tham_chieu LIKE 'CAPQUY-20261201-%');
--rollback DELETE FROM giao_dich WHERE ma_tham_chieu LIKE 'CAPQUY-20261201-%';
--rollback DELETE FROM tai_khoan WHERE so_tai_khoan IN ('9001000001', '9001000002', '9001000003', '9001000004', '9002000001', '9003000001');
--rollback DELETE FROM lich_su_dang_nhap WHERE nd_id IN (SELECT nd_id FROM nguoi_dung WHERE ten_dang_nhap IN ('dung.pham'));
--rollback DELETE FROM nguoi_dung WHERE ten_dang_nhap IN ('dung.pham');
--rollback DELETE FROM nhan_vien WHERE ma_nhan_vien = 'NV0001';
--rollback DELETE FROM chi_nhanh WHERE ma_chi_nhanh IN ('CN001', 'CN002');
--rollback DELETE FROM chi_nhanh WHERE ma_chi_nhanh = 'HSO01';
