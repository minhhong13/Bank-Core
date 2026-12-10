--liquibase formatted sql

--changeset tv1:20261210-22-xoa-du-lieu-seed-cu splitStatements:false endDelimiter:/
--comment: Xóa dữ liệu seed cũ nếu có, để đổi kiểu khóa ở changeset 23 và nạp lại seed theo tên cột mới ở 25, 26.
-- Hai changeset seed cũ (20261210-21-du-lieu-khoi-tao, 20261210-22-du-lieu-demo) dùng tên cột cũ, chưa từng nằm trong
-- db.changelog-master.yaml trên main, nhưng có thể đã chạy trên DT08DEV hoặc FREEPDB1 từ máy TV1. File của chúng đã bỏ.
-- Oracle chỉ cho giảm độ chính xác NUMBER khi cột rỗng (ORA-01440), nên GIAO_DICH và BUT_TOAN phải rỗng trước changeset 23.
-- Xóa theo khóa nghiệp vụ của bộ seed. CSDL chưa có seed thì không xóa gì. Bảng nào rỗng sau khi xóa thì identity
-- đếm lại từ 1, để seed nạp lại có đúng id và số tài khoản như contract/seed-data.md.
-- Khi hoàn tác, dữ liệu đã xóa không được khôi phục: seed được nạp lại ở changeset 25, 26.
DECLARE
    PROCEDURE dem_lai_tu_1(p_bang VARCHAR2, p_cot VARCHAR2) IS
        l_so_dong NUMBER;
    BEGIN
        EXECUTE IMMEDIATE 'SELECT COUNT(*) FROM ' || p_bang INTO l_so_dong;
        IF l_so_dong = 0 THEN
            EXECUTE IMMEDIATE 'ALTER TABLE ' || p_bang || ' MODIFY ' || p_cot
                || ' GENERATED ALWAYS AS IDENTITY (START WITH 1)';
        END IF;
    END dem_lai_tu_1;
BEGIN
    DELETE FROM but_toan
     WHERE gd_id IN (SELECT gd_id FROM giao_dich
                      WHERE ma_tham_chieu LIKE 'CAPQUY-20261201-%'
                         OR ma_tham_chieu LIKE '00000000-0000-4000-8000-%');
    DELETE FROM giao_dich
     WHERE ma_tham_chieu LIKE 'CAPQUY-20261201-%'
        OR ma_tham_chieu LIKE '00000000-0000-4000-8000-%';
    DELETE FROM tiet_kiem WHERE tk_id IN (SELECT tk_id FROM tai_khoan WHERE so_tai_khoan IN ('9001000001',
        '9001000002', '9001000003', '9001000004', '9002000001', '9003000001', '1002000001', '1002000002',
        '1002000003', '1003000001', '1003000002', '2002000001', '2002000002'));
    DELETE FROM tai_khoan WHERE so_tai_khoan IN ('9001000001', '9001000002', '9001000003', '9001000004',
        '9002000001', '9003000001', '1002000001', '1002000002', '1002000003', '1003000001', '1003000002',
        '2002000001', '2002000002');
    DELETE FROM lich_su_dang_nhap
     WHERE nd_id IN (SELECT nd_id FROM nguoi_dung WHERE ten_dang_nhap IN ('dung.pham', 'binh.tran', 'cuong.le', 'an.nguyen'));
    DELETE FROM nguoi_dung WHERE ten_dang_nhap IN ('dung.pham', 'binh.tran', 'cuong.le', 'an.nguyen');
    DELETE FROM khach_hang WHERE so_cccd IN ('001099000123', '001198000456', '001200000789', '001197001234',
        '001095005678');
    DELETE FROM nhan_vien WHERE ma_nhan_vien IN ('NV0001', 'NV0002', 'NV0003');
    DELETE FROM chi_nhanh WHERE ma_chi_nhanh IN ('CN001', 'CN002');
    DELETE FROM chi_nhanh WHERE ma_chi_nhanh = 'HSO01';
    dem_lai_tu_1('giao_dich', 'gd_id');
    dem_lai_tu_1('tai_khoan', 'tk_id');
    dem_lai_tu_1('nguoi_dung', 'nd_id');
    dem_lai_tu_1('khach_hang', 'kh_id');
    dem_lai_tu_1('nhan_vien', 'nv_id');
    dem_lai_tu_1('chi_nhanh', 'cn_id');
END;
/
--rollback SELECT 1 FROM dual
