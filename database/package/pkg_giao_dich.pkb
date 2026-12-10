CREATE OR REPLACE PACKAGE BODY pkg_giao_dich AS
    -- Thân stub M1 để TV3 làm backend trước khi có logic thật. Không đọc, không ghi bảng, không kiểm tra vai trò.
    -- Trả giá trị cố định theo contract/seed-data.md, id là id dự kiến của CSDL mới nạp seed:
    --   chuyen_tien       o_gd_id 11, o_so_du_nguon là số dư seed của p_tk_nguon
    --   nap_tien          o_gd_id 4, o_so_du_moi là số dư seed của p_tk_id
    --   rut_tien          o_gd_id 13, o_so_du_moi là số dư seed của p_tk_id
    --   hoan_tac          o_gd_moi_id 13 (seed chưa có giao dịch HOAN_TAC)
    --   cap_quy           o_gd_id 1
    --   tinh_lai          o_so_tk 2, o_so_loi 0
    --   kiem_tra_han_muc  1
    -- Giá trị để thử phần đổi mã lỗi: số tiền 999999999 báo -20001; tài khoản không có trong seed, ví dụ tk_id 0
    -- hoặc số 0000000000, báo -20005.
    -- Thân thật thay file này ở M3 (tinh_lai ở M4), phần khai báo giữ nguyên.

    c_so_tien_thu_loi CONSTANT NUMBER := 999999999;

    -- Số tiền 999999999 là giá trị thử lỗi INSUFFICIENT_FUNDS
    PROCEDURE thu_loi_so_tien(
        p_so_tien  IN NUMBER
    ) IS
    BEGIN
        IF p_so_tien = c_so_tien_thu_loi THEN
            RAISE_APPLICATION_ERROR(-20001, 'INSUFFICIENT_FUNDS (stub): số tiền 999999999');
        END IF;
    END thu_loi_so_tien;

    -- Số dư seed theo tk_id dự kiến; tài khoản không có trong seed báo ACCOUNT_NOT_FOUND
    FUNCTION so_du_seed(
        p_tk_id  IN NUMBER
    ) RETURN NUMBER IS
        l_so_du NUMBER;
    BEGIN
        l_so_du := CASE p_tk_id
                       WHEN 1  THEN -2000000000
                       WHEN 2  THEN 0
                       WHEN 3  THEN 0
                       WHEN 4  THEN 4000000000
                       WHEN 5  THEN -1107500000
                       WHEN 6  THEN -1000000000
                       WHEN 7  THEN 18000000
                       WHEN 8  THEN 13500000
                       WHEN 9  THEN 6000000
                       WHEN 10 THEN 32000000
                       WHEN 11 THEN 8000000
                       WHEN 12 THEN 10000000
                       WHEN 13 THEN 20000000
                   END;
        IF l_so_du IS NULL THEN
            RAISE_APPLICATION_ERROR(-20005, 'ACCOUNT_NOT_FOUND (stub): tk_id ' || NVL(TO_CHAR(p_tk_id), 'NULL'));
        END IF;
        RETURN l_so_du;
    END so_du_seed;

    -- tk_id dự kiến theo số tài khoản seed; số không có trong seed báo ACCOUNT_NOT_FOUND
    FUNCTION tk_id_seed(
        p_so_tai_khoan  IN VARCHAR2
    ) RETURN NUMBER IS
        l_tk_id NUMBER;
    BEGIN
        l_tk_id := CASE p_so_tai_khoan
                       WHEN '9001000001' THEN 1
                       WHEN '9001000002' THEN 2
                       WHEN '9001000003' THEN 3
                       WHEN '9001000004' THEN 4
                       WHEN '9002000001' THEN 5
                       WHEN '9003000001' THEN 6
                       WHEN '1002000001' THEN 7
                       WHEN '1002000002' THEN 8
                       WHEN '1002000003' THEN 9
                       WHEN '1003000001' THEN 10
                       WHEN '1003000002' THEN 11
                       WHEN '2002000001' THEN 12
                       WHEN '2002000002' THEN 13
                   END;
        IF l_tk_id IS NULL THEN
            RAISE_APPLICATION_ERROR(-20005, 'ACCOUNT_NOT_FOUND (stub): số tài khoản ' || NVL(p_so_tai_khoan, 'NULL'));
        END IF;
        RETURN l_tk_id;
    END tk_id_seed;

    PROCEDURE chuyen_tien(
        p_tk_nguon       IN  VARCHAR2,
        p_tk_dich        IN  VARCHAR2,
        p_so_tien        IN  NUMBER,
        p_mo_ta          IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER,
        o_so_du_nguon    OUT NUMBER
    ) IS
        l_tk_nguon_id  NUMBER;
        l_tk_dich_id   NUMBER;
    BEGIN
        l_tk_nguon_id := tk_id_seed(p_tk_nguon);
        l_tk_dich_id  := tk_id_seed(p_tk_dich);
        thu_loi_so_tien(p_so_tien);
        o_gd_id       := 11;
        o_so_du_nguon := so_du_seed(l_tk_nguon_id);
    END chuyen_tien;

    PROCEDURE nap_tien(
        p_tk_id          IN  NUMBER,
        p_so_tien        IN  NUMBER,
        p_mo_ta          IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER,
        o_so_du_moi      OUT NUMBER
    ) IS
        l_so_du NUMBER;
    BEGIN
        l_so_du := so_du_seed(p_tk_id);
        thu_loi_so_tien(p_so_tien);
        o_gd_id     := 4;
        o_so_du_moi := l_so_du;
    END nap_tien;

    PROCEDURE rut_tien(
        p_tk_id          IN  NUMBER,
        p_so_tien        IN  NUMBER,
        p_mo_ta          IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER,
        o_so_du_moi      OUT NUMBER
    ) IS
        l_so_du NUMBER;
    BEGIN
        l_so_du := so_du_seed(p_tk_id);
        thu_loi_so_tien(p_so_tien);
        o_gd_id     := 13;
        o_so_du_moi := l_so_du;
    END rut_tien;

    PROCEDURE hoan_tac(
        p_gd_id          IN  NUMBER,
        p_ly_do          IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_moi_id      OUT NUMBER
    ) IS
    BEGIN
        o_gd_moi_id := 13;
    END hoan_tac;

    PROCEDURE cap_quy(
        p_cn_id          IN  NUMBER,
        p_so_tien        IN  NUMBER,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER
    ) IS
    BEGIN
        thu_loi_so_tien(p_so_tien);
        o_gd_id := 1;
    END cap_quy;

    PROCEDURE tinh_lai(
        p_ngay      IN  DATE,
        p_nguoi_id  IN  NUMBER,
        o_so_tk     OUT NUMBER,
        o_so_loi    OUT NUMBER
    ) IS
    BEGIN
        o_so_tk  := 2;
        o_so_loi := 0;
    END tinh_lai;

    FUNCTION kiem_tra_han_muc(
        p_tk_id    IN NUMBER,
        p_so_tien  IN NUMBER
    ) RETURN NUMBER IS
        l_so_du NUMBER;
    BEGIN
        l_so_du := so_du_seed(p_tk_id);
        thu_loi_so_tien(p_so_tien);
        RETURN 1;
    END kiem_tra_han_muc;
END pkg_giao_dich;
/
