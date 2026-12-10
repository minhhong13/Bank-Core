CREATE OR REPLACE PACKAGE BODY pkg_auth AS
    -- Thân M1. dat_phien và xoa_phien đã là bản thật: chúng không trả dữ liệu, và cần chúng để thử ngữ cảnh
    -- CTX_NGAN_HANG cùng CLIENT_IDENTIFIER ngay từ đầu. Bốn thủ tục còn lại là stub: không đọc, không ghi bảng,
    -- không kiểm tra vai trò, trả giá trị cố định theo contract/seed-data.md:
    --   ghi_nhan_dang_nhap  o_bi_khoa = 1 khi p_ket_qua là BI_KHOA, còn lại 0
    --   doi_mat_khau        o_phien_ban_token = 1 (người dùng seed có phien_ban_token 0)
    --   doi_vai_tro, dat_trang_thai  không làm gì
    -- Bản thật thay các stub này trước M2 (TV3 cần đăng nhập thật qua PKG_AUTH ở M2), phần khai báo giữ nguyên.

    c_ngu_canh CONSTANT VARCHAR2(30) := 'CTX_NGAN_HANG';

    PROCEDURE ghi_nhan_dang_nhap(
        p_ten       IN  VARCHAR2,
        p_ket_qua   IN  VARCHAR2,
        p_ip        IN  VARCHAR2,
        p_thiet_bi  IN  VARCHAR2,
        o_bi_khoa   OUT NUMBER
    ) IS
    BEGIN
        IF p_ket_qua = 'BI_KHOA' THEN
            o_bi_khoa := 1;
        ELSE
            o_bi_khoa := 0;
        END IF;
    END ghi_nhan_dang_nhap;

    PROCEDURE doi_mat_khau(
        p_nd_id            IN  NUMBER,
        p_hash_moi         IN  VARCHAR2,
        o_phien_ban_token  OUT NUMBER
    ) IS
    BEGIN
        o_phien_ban_token := 1;
    END doi_mat_khau;

    PROCEDURE doi_vai_tro(
        p_nd_id  IN NUMBER,
        p_vt_id  IN NUMBER
    ) IS
    BEGIN
        NULL;
    END doi_vai_tro;

    PROCEDURE dat_trang_thai(
        p_nd_id       IN NUMBER,
        p_trang_thai  IN VARCHAR2
    ) IS
    BEGIN
        NULL;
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
