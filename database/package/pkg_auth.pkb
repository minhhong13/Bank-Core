CREATE OR REPLACE PACKAGE BODY pkg_auth AS
    -- Thân thật của PKG_AUTH, thay bản stub M1. Phần khai báo (pkg_auth.pks) giữ nguyên.
    -- Thời điểm khóa đăng nhập (khoa_den) tính theo giờ Việt Nam như BR24, nên không phụ thuộc múi giờ của phiên Java.
    -- Chỉ phần ghi đăng nhập thất bại tự COMMIT, trong giao dịch tự trị (BR25). Các thủ tục khác để backend COMMIT.

    c_ngu_canh         CONSTANT VARCHAR2(30) := 'CTX_NGAN_HANG';
    c_so_lan_sai_khoa  CONSTANT PLS_INTEGER := 5;     -- BR12: sai 5 lần liên tiếp thì tạm khóa
    c_phut_khoa        CONSTANT PLS_INTEGER := 15;    -- BR12: tạm khóa 15 phút

    -- Thời điểm hiện tại theo giờ Việt Nam, cùng kiểu TIMESTAMP với cột khoa_den
    FUNCTION bay_gio RETURN TIMESTAMP IS
        l_bay_gio TIMESTAMP;
    BEGIN
        SELECT CAST(SYSTIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh' AS TIMESTAMP) INTO l_bay_gio FROM dual;
        RETURN l_bay_gio;
    END bay_gio;

    -- nd_id của phiên, do dat_phien đặt; NULL khi chưa có phiên
    FUNCTION nd_id_phien RETURN NUMBER IS
    BEGIN
        RETURN TO_NUMBER(SYS_CONTEXT(c_ngu_canh, 'ND_ID'));
    END nd_id_phien;

    -- Chỉ QUAN_TRI; người gọi không được tự đổi vai trò hay tự khóa mình, để luôn còn ít nhất một quản trị (UC17 3a)
    PROCEDURE kiem_tra_quan_tri(
        p_nd_id  IN NUMBER
    ) IS
    BEGIN
        IF NVL(SYS_CONTEXT(c_ngu_canh, 'VAI_TRO'), '-') <> 'QUAN_TRI' THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: chỉ QUAN_TRI được làm thao tác này');
        END IF;
        IF p_nd_id = nd_id_phien THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: quản trị không tự đổi vai trò hay trạng thái của mình');
        END IF;
    END kiem_tra_quan_tri;

    -- Ghi lần đăng nhập thất bại (SAI_MAT_KHAU hoặc BI_KHOA) trong giao dịch tự trị, để vẫn còn khi backend ROLLBACK (BR25).
    -- SAI_MAT_KHAU: một câu UPDATE nguyên tử. Khóa cũ đã hết hạn thì đếm lại từ 1. Đủ 5 lần thì khóa 15 phút.
    -- Đang khóa thì giữ nguyên thời điểm khóa (BR12). o_khoa_den trả thời điểm khóa sau lần ghi này.
    PROCEDURE ghi_that_bai(
        p_nd_id     IN  NUMBER,
        p_ket_qua   IN  VARCHAR2,
        p_ip        IN  VARCHAR2,
        p_thiet_bi  IN  VARCHAR2,
        o_khoa_den  OUT TIMESTAMP
    ) IS
        PRAGMA AUTONOMOUS_TRANSACTION;
        l_bay_gio  TIMESTAMP := bay_gio;
    BEGIN
        IF p_ket_qua = 'SAI_MAT_KHAU' THEN
            UPDATE nguoi_dung
               SET so_lan_sai = CASE WHEN khoa_den <= l_bay_gio THEN 1
                                     ELSE LEAST(so_lan_sai + 1, 99)
                                END,
                   khoa_den   = CASE WHEN khoa_den > l_bay_gio THEN khoa_den
                                     WHEN khoa_den IS NULL AND so_lan_sai + 1 >= c_so_lan_sai_khoa
                                          THEN l_bay_gio + NUMTODSINTERVAL(c_phut_khoa, 'MINUTE')
                                END
             WHERE nd_id = p_nd_id
            RETURNING khoa_den INTO o_khoa_den;
        ELSE
            SELECT khoa_den INTO o_khoa_den FROM nguoi_dung WHERE nd_id = p_nd_id;
        END IF;
        INSERT INTO lich_su_dang_nhap (nd_id, ket_qua, dia_chi_ip, thiet_bi)
        VALUES (p_nd_id, p_ket_qua, p_ip, p_thiet_bi);
        COMMIT;
    EXCEPTION
        WHEN OTHERS THEN
            ROLLBACK;
            RAISE;
    END ghi_that_bai;

    PROCEDURE ghi_nhan_dang_nhap(
        p_ten       IN  VARCHAR2,
        p_ket_qua   IN  VARCHAR2,
        p_ip        IN  VARCHAR2,
        p_thiet_bi  IN  VARCHAR2,
        o_bi_khoa   OUT NUMBER
    ) IS
        l_nd_id     nguoi_dung.nd_id%TYPE;
        l_khoa_den  nguoi_dung.khoa_den%TYPE;
        l_bay_gio   TIMESTAMP := bay_gio;
    BEGIN
        o_bi_khoa := 0;
        BEGIN
            SELECT nd_id INTO l_nd_id FROM nguoi_dung WHERE ten_dang_nhap = p_ten;
        EXCEPTION
            WHEN NO_DATA_FOUND THEN
                -- Tên đăng nhập không tồn tại: LICH_SU_DANG_NHAP.nd_id bắt buộc nên chỉ backend ghi log (UC01)
                RETURN;
        END;

        IF p_ket_qua = 'THANH_CONG' THEN
            -- Kiểm tra lại trạng thái khóa ngay trong câu ghi kết quả (UC01 bước 6). Câu này chạy trong giao dịch
            -- của backend. Không cập nhật được dòng nào nghĩa là một lần sai song song vừa khóa tài khoản (UC01 6a).
            UPDATE nguoi_dung
               SET so_lan_sai = 0,
                   khoa_den   = NULL
             WHERE nd_id = l_nd_id
               AND (khoa_den IS NULL OR khoa_den <= l_bay_gio);
            IF SQL%ROWCOUNT = 1 THEN
                INSERT INTO lich_su_dang_nhap (nd_id, ket_qua, dia_chi_ip, thiet_bi)
                VALUES (l_nd_id, 'THANH_CONG', p_ip, p_thiet_bi);
                RETURN;
            END IF;
            ghi_that_bai(l_nd_id, 'BI_KHOA', p_ip, p_thiet_bi, l_khoa_den);
        ELSE
            ghi_that_bai(l_nd_id, p_ket_qua, p_ip, p_thiet_bi, l_khoa_den);
        END IF;

        IF l_khoa_den > l_bay_gio THEN
            o_bi_khoa := 1;
        END IF;
    END ghi_nhan_dang_nhap;

    PROCEDURE doi_mat_khau(
        p_nd_id            IN  NUMBER,
        p_hash_moi         IN  VARCHAR2,
        o_phien_ban_token  OUT NUMBER
    ) IS
        l_nd_id_phien  NUMBER := nd_id_phien;
    BEGIN
        -- Chỉ đổi được mật khẩu của chính người dùng trong phiên (BR27)
        IF p_nd_id IS NULL OR l_nd_id_phien IS NULL OR p_nd_id <> l_nd_id_phien THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: chỉ đổi được mật khẩu của chính mình');
        END IF;
        -- Tăng phien_ban_token để token cũ ở thiết bị khác bị từ chối; phiên hiện tại nhận token mới (BR26)
        UPDATE nguoi_dung
           SET mat_khau_hash   = p_hash_moi,
               phien_ban_token = phien_ban_token + 1
         WHERE nd_id = p_nd_id
        RETURNING phien_ban_token INTO o_phien_ban_token;
        IF SQL%ROWCOUNT = 0 THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: không có người dùng nd_id ' || p_nd_id);
        END IF;
    END doi_mat_khau;

    PROCEDURE doi_vai_tro(
        p_nd_id  IN NUMBER,
        p_vt_id  IN NUMBER
    ) IS
    BEGIN
        kiem_tra_quan_tri(p_nd_id);
        UPDATE nguoi_dung
           SET vt_id           = p_vt_id,
               phien_ban_token = phien_ban_token + 1
         WHERE nd_id = p_nd_id;
        IF SQL%ROWCOUNT = 0 THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: không có người dùng nd_id ' || p_nd_id);
        END IF;
    END doi_vai_tro;

    PROCEDURE dat_trang_thai(
        p_nd_id       IN NUMBER,
        p_trang_thai  IN VARCHAR2
    ) IS
    BEGIN
        kiem_tra_quan_tri(p_nd_id);
        -- Mọi thay đổi tăng phien_ban_token (BR26). Mở khóa thì đặt lại số lần sai và thời điểm khóa (UC17 bước 4).
        UPDATE nguoi_dung
           SET trang_thai      = p_trang_thai,
               phien_ban_token = phien_ban_token + 1,
               so_lan_sai      = CASE WHEN p_trang_thai = 'HOAT_DONG' THEN 0 ELSE so_lan_sai END,
               khoa_den        = CASE WHEN p_trang_thai = 'HOAT_DONG' THEN NULL ELSE khoa_den END
         WHERE nd_id = p_nd_id;
        IF SQL%ROWCOUNT = 0 THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: không có người dùng nd_id ' || p_nd_id);
        END IF;
    END dat_trang_thai;

    PROCEDURE dat_phien(
        p_nd_id  IN NUMBER
    ) IS
        l_ten_dang_nhap  nguoi_dung.ten_dang_nhap%TYPE;
        l_vai_tro        vai_tro.ma_vai_tro%TYPE;
        l_cn_id          nhan_vien.cn_id%TYPE;
    BEGIN
        -- Xóa phiên cũ trước, để kết nối lấy lại từ pool không giữ ngữ cảnh của yêu cầu trước dù dat_phien báo lỗi
        xoa_phien;

        SELECT nd.ten_dang_nhap, vt.ma_vai_tro, nv.cn_id
          INTO l_ten_dang_nhap, l_vai_tro, l_cn_id
          FROM nguoi_dung nd
          JOIN vai_tro vt ON vt.vt_id = nd.vt_id
          LEFT JOIN nhan_vien nv ON nv.nv_id = nd.nv_id
         WHERE nd.nd_id = p_nd_id;

        DBMS_SESSION.SET_IDENTIFIER(l_ten_dang_nhap);
        DBMS_SESSION.SET_CONTEXT(c_ngu_canh, 'ND_ID', TO_CHAR(p_nd_id));
        DBMS_SESSION.SET_CONTEXT(c_ngu_canh, 'VAI_TRO', l_vai_tro);
        IF l_cn_id IS NOT NULL THEN
            DBMS_SESSION.SET_CONTEXT(c_ngu_canh, 'CN_ID', TO_CHAR(l_cn_id));
        END IF;
    EXCEPTION
        WHEN NO_DATA_FOUND THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: không có người dùng nd_id ' || NVL(TO_CHAR(p_nd_id), 'NULL'));
    END dat_phien;

    PROCEDURE xoa_phien IS
    BEGIN
        DBMS_SESSION.CLEAR_ALL_CONTEXT(c_ngu_canh);
        DBMS_SESSION.CLEAR_IDENTIFIER;
    END xoa_phien;
END pkg_auth;
/
