CREATE OR REPLACE PACKAGE BODY pkg_bao_cao AS
    -- Thân stub M1 để TV3 làm backend trước khi có logic thật. Không đọc, không ghi bảng, không kiểm tra vai trò,
    -- không COMMIT. Trả giá trị cố định theo contract/seed-data.md:
    --   chot_so_cuoi_ngay    o_so_tk 13, o_so_loi 0
    --   doi_soat             con trỏ không có dòng nào (seed cân), đủ 8 cột như phần khai báo
    --   tong_so_du_he_thong  0
    -- Thân thật thay file này ở M4, phần khai báo giữ nguyên.

    PROCEDURE chot_so_cuoi_ngay(
        p_ngay      IN  DATE,
        p_nguoi_id  IN  NUMBER,
        o_so_tk     OUT NUMBER,
        o_so_loi    OUT NUMBER
    ) IS
    BEGIN
        o_so_tk  := 13;
        o_so_loi := 0;
    END chot_so_cuoi_ngay;

    PROCEDURE doi_soat(
        p_cn_id     IN  NUMBER,
        o_ket_qua   OUT SYS_REFCURSOR
    ) IS
    BEGIN
        OPEN o_ket_qua FOR
            SELECT CAST(NULL AS VARCHAR2(1))   AS ma_kiem_tra,
                   CAST(NULL AS NUMBER(10))    AS gd_id,
                   CAST(NULL AS NUMBER(10))    AS tk_id,
                   CAST(NULL AS NUMBER(10))    AS cn_id,
                   CAST(NULL AS DATE)          AS ngay,
                   CAST(NULL AS NUMBER(18))    AS gia_tri_dung,
                   CAST(NULL AS NUMBER(18))    AS gia_tri_ghi,
                   CAST(NULL AS VARCHAR2(200)) AS mo_ta
              FROM dual
             WHERE 1 = 0;
    END doi_soat;

    FUNCTION tong_so_du_he_thong RETURN NUMBER IS
    BEGIN
        RETURN 0;
    END tong_so_du_he_thong;
END pkg_bao_cao;
/
