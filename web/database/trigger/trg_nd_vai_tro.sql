CREATE OR REPLACE TRIGGER trg_nd_vai_tro
    BEFORE INSERT OR UPDATE OF vt_id, kh_id, nv_id ON nguoi_dung
    FOR EACH ROW
DECLARE
    -- TRG_ND_VAI_TRO (Bảng 3.6): vai trò khớp loại người dùng (BR23). Người dùng gắn khách hàng có vai trò KHACH_HANG,
    -- người dùng gắn nhân viên có một trong ba vai trò GIAO_DICH_VIEN, KIEM_TOAN_VIEN, QUAN_TRI.
    -- Chạy khi backend thêm NGUOI_DUNG (UC05 bước 5, UC17 bước 2) và khi PKG_AUTH.doi_vai_tro đổi vai trò (UC17).
    -- Lỗi -20023 INVALID_REQUEST (contract/error-codes.md), backend trả 400 (UC17 2b).
    -- vt_id không có trong VAI_TRO thì để khóa ngoại của NGUOI_DUNG báo lỗi. Có cả kh_id và nv_id, hoặc không có cái nào,
    -- thì ràng buộc CHECK của NGUOI_DUNG báo lỗi.
    l_ma_vai_tro  vai_tro.ma_vai_tro%TYPE;
BEGIN
    SELECT MAX(ma_vai_tro) INTO l_ma_vai_tro FROM vai_tro WHERE vt_id = :NEW.vt_id;
    IF :NEW.kh_id IS NOT NULL AND l_ma_vai_tro <> 'KHACH_HANG' THEN
        RAISE_APPLICATION_ERROR(-20023, 'INVALID_REQUEST: người dùng của khách hàng chỉ có vai trò KHACH_HANG, không có '
            || l_ma_vai_tro || ' (BR23)');
    END IF;
    IF :NEW.nv_id IS NOT NULL AND l_ma_vai_tro NOT IN ('GIAO_DICH_VIEN', 'KIEM_TOAN_VIEN', 'QUAN_TRI') THEN
        RAISE_APPLICATION_ERROR(-20023, 'INVALID_REQUEST: người dùng của nhân viên có vai trò GIAO_DICH_VIEN, '
            || 'KIEM_TOAN_VIEN hoặc QUAN_TRI, không có ' || l_ma_vai_tro || ' (BR23)');
    END IF;
END;
/
