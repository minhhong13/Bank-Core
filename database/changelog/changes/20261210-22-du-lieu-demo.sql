--liquibase formatted sql

--changeset tv1:20261210-22-du-lieu-demo context:demo
--comment: Dữ liệu demo cố định theo contract/seed-data.md: 2 nhân viên, 5 khách hàng, 3 người dùng, 7 tài khoản, 10 giao dịch.
-- Khớp từng con số với contract/seed-data.md. Mật khẩu demo của mọi người dùng là Demo1234.
-- Giao dịch viên binh.tran ở CN001 nên mọi lần nạp, rút đối ứng với quỹ CN001 (nap_tien, rut_tien trong Bảng 4.1).
-- Nạp vào tài khoản của chi nhánh khác được phép (ngoại lệ của BR14).
INSERT INTO nhan_vien (ma_nhan_vien, ho_ten, cn_id)
SELECT 'NV0002', 'Trần Thị Bình', cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001';

INSERT INTO nhan_vien (ma_nhan_vien, ho_ten, cn_id)
SELECT 'NV0003', 'Lê Văn Cường', cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'HSO01';

INSERT INTO khach_hang (ho_ten, ngay_sinh, so_cccd, so_dien_thoai, email, dia_chi, cn_quan_ly_id, ngay_tao)
SELECT 'Nguyễn Văn An', DATE '1999-05-20', '001099000123', '0900000001', 'an@example.com', 'Đống Đa, Hà Nội', cn_id, TIMESTAMP '2026-12-01 08:00:00'
FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001';

INSERT INTO khach_hang (ho_ten, ngay_sinh, so_cccd, so_dien_thoai, email, dia_chi, cn_quan_ly_id, ngay_tao)
SELECT 'Trần Thị Hoa', DATE '1998-08-15', '001198000456', '0900000002', 'hoa@example.com', 'Cầu Giấy, Hà Nội', cn_id, TIMESTAMP '2026-12-01 08:05:00'
FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001';

INSERT INTO khach_hang (ho_ten, ngay_sinh, so_cccd, so_dien_thoai, email, dia_chi, cn_quan_ly_id, ngay_tao)
SELECT 'Lê Minh Khang', DATE '2000-01-10', '001200000789', '0900000003', 'khang@example.com', 'Ba Đình, Hà Nội', cn_id, TIMESTAMP '2026-12-01 08:10:00'
FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001';

INSERT INTO khach_hang (ho_ten, ngay_sinh, so_cccd, so_dien_thoai, email, dia_chi, cn_quan_ly_id, ngay_tao)
SELECT 'Phạm Thu Trang', DATE '1997-11-02', '001197001234', '0900000004', 'trang@example.com', 'Đống Đa, Hà Nội', cn_id, TIMESTAMP '2026-12-01 08:15:00'
FROM chi_nhanh WHERE ma_chi_nhanh = 'CN002';

INSERT INTO khach_hang (ho_ten, ngay_sinh, so_cccd, so_dien_thoai, email, dia_chi, cn_quan_ly_id, ngay_tao)
SELECT 'Hoàng Đức Minh', DATE '1995-03-25', '001095005678', '0900000005', 'minh@example.com', 'Hai Bà Trưng, Hà Nội', cn_id, TIMESTAMP '2026-12-01 08:20:00'
FROM chi_nhanh WHERE ma_chi_nhanh = 'CN002';

INSERT INTO nguoi_dung (ten_dang_nhap, mat_khau_hash, vt_id, nv_id)
SELECT 'binh.tran', '$2a$10$DwwIDFeIU2WTd4ChaezrpuXbZYNHVDpVbiKqL1REtATxwNwILcHhS', vt.vt_id, nv.nv_id
FROM vai_tro vt CROSS JOIN nhan_vien nv
WHERE vt.ma_vai_tro = 'GIAO_DICH_VIEN' AND nv.ma_nhan_vien = 'NV0002';

INSERT INTO nguoi_dung (ten_dang_nhap, mat_khau_hash, vt_id, nv_id)
SELECT 'cuong.le', '$2a$10$agMM1PM805ORx93IF/onMu0GtGcaAQsH7XkPTroJT2aBdcBYt6kl2', vt.vt_id, nv.nv_id
FROM vai_tro vt CROSS JOIN nhan_vien nv
WHERE vt.ma_vai_tro = 'KIEM_TOAN_VIEN' AND nv.ma_nhan_vien = 'NV0003';

INSERT INTO nguoi_dung (ten_dang_nhap, mat_khau_hash, vt_id, kh_id)
SELECT 'an.nguyen', '$2a$10$wXOjxznHFATWOGAjLNj00OUMdpW2GPXiVqAdAM8A0jFcmx/9j3XTC', vt.vt_id, kh.kh_id
FROM vai_tro vt CROSS JOIN khach_hang kh
WHERE vt.ma_vai_tro = 'KHACH_HANG' AND kh.so_cccd = '001099000123';

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '1002000001', kh.kh_id, NULL, l.ltk_id, c.cn_id, TIMESTAMP '2026-12-01 08:30:00'
FROM khach_hang kh CROSS JOIN loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE kh.so_cccd = '001099000123' AND l.ma_loai = 'THANH_TOAN' AND c.ma_chi_nhanh = 'CN001';

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '1002000002', kh.kh_id, NULL, l.ltk_id, c.cn_id, TIMESTAMP '2026-12-01 08:35:00'
FROM khach_hang kh CROSS JOIN loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE kh.so_cccd = '001198000456' AND l.ma_loai = 'THANH_TOAN' AND c.ma_chi_nhanh = 'CN001';

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '1002000003', kh.kh_id, NULL, l.ltk_id, c.cn_id, TIMESTAMP '2026-12-01 08:40:00'
FROM khach_hang kh CROSS JOIN loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE kh.so_cccd = '001200000789' AND l.ma_loai = 'THANH_TOAN' AND c.ma_chi_nhanh = 'CN001';

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '1003000001', kh.kh_id, NULL, l.ltk_id, c.cn_id, TIMESTAMP '2026-12-01 08:45:00'
FROM khach_hang kh CROSS JOIN loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE kh.so_cccd = '001197001234' AND l.ma_loai = 'THANH_TOAN' AND c.ma_chi_nhanh = 'CN002';

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '1003000002', kh.kh_id, NULL, l.ltk_id, c.cn_id, TIMESTAMP '2026-12-01 08:50:00'
FROM khach_hang kh CROSS JOIN loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE kh.so_cccd = '001095005678' AND l.ma_loai = 'THANH_TOAN' AND c.ma_chi_nhanh = 'CN002';

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '2002000001', kh.kh_id, NULL, l.ltk_id, c.cn_id, TIMESTAMP '2026-12-01 09:30:00'
FROM khach_hang kh CROSS JOIN loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE kh.so_cccd = '001099000123' AND l.ma_loai = 'TIET_KIEM' AND c.ma_chi_nhanh = 'CN001';

-- Lãi suất chốt khi mở: dòng cùng kỳ hạn có hieu_luc_tu lớn nhất không vượt ngày mở (BR19).
INSERT INTO tiet_kiem (tk_id, bls_id, ngay_dao_han)
SELECT t.tk_id, b.bls_id, ADD_MONTHS(DATE '2026-12-01', 1)
FROM tai_khoan t CROSS JOIN bieu_lai_suat b
WHERE t.so_tai_khoan = '2002000001' AND b.ky_han_thang = 1
  AND b.hieu_luc_tu = (SELECT MAX(hieu_luc_tu) FROM bieu_lai_suat
                       WHERE ky_han_thang = 1 AND hieu_luc_tu <= DATE '2026-12-01');

INSERT INTO tai_khoan (so_tai_khoan, kh_id, muc_dich_noi_bo, ltk_id, cn_id, ngay_mo)
SELECT '2002000002', kh.kh_id, NULL, l.ltk_id, c.cn_id, TIMESTAMP '2026-12-02 10:00:00'
FROM khach_hang kh CROSS JOIN loai_tai_khoan l CROSS JOIN chi_nhanh c
WHERE kh.so_cccd = '001198000456' AND l.ma_loai = 'TIET_KIEM' AND c.ma_chi_nhanh = 'CN001';

-- Lãi suất chốt khi mở: dòng cùng kỳ hạn có hieu_luc_tu lớn nhất không vượt ngày mở (BR19).
INSERT INTO tiet_kiem (tk_id, bls_id, ngay_dao_han)
SELECT t.tk_id, b.bls_id, ADD_MONTHS(DATE '2026-12-02', 6)
FROM tai_khoan t CROSS JOIN bieu_lai_suat b
WHERE t.so_tai_khoan = '2002000002' AND b.ky_han_thang = 6
  AND b.hieu_luc_tu = (SELECT MAX(hieu_luc_tu) FROM bieu_lai_suat
                       WHERE ky_han_thang = 6 AND hieu_luc_tu <= DATE '2026-12-02');

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT '00000000-0000-4000-8000-000000000001', 'NAP_TIEN', 20000000, 'Nop tien mat', nd_id, TIMESTAMP '2026-12-01 09:00:00', DATE '2026-12-01', (SELECT cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001')
FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '9002000001' AS so_tk, 'NO' AS loai, 20000000 AS so_tien, -1020000000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '1002000001', 'CO', 20000000, 20000000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = '00000000-0000-4000-8000-000000000001';

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT '00000000-0000-4000-8000-000000000002', 'NAP_TIEN', 15000000, 'Nop tien mat', nd_id, TIMESTAMP '2026-12-01 09:05:00', DATE '2026-12-01', (SELECT cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001')
FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '9002000001' AS so_tk, 'NO' AS loai, 15000000 AS so_tien, -1035000000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '1002000002', 'CO', 15000000, 15000000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = '00000000-0000-4000-8000-000000000002';

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT '00000000-0000-4000-8000-000000000003', 'NAP_TIEN', 5000000, 'Nop tien mat', nd_id, TIMESTAMP '2026-12-01 09:10:00', DATE '2026-12-01', (SELECT cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001')
FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '9002000001' AS so_tk, 'NO' AS loai, 5000000 AS so_tien, -1040000000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '1002000003', 'CO', 5000000, 5000000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = '00000000-0000-4000-8000-000000000003';

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT '00000000-0000-4000-8000-000000000004', 'NAP_TIEN', 30000000, 'Nop tien mat', nd_id, TIMESTAMP '2026-12-01 09:15:00', DATE '2026-12-01', (SELECT cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001')
FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '9002000001' AS so_tk, 'NO' AS loai, 30000000 AS so_tien, -1070000000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '1003000001', 'CO', 30000000, 30000000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = '00000000-0000-4000-8000-000000000004';

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT '00000000-0000-4000-8000-000000000005', 'NAP_TIEN', 8000000, 'Nop tien mat', nd_id, TIMESTAMP '2026-12-01 09:20:00', DATE '2026-12-01', (SELECT cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001')
FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '9002000001' AS so_tk, 'NO' AS loai, 8000000 AS so_tien, -1078000000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '1003000002', 'CO', 8000000, 8000000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = '00000000-0000-4000-8000-000000000005';

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT '00000000-0000-4000-8000-000000000006', 'NAP_TIEN', 10000000, 'Tien gui tiet kiem ban dau', nd_id, TIMESTAMP '2026-12-01 09:30:00', DATE '2026-12-01', (SELECT cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001')
FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '9002000001' AS so_tk, 'NO' AS loai, 10000000 AS so_tien, -1088000000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '2002000001', 'CO', 10000000, 10000000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = '00000000-0000-4000-8000-000000000006';

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT '00000000-0000-4000-8000-000000000007', 'NAP_TIEN', 20000000, 'Tien gui tiet kiem ban dau', nd_id, TIMESTAMP '2026-12-02 10:00:00', DATE '2026-12-02', (SELECT cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001')
FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '9002000001' AS so_tk, 'NO' AS loai, 20000000 AS so_tien, -1108000000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '2002000002', 'CO', 20000000, 20000000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = '00000000-0000-4000-8000-000000000007';

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT '00000000-0000-4000-8000-000000000008', 'CHUYEN_TIEN', 2000000, 'Tien an trua', nd_id, TIMESTAMP '2026-12-02 14:00:00', DATE '2026-12-02', NULL
FROM nguoi_dung WHERE ten_dang_nhap = 'an.nguyen';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '1002000001' AS so_tk, 'NO' AS loai, 2000000 AS so_tien, 18000000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '1003000001', 'CO', 2000000, 32000000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = '00000000-0000-4000-8000-000000000008';

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT '00000000-0000-4000-8000-000000000009', 'CHUYEN_TIEN', 1500000, 'Chuyen tien tai quay', nd_id, TIMESTAMP '2026-12-03 09:30:00', DATE '2026-12-03', (SELECT cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001')
FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '1002000002' AS so_tk, 'NO' AS loai, 1500000 AS so_tien, 13500000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '1002000003', 'CO', 1500000, 6500000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = '00000000-0000-4000-8000-000000000009';

INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nguoi_thuc_hien_id, thoi_gian, ngay_hach_toan, cn_thuc_hien_id)
SELECT '00000000-0000-4000-8000-000000000010', 'RUT_TIEN', 500000, 'Rut tien mat', nd_id, TIMESTAMP '2026-12-03 11:00:00', DATE '2026-12-03', (SELECT cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001')
FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';

INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
SELECT g.gd_id, x.dong, t.tk_id, x.loai, x.so_tien, x.so_du_sau
FROM giao_dich g
CROSS JOIN (
    SELECT 1 AS dong, '1002000003' AS so_tk, 'NO' AS loai, 500000 AS so_tien, 6000000 AS so_du_sau FROM dual
    UNION ALL
    SELECT 2, '9002000001', 'CO', 500000, -1107500000 FROM dual
) x
JOIN tai_khoan t ON t.so_tai_khoan = x.so_tk
WHERE g.ma_tham_chieu = '00000000-0000-4000-8000-000000000010';

-- so_du là dữ liệu phi chuẩn hóa: đặt đúng bằng tổng bút toán (Có cộng, Nợ trừ), như PKG_GIAO_DICH sẽ làm.
UPDATE tai_khoan t
SET so_du = (SELECT NVL(SUM(CASE b.loai_but_toan WHEN 'CO' THEN b.so_tien ELSE -b.so_tien END), 0)
             FROM but_toan b WHERE b.tk_id = t.tk_id)
WHERE t.so_tai_khoan IN ('9001000001', '9001000002', '9001000003', '9001000004', '9002000001', '9003000001', '1002000001', '1002000002', '1002000003', '1003000001', '1003000002', '2002000001', '2002000002');
--rollback DELETE FROM but_toan WHERE gd_id IN (SELECT gd_id FROM giao_dich WHERE ma_tham_chieu LIKE '00000000-0000-4000-8000-%');
--rollback DELETE FROM giao_dich WHERE ma_tham_chieu LIKE '00000000-0000-4000-8000-%';
--rollback DELETE FROM tiet_kiem WHERE tk_id IN (SELECT tk_id FROM tai_khoan WHERE so_tai_khoan IN ('2002000001', '2002000002'));
--rollback DELETE FROM tai_khoan WHERE so_tai_khoan IN ('1002000001', '1002000002', '1002000003', '1003000001', '1003000002', '2002000001', '2002000002');
--rollback DELETE FROM lich_su_dang_nhap WHERE nd_id IN (SELECT nd_id FROM nguoi_dung WHERE ten_dang_nhap IN ('binh.tran', 'cuong.le', 'an.nguyen'));
--rollback DELETE FROM nguoi_dung WHERE ten_dang_nhap IN ('binh.tran', 'cuong.le', 'an.nguyen');
--rollback DELETE FROM khach_hang WHERE so_cccd IN ('001099000123', '001198000456', '001200000789', '001197001234', '001095005678');
--rollback DELETE FROM nhan_vien WHERE ma_nhan_vien IN ('NV0002', 'NV0003');
--rollback UPDATE tai_khoan t SET so_du = (SELECT NVL(SUM(CASE b.loai_but_toan WHEN 'CO' THEN b.so_tien ELSE -b.so_tien END), 0) FROM but_toan b WHERE b.tk_id = t.tk_id) WHERE t.so_tai_khoan IN ('9001000001', '9001000002', '9001000003', '9001000004', '9002000001', '9003000001');
