CREATE OR REPLACE PACKAGE BODY pkg_tai_khoan AS
    -- Thân stub M1 để TV3 làm backend trước khi có logic thật. Không đọc, không ghi bảng, không kiểm tra vai trò.
    -- Trả giá trị cố định theo contract/seed-data.md, id là id dự kiến của CSDL mới nạp seed:
    --   mo_tai_khoan    p_ky_han NULL: o_tk_id 7, o_so_tai_khoan 1002000001; có kỳ hạn: 12, 2002000001
    --   phong_toa, mo_phong_toa  không làm gì
    --   dong_tai_khoan  o_gd_id 13 (seed chưa có giao dịch TAT_TOAN)
    --   lay_so_du       số dư seed của tài khoản
    --   tim_khach_hang  5 khách hàng seed và tài khoản của họ, lọc theo từ khóa, chưa giới hạn phạm vi chi nhánh
    -- Giá trị để thử phần đổi mã lỗi: số tiền 999999999 báo -20001; tài khoản không có trong seed, ví dụ tk_id 0
    -- hoặc số 0000000000, báo -20005.
    -- Thân thật thay file này ở M3, phần khai báo giữ nguyên.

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

    PROCEDURE mo_tai_khoan(
        p_kh_id          IN  NUMBER,
        p_ltk_id         IN  NUMBER,
        p_ky_han         IN  NUMBER,
        p_tien_gui       IN  NUMBER,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_tk_id          OUT NUMBER,
        o_so_tai_khoan   OUT VARCHAR2
    ) IS
    BEGIN
        thu_loi_so_tien(p_tien_gui);
        IF p_ky_han IS NULL THEN
            o_tk_id        := 7;
            o_so_tai_khoan := '1002000001';
        ELSE
            o_tk_id        := 12;
            o_so_tai_khoan := '2002000001';
        END IF;
    END mo_tai_khoan;

    PROCEDURE phong_toa(
        p_tk_id     IN NUMBER,
        p_ly_do     IN VARCHAR2,
        p_nguoi_id  IN NUMBER
    ) IS
        l_so_du NUMBER;
    BEGIN
        l_so_du := so_du_seed(p_tk_id);
    END phong_toa;

    PROCEDURE mo_phong_toa(
        p_tk_id     IN NUMBER,
        p_ly_do     IN VARCHAR2,
        p_nguoi_id  IN NUMBER
    ) IS
        l_so_du NUMBER;
    BEGIN
        l_so_du := so_du_seed(p_tk_id);
    END mo_phong_toa;

    PROCEDURE dong_tai_khoan(
        p_tk_id          IN  NUMBER,
        p_tk_nhan        IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER
    ) IS
        l_so_du       NUMBER;
        l_tk_nhan_id  NUMBER;
    BEGIN
        l_so_du := so_du_seed(p_tk_id);
        IF p_tk_nhan IS NOT NULL THEN
            l_tk_nhan_id := tk_id_seed(p_tk_nhan);
        END IF;
        o_gd_id := 13;
    END dong_tai_khoan;

    FUNCTION lay_so_du(
        p_tk_id  IN NUMBER
    ) RETURN NUMBER IS
    BEGIN
        RETURN so_du_seed(p_tk_id);
    END lay_so_du;

    FUNCTION tim_khach_hang(
        p_tu_khoa   IN VARCHAR2,
        p_nguoi_id  IN NUMBER
    ) RETURN SYS_REFCURSOR IS
        l_tu_khoa  VARCHAR2(4000) := TRIM(p_tu_khoa);
        l_kq       SYS_REFCURSOR;
    BEGIN
        OPEN l_kq FOR
            WITH kh AS (
                SELECT CAST(1 AS NUMBER(10))                AS kh_id,
                       CAST('Nguyễn Văn An' AS VARCHAR2(100)) AS ho_ten,
                       CAST('001099000123' AS VARCHAR2(12))   AS so_cccd,
                       DATE '1999-05-20'                      AS ngay_sinh,
                       CAST('0900000001' AS VARCHAR2(15))     AS so_dien_thoai,
                       CAST(2 AS NUMBER(10))                  AS cn_id,
                       CAST('HOAT_DONG' AS VARCHAR2(10))      AS kh_trang_thai
                  FROM dual
                UNION ALL SELECT 2, 'Trần Thị Hoa',   '001198000456', DATE '1998-08-15', '0900000002', 2, 'HOAT_DONG' FROM dual
                UNION ALL SELECT 3, 'Lê Minh Khang',  '001200000789', DATE '2000-01-10', '0900000003', 2, 'HOAT_DONG' FROM dual
                UNION ALL SELECT 4, 'Phạm Thu Trang', '001197001234', DATE '1997-11-02', '0900000004', 3, 'HOAT_DONG' FROM dual
                UNION ALL SELECT 5, 'Hoàng Đức Minh', '001095005678', DATE '1995-03-25', '0900000005', 3, 'HOAT_DONG' FROM dual
            ),
            tk AS (
                SELECT CAST(7 AS NUMBER(10))              AS tk_id,
                       CAST('1002000001' AS VARCHAR2(14)) AS so_tai_khoan,
                       CAST(1 AS NUMBER(10))              AS kh_id,
                       CAST('THANH_TOAN' AS VARCHAR2(15)) AS ma_loai,
                       CAST('HOAT_DONG' AS VARCHAR2(12))  AS tk_trang_thai,
                       CAST(18000000 AS NUMBER(18))       AS so_du
                  FROM dual
                UNION ALL SELECT 8,  '1002000002', 2, 'THANH_TOAN', 'HOAT_DONG', 13500000 FROM dual
                UNION ALL SELECT 9,  '1002000003', 3, 'THANH_TOAN', 'HOAT_DONG', 6000000  FROM dual
                UNION ALL SELECT 10, '1003000001', 4, 'THANH_TOAN', 'HOAT_DONG', 32000000 FROM dual
                UNION ALL SELECT 11, '1003000002', 5, 'THANH_TOAN', 'HOAT_DONG', 8000000  FROM dual
                UNION ALL SELECT 12, '2002000001', 1, 'TIET_KIEM',  'HOAT_DONG', 10000000 FROM dual
                UNION ALL SELECT 13, '2002000002', 2, 'TIET_KIEM',  'HOAT_DONG', 20000000 FROM dual
            )
            SELECT kh.kh_id,
                   kh.ho_ten,
                   '********' || SUBSTR(kh.so_cccd, -4) AS so_cccd,
                   kh.ngay_sinh,
                   kh.so_dien_thoai,
                   kh.cn_id,
                   kh.kh_trang_thai,
                   tk.tk_id,
                   tk.so_tai_khoan,
                   tk.ma_loai,
                   tk.tk_trang_thai,
                   tk.so_du
              FROM kh
              LEFT JOIN tk ON tk.kh_id = kh.kh_id
             WHERE (REGEXP_LIKE(l_tu_khoa, '^[0-9]+$') AND LENGTH(l_tu_khoa) = 12 AND kh.so_cccd = l_tu_khoa)
                OR (REGEXP_LIKE(l_tu_khoa, '^[0-9]+$') AND LENGTH(l_tu_khoa) <> 12
                    AND kh.kh_id IN (SELECT t.kh_id FROM tk t WHERE t.so_tai_khoan = l_tu_khoa))
                OR (NOT REGEXP_LIKE(l_tu_khoa, '^[0-9]+$') AND INSTR(UPPER(kh.ho_ten), UPPER(l_tu_khoa)) > 0)
             ORDER BY kh.ho_ten, kh.kh_id, tk.tk_id;
        RETURN l_kq;
    END tim_khach_hang;
END pkg_tai_khoan;
/
