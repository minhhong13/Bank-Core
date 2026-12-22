CREATE OR REPLACE TRIGGER trg_kiem_toan_nguoi_dung
    AFTER INSERT OR UPDATE OR DELETE ON nguoi_dung
    FOR EACH ROW
DECLARE
    -- TRG_KIEM_TOAN_NGUOI_DUNG (Bảng 3.6): ghi NHAT_KY_KIEM_TOAN cho mọi thay đổi trên NGUOI_DUNG (BR16), bỏ qua cột
    -- mat_khau_hash (BR13). Đổi mật khẩu vẫn có dòng nhật ký vì PKG_AUTH tăng phien_ban_token cùng lúc (UC02).
    -- khoa_ban_ghi là nd_id. Lần đăng nhập sai cũng có dòng (so_lan_sai, khoa_den), ghi trong giao dịch tự trị của PKG_AUTH.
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
    cot_chuoi('ten_dang_nhap', :OLD.ten_dang_nhap, :NEW.ten_dang_nhap);
    cot_so('vt_id', :OLD.vt_id, :NEW.vt_id);
    cot_so('kh_id', :OLD.kh_id, :NEW.kh_id);
    cot_so('nv_id', :OLD.nv_id, :NEW.nv_id);
    cot_so('so_lan_sai', :OLD.so_lan_sai, :NEW.so_lan_sai);
    cot_chuoi('khoa_den', TO_CHAR(:OLD.khoa_den, c_dang_thoi_gian), TO_CHAR(:NEW.khoa_den, c_dang_thoi_gian));
    cot_so('phien_ban_token', :OLD.phien_ban_token, :NEW.phien_ban_token);
    cot_chuoi('trang_thai', :OLD.trang_thai, :NEW.trang_thai);
    IF l_so_cot > 0 THEN
        IF l_hanh_dong <> 'INSERT' THEN
            l_json_cu := l_cu.to_clob();
        END IF;
        IF l_hanh_dong <> 'DELETE' THEN
            l_json_moi := l_moi.to_clob();
        END IF;
        INSERT INTO nhat_ky_kiem_toan (ten_bang, khoa_ban_ghi, hanh_dong, gia_tri_cu, gia_tri_moi, nguoi_thuc_hien, thoi_gian)
        VALUES ('NGUOI_DUNG', TO_CHAR(NVL(:NEW.nd_id, :OLD.nd_id)), l_hanh_dong, l_json_cu, l_json_moi,
                SUBSTR(NVL(SYS_CONTEXT('USERENV', 'CLIENT_IDENTIFIER'), SYS_CONTEXT('USERENV', 'SESSION_USER')), 1, 60),
                CAST(SYSTIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh' AS TIMESTAMP));
    END IF;
END;
/
