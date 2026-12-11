CREATE OR REPLACE TRIGGER trg_kiem_toan_tai_khoan
    AFTER INSERT OR UPDATE OR DELETE ON tai_khoan
    FOR EACH ROW
DECLARE
    -- TRG_KIEM_TOAN_TAI_KHOAN (Bảng 3.6): ghi NHAT_KY_KIEM_TOAN cho mọi thay đổi trên TAI_KHOAN, gồm số dư và
    -- trạng thái (BR16). khoa_ban_ghi là tk_id. Mỗi giao dịch ghi một dòng cho từng tài khoản đổi số dư.
    -- Thêm dòng: gia_tri_moi có đủ các cột. Xóa dòng: gia_tri_cu có đủ các cột. Sửa: chỉ các cột đổi giá trị, giá trị
    -- cũ ở gia_tri_cu, giá trị mới ở gia_tri_moi. Câu UPDATE không làm đổi giá trị nào thì không ghi.
    -- Người thực hiện là CLIENT_IDENTIFIER (tên đăng nhập, PKG_AUTH.dat_phien đặt), trống thì là tài khoản CSDL
    -- (Bảng A.14). thoi_gian theo giờ Việt Nam như các thời điểm package ghi (BR24).
    -- Dòng nhật ký nằm trong cùng giao dịch với thay đổi, giao dịch bị hủy thì dòng nhật ký cũng không còn.
    c_dang_thoi_gian  CONSTANT VARCHAR2(30) := 'YYYY-MM-DD"T"HH24:MI:SS.FF6';
    l_hanh_dong       VARCHAR2(10);
    l_so_cot          PLS_INTEGER := 0;
    l_cu              JSON_OBJECT_T := JSON_OBJECT_T();
    l_moi             JSON_OBJECT_T := JSON_OBJECT_T();
    l_json_cu         CLOB;
    l_json_moi        CLOB;

    -- Đưa một cột kiểu chuỗi vào gia_tri_cu, gia_tri_moi theo hành động. Với UPDATE chỉ đưa khi giá trị đổi,
    -- so sánh có tính NULL. Cột ngày giờ đổi sang chuỗi trước khi gọi.
    PROCEDURE cot_chuoi(
        p_ten  IN VARCHAR2,
        p_cu   IN VARCHAR2,
        p_moi  IN VARCHAR2
    ) IS
    BEGIN
        IF l_hanh_dong = 'UPDATE' AND (p_cu = p_moi OR (p_cu IS NULL AND p_moi IS NULL)) THEN
            RETURN;
        END IF;
        l_so_cot := l_so_cot + 1;
        IF l_hanh_dong <> 'INSERT' THEN
            IF p_cu IS NULL THEN
                l_cu.put_null(p_ten);
            ELSE
                l_cu.put(p_ten, p_cu);
            END IF;
        END IF;
        IF l_hanh_dong <> 'DELETE' THEN
            IF p_moi IS NULL THEN
                l_moi.put_null(p_ten);
            ELSE
                l_moi.put(p_ten, p_moi);
            END IF;
        END IF;
    END cot_chuoi;

    -- Như cot_chuoi cho cột số, để JSON giữ kiểu số
    PROCEDURE cot_so(
        p_ten  IN VARCHAR2,
        p_cu   IN NUMBER,
        p_moi  IN NUMBER
    ) IS
    BEGIN
        IF l_hanh_dong = 'UPDATE' AND (p_cu = p_moi OR (p_cu IS NULL AND p_moi IS NULL)) THEN
            RETURN;
        END IF;
        l_so_cot := l_so_cot + 1;
        IF l_hanh_dong <> 'INSERT' THEN
            IF p_cu IS NULL THEN
                l_cu.put_null(p_ten);
            ELSE
                l_cu.put(p_ten, p_cu);
            END IF;
        END IF;
        IF l_hanh_dong <> 'DELETE' THEN
            IF p_moi IS NULL THEN
                l_moi.put_null(p_ten);
            ELSE
                l_moi.put(p_ten, p_moi);
            END IF;
        END IF;
    END cot_so;
BEGIN
    l_hanh_dong := CASE WHEN INSERTING THEN 'INSERT' WHEN UPDATING THEN 'UPDATE' ELSE 'DELETE' END;
    cot_chuoi('so_tai_khoan', :OLD.so_tai_khoan, :NEW.so_tai_khoan);
    cot_so('kh_id', :OLD.kh_id, :NEW.kh_id);
    cot_chuoi('muc_dich_noi_bo', :OLD.muc_dich_noi_bo, :NEW.muc_dich_noi_bo);
    cot_so('ltk_id', :OLD.ltk_id, :NEW.ltk_id);
    cot_so('cn_id', :OLD.cn_id, :NEW.cn_id);
    cot_so('so_du', :OLD.so_du, :NEW.so_du);
    cot_chuoi('tien_te', :OLD.tien_te, :NEW.tien_te);
    cot_chuoi('trang_thai', :OLD.trang_thai, :NEW.trang_thai);
    cot_chuoi('ngay_mo', TO_CHAR(:OLD.ngay_mo, c_dang_thoi_gian), TO_CHAR(:NEW.ngay_mo, c_dang_thoi_gian));
    cot_chuoi('ngay_dong', TO_CHAR(:OLD.ngay_dong, c_dang_thoi_gian), TO_CHAR(:NEW.ngay_dong, c_dang_thoi_gian));
    IF l_so_cot > 0 THEN
        IF l_hanh_dong <> 'INSERT' THEN
            l_json_cu := l_cu.to_clob();
        END IF;
        IF l_hanh_dong <> 'DELETE' THEN
            l_json_moi := l_moi.to_clob();
        END IF;
        INSERT INTO nhat_ky_kiem_toan (ten_bang, khoa_ban_ghi, hanh_dong, gia_tri_cu, gia_tri_moi, nguoi_thuc_hien, thoi_gian)
        VALUES ('TAI_KHOAN', TO_CHAR(NVL(:NEW.tk_id, :OLD.tk_id)), l_hanh_dong, l_json_cu, l_json_moi,
                SUBSTR(NVL(SYS_CONTEXT('USERENV', 'CLIENT_IDENTIFIER'), SYS_CONTEXT('USERENV', 'SESSION_USER')), 1, 60),
                CAST(SYSTIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh' AS TIMESTAMP));
    END IF;
END;
/
