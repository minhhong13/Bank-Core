CREATE OR REPLACE PACKAGE BODY pkg_bao_cao AS
    -- Thân thật của PKG_BAO_CAO (M4), thay bản stub M1. Phần khai báo (pkg_bao_cao.pks) giữ nguyên.
    --
    -- Trình tự của chot_so_cuoi_ngay (UC19):
    --   1. Kiểm tra quyền, xin khóa ứng dụng EOD, không chờ. Phiên khác đang chốt sổ thì -20020.
    --   2. Kiểm tra ngày, ghi dòng LAN_CHOT_SO trạng thái DANG_CHAY.
    --   3. Giai đoạn 1: PKG_GIAO_DICH.tinh_lai. Còn lỗi thì dừng, chưa chốt số dư.
    --   4. Giai đoạn 2: khóa từng tài khoản, cộng bút toán đến hết ngày, ghi SO_DU_CUOI_NGAY.
    --   5. Ghi HOAN_TAT hoặc CO_LOI, nhả khóa EOD.
    -- Mỗi bước tự COMMIT (BR25) nên nơi gọi không được có thay đổi chưa lưu.
    --
    -- doi_soat và tong_so_du_he_thong (UC15) chỉ đọc, chạy được trong giao dịch chỉ đọc (BR25).

    c_ngu_canh  CONSTANT VARCHAR2(30) := 'CTX_NGAN_HANG';
    c_ten_khoa  CONSTANT VARCHAR2(10) := 'EOD';

    TYPE t_ds_so IS TABLE OF NUMBER INDEX BY PLS_INTEGER;

    -- Ngày nghiệp vụ theo giờ Việt Nam, đúng công thức của BR24
    FUNCTION ngay_nghiep_vu RETURN DATE IS
        l_ngay DATE;
    BEGIN
        SELECT TRUNC(CAST(SYSTIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh' AS DATE)) INTO l_ngay FROM dual;
        RETURN l_ngay;
    END ngay_nghiep_vu;

    -- Thời điểm hiện tại theo giờ Việt Nam cho bat_dau, ket_thuc
    FUNCTION bay_gio RETURN TIMESTAMP IS
        l_bay_gio TIMESTAMP;
    BEGIN
        SELECT CAST(SYSTIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh' AS TIMESTAMP) INTO l_bay_gio FROM dual;
        RETURN l_bay_gio;
    END bay_gio;

    -- Vai trò trong ngữ cảnh phải là vai trò cho phép (BR27)
    PROCEDURE kiem_tra_vai_tro(
        p_vai_tro  IN VARCHAR2
    ) IS
        l_vai_tro VARCHAR2(30) := SYS_CONTEXT(c_ngu_canh, 'VAI_TRO');
    BEGIN
        IF NVL(l_vai_tro, '-') <> p_vai_tro THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: vai trò ' || NVL(l_vai_tro, 'trống')
                || ' không được làm thao tác này');
        END IF;
    END kiem_tra_vai_tro;

    -- p_nguoi_id phải là người dùng của phiên (dat_phien đặt ND_ID), và có vai trò cho phép (BR27)
    PROCEDURE kiem_tra_quyen(
        p_nguoi_id  IN NUMBER,
        p_vai_tro   IN VARCHAR2
    ) IS
        l_nd_id NUMBER := TO_NUMBER(SYS_CONTEXT(c_ngu_canh, 'ND_ID'));
    BEGIN
        IF l_nd_id IS NULL OR p_nguoi_id IS NULL OR p_nguoi_id <> l_nd_id THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: p_nguoi_id ' || NVL(TO_CHAR(p_nguoi_id), 'NULL')
                || ' không phải người dùng của phiên');
        END IF;
        kiem_tra_vai_tro(p_vai_tro);
    END kiem_tra_quyen;

    -- Xin khóa ứng dụng EOD (BR22): độc quyền, không chờ, giữ qua các lần COMMIT. Khóa thuộc phiên nên phiên chết
    -- thì Oracle tự nhả. Kết quả 0 là vừa xin được, 4 là chính phiên này đang giữ sẵn.
    FUNCTION xin_khoa_eod RETURN VARCHAR2 IS
        l_khoa     VARCHAR2(128);
        l_ket_qua  INTEGER;
    BEGIN
        DBMS_LOCK.ALLOCATE_UNIQUE(lockname => c_ten_khoa, lockhandle => l_khoa);
        l_ket_qua := DBMS_LOCK.REQUEST(lockhandle => l_khoa, lockmode => DBMS_LOCK.X_MODE, timeout => 0,
                                       release_on_commit => FALSE);
        IF l_ket_qua NOT IN (0, 4) THEN
            RAISE_APPLICATION_ERROR(-20020, 'EOD_NOT_ALLOWED: phiên khác đang chốt sổ');
        END IF;
        RETURN l_khoa;
    END xin_khoa_eod;

    PROCEDURE nha_khoa_eod(
        p_khoa  IN VARCHAR2
    ) IS
        l_ket_qua INTEGER;
    BEGIN
        l_ket_qua := DBMS_LOCK.RELEASE(lockhandle => p_khoa);
    END nha_khoa_eod;

    -- Điều kiện ngày (UC19 3a, 3b; BR22): chưa chốt xong, đã kết thúc theo giờ Việt Nam, không trước ngày bắt đầu
    -- hoạt động (ngày CAP_QUY đầu tiên), và ngày liền trước đã HOAN_TAT trừ chính ngày bắt đầu.
    PROCEDURE kiem_tra_ngay(
        p_ngay  IN DATE
    ) IS
        l_ngay_dau  DATE;
        l_dem       NUMBER;
    BEGIN
        IF p_ngay IS NULL THEN
            RAISE_APPLICATION_ERROR(-20020, 'EOD_NOT_ALLOWED: chưa chọn ngày chốt sổ');
        END IF;
        SELECT COUNT(*) INTO l_dem FROM lan_chot_so WHERE ngay = p_ngay AND trang_thai = 'HOAN_TAT';
        IF l_dem > 0 THEN
            RAISE_APPLICATION_ERROR(-20012, 'EOD_ALREADY_RUN: ngày ' || TO_CHAR(p_ngay, 'DD/MM/YYYY')
                || ' đã chốt sổ xong');
        END IF;
        IF p_ngay >= ngay_nghiep_vu THEN
            RAISE_APPLICATION_ERROR(-20020, 'EOD_NOT_ALLOWED: ngày ' || TO_CHAR(p_ngay, 'DD/MM/YYYY')
                || ' chưa kết thúc');
        END IF;
        SELECT MIN(ngay_hach_toan) INTO l_ngay_dau FROM giao_dich WHERE loai_gd = 'CAP_QUY';
        IF l_ngay_dau IS NULL OR p_ngay < l_ngay_dau THEN
            RAISE_APPLICATION_ERROR(-20020, 'EOD_NOT_ALLOWED: ngày ' || TO_CHAR(p_ngay, 'DD/MM/YYYY')
                || ' trước ngày bắt đầu hoạt động');
        END IF;
        IF p_ngay > l_ngay_dau THEN
            SELECT COUNT(*) INTO l_dem FROM lan_chot_so WHERE ngay = p_ngay - 1 AND trang_thai = 'HOAN_TAT';
            IF l_dem = 0 THEN
                RAISE_APPLICATION_ERROR(-20020, 'EOD_NOT_ALLOWED: ngày ' || TO_CHAR(p_ngay - 1, 'DD/MM/YYYY')
                    || ' chưa chốt sổ xong');
            END IF;
        END IF;
    END kiem_tra_ngay;

    -- Tạo dòng LAN_CHOT_SO, hoặc đặt lại dòng cũ khi chạy lại ngày CO_LOI hay DANG_CHAY đã chết (UC19 bước 3, 3c)
    PROCEDURE ghi_bat_dau(
        p_ngay      IN DATE,
        p_nguoi_id  IN NUMBER
    ) IS
        l_bay_gio TIMESTAMP := bay_gio;
    BEGIN
        UPDATE lan_chot_so
           SET trang_thai   = 'DANG_CHAY',
               giai_doan    = 'TINH_LAI',
               bat_dau      = l_bay_gio,
               ket_thuc     = NULL,
               chi_tiet_loi = NULL,
               nd_id        = p_nguoi_id
         WHERE ngay = p_ngay;
        IF SQL%ROWCOUNT = 0 THEN
            INSERT INTO lan_chot_so (ngay, trang_thai, giai_doan, bat_dau, nd_id)
            VALUES (p_ngay, 'DANG_CHAY', 'TINH_LAI', l_bay_gio, p_nguoi_id);
        END IF;
    END ghi_bat_dau;

    -- p_chi_tiet NULL thì giữ chi_tiet_loi đang có (tinh_lai đã tự ghi ở giai đoạn 1)
    PROCEDURE ghi_ket_thuc(
        p_ngay        IN DATE,
        p_trang_thai  IN VARCHAR2,
        p_chi_tiet    IN CLOB
    ) IS
        l_bay_gio TIMESTAMP := bay_gio;
    BEGIN
        UPDATE lan_chot_so
           SET trang_thai   = p_trang_thai,
               ket_thuc     = GREATEST(l_bay_gio, bat_dau),
               chi_tiet_loi = NVL(p_chi_tiet, chi_tiet_loi)
         WHERE ngay = p_ngay;
    END ghi_ket_thuc;

    -- Chốt số dư một tài khoản (UC19 bước 6). Khóa trước rồi mới cộng: giao dịch đang dở trên tài khoản phải xong
    -- trước, nên không sót bút toán nào của ngày p_ngay (BR24).
    PROCEDURE chot_mot_tk(
        p_tk_id  IN NUMBER,
        p_ngay   IN DATE
    ) IS
        l_khoa   NUMBER;
        l_so_du  NUMBER;
    BEGIN
        SELECT tk_id INTO l_khoa FROM tai_khoan WHERE tk_id = p_tk_id FOR UPDATE;
        SELECT NVL(SUM(CASE bt.loai_but_toan WHEN 'CO' THEN bt.so_tien ELSE -bt.so_tien END), 0) INTO l_so_du
          FROM but_toan bt
          JOIN giao_dich gd ON gd.gd_id = bt.gd_id
         WHERE bt.tk_id = p_tk_id
           AND gd.ngay_hach_toan <= p_ngay;
        INSERT INTO so_du_cuoi_ngay (tk_id, ngay, so_du_cuoi) VALUES (p_tk_id, p_ngay, l_so_du);
    END chot_mot_tk;

    -- Giai đoạn 2: mọi tài khoản mở trước hoặc trong ngày, chưa đóng trước ngày đó, chưa có SO_DU_CUOI_NGAY (BR22).
    -- Mỗi tài khoản một giao dịch, xong thì COMMIT. Lỗi ở tài khoản nào thì bỏ riêng tài khoản đó rồi làm tiếp.
    -- ngay_mo, ngay_dong đã lưu theo giờ Việt Nam (BR24).
    PROCEDURE chot_so_du(
        p_ngay      IN  DATE,
        o_so_tk     OUT NUMBER,
        o_so_loi    OUT NUMBER,
        o_chi_tiet  OUT CLOB
    ) IS
        l_ds_tk      t_ds_so;
        l_so_tk      PLS_INTEGER := 0;
        l_so_loi     PLS_INTEGER := 0;
        l_thong_bao  VARCHAR2(2000);
        l_loi        JSON_OBJECT_T;
        l_ds_loi     JSON_ARRAY_T := JSON_ARRAY_T();
    BEGIN
        SELECT tk.tk_id BULK COLLECT INTO l_ds_tk
          FROM tai_khoan tk
         WHERE TRUNC(CAST(tk.ngay_mo AS DATE)) <= p_ngay
           AND (tk.ngay_dong IS NULL OR TRUNC(CAST(tk.ngay_dong AS DATE)) >= p_ngay)
           AND NOT EXISTS (SELECT 1 FROM so_du_cuoi_ngay sd WHERE sd.tk_id = tk.tk_id AND sd.ngay = p_ngay)
         ORDER BY tk.tk_id;

        FOR i IN 1 .. l_ds_tk.COUNT LOOP
            BEGIN
                chot_mot_tk(l_ds_tk(i), p_ngay);
                COMMIT;
                l_so_tk := l_so_tk + 1;
            EXCEPTION
                WHEN OTHERS THEN
                    l_thong_bao := SUBSTR(SQLERRM, 1, 400);
                    ROLLBACK;
                    l_so_loi := l_so_loi + 1;
                    l_loi := JSON_OBJECT_T();
                    l_loi.put('tk_id', l_ds_tk(i));
                    l_loi.put('loi', l_thong_bao);
                    l_ds_loi.append(l_loi);
            END;
        END LOOP;

        IF l_so_loi > 0 THEN
            o_chi_tiet := l_ds_loi.to_clob();
        END IF;
        o_so_tk  := l_so_tk;
        o_so_loi := l_so_loi;
    END chot_so_du;

    -- o_so_tk là số tài khoản đã xử lý trong lần gọi này: số tài khoản vừa chốt số dư, hoặc số sổ tiết kiệm vừa ghi
    -- lãi nếu dừng ở giai đoạn 1. Tài khoản đã xong ở lần chạy trước không đếm lại.
    -- Tài khoản lỗi thì không báo lỗi Oracle: trả o_so_loi > 0, chi tiết ở LAN_CHOT_SO.chi_tiet_loi, chạy lại được.
    PROCEDURE chot_so_cuoi_ngay(
        p_ngay      IN  DATE,
        p_nguoi_id  IN  NUMBER,
        o_so_tk     OUT NUMBER,
        o_so_loi    OUT NUMBER
    ) IS
        l_ngay        DATE := TRUNC(p_ngay);
        l_khoa        VARCHAR2(128);
        l_da_bat_dau  BOOLEAN := FALSE;
        l_ds_cn       t_ds_so;
        l_so_tk       NUMBER := 0;
        l_so_loi      NUMBER := 0;
        l_chi_tiet    CLOB;
        l_thong_bao   VARCHAR2(2000);
        l_loi         JSON_OBJECT_T;
        l_ds_loi      JSON_ARRAY_T := JSON_ARRAY_T();
    BEGIN
        kiem_tra_quyen(p_nguoi_id, 'QUAN_TRI');
        l_khoa := xin_khoa_eod;
        BEGIN
            kiem_tra_ngay(l_ngay);
            ghi_bat_dau(l_ngay, p_nguoi_id);
            COMMIT;
            l_da_bat_dau := TRUE;

            -- mo_tai_khoan giữ khóa dòng CHI_NHANH đến khi xong. Xin các khóa đó một lượt rồi nhả ngay: tài khoản mở
            -- lúc gần nửa đêm phải lưu xong trước khi hai giai đoạn lấy danh sách, nên không bị sót.
            SELECT cn_id BULK COLLECT INTO l_ds_cn FROM chi_nhanh ORDER BY cn_id FOR UPDATE;
            COMMIT;

            -- Giai đoạn 1: còn lỗi thì dừng, vì số dư CHI_LAI và các sổ lỗi chưa đủ (UC19 bước 5)
            pkg_giao_dich.tinh_lai(l_ngay, p_nguoi_id, l_so_tk, l_so_loi);
            IF l_so_loi = 0 THEN
                UPDATE lan_chot_so SET giai_doan = 'CHOT_SO_DU' WHERE ngay = l_ngay;
                COMMIT;
                chot_so_du(l_ngay, l_so_tk, l_so_loi, l_chi_tiet);
            END IF;

            ghi_ket_thuc(l_ngay, CASE WHEN l_so_loi = 0 THEN 'HOAN_TAT' ELSE 'CO_LOI' END, l_chi_tiet);
            COMMIT;
        EXCEPTION
            WHEN OTHERS THEN
                -- Lỗi điều kiện ngày, hoặc lỗi ngoài dự kiến làm dừng cả lần chạy. Luôn nhả khóa EOD vì phiên của
                -- backend còn dùng lại, rồi báo lại đúng lỗi ban đầu.
                l_thong_bao := SUBSTR(SQLERRM, 1, 400);
                ROLLBACK;
                IF l_da_bat_dau THEN
                    BEGIN
                        l_loi := JSON_OBJECT_T();
                        l_loi.put('loi', l_thong_bao);
                        l_ds_loi.append(l_loi);
                        ghi_ket_thuc(l_ngay, 'CO_LOI', l_ds_loi.to_clob());
                        COMMIT;
                    EXCEPTION
                        WHEN OTHERS THEN
                            -- Không ghi được thì dòng vẫn là DANG_CHAY, lần sau vẫn chạy lại được (UC19 3c)
                            ROLLBACK;
                    END;
                END IF;
                nha_khoa_eod(l_khoa);
                RAISE;
        END;
        nha_khoa_eod(l_khoa);
        o_so_tk  := l_so_tk;
        o_so_loi := l_so_loi;
    END chot_so_cuoi_ngay;

    -- Đối soát (UC15). Mỗi dòng một chênh lệch, không có dòng nào là CÂN. p_cn_id NULL là toàn hệ thống.
    -- Phạm vi một chi nhánh: xét giao dịch có ít nhất một bút toán vào tài khoản của chi nhánh, nhưng (a), (b) vẫn cộng
    -- toàn bộ bút toán của giao dịch đó, nên chuyển tiền sang chi nhánh khác không bị báo lệch giả (bước 6, TC17).
    -- Một câu SELECT cho cả bảy kiểm tra để mọi phần đọc cùng một ảnh dữ liệu.
    PROCEDURE doi_soat(
        p_cn_id     IN  NUMBER,
        o_ket_qua   OUT SYS_REFCURSOR
    ) IS
    BEGIN
        kiem_tra_vai_tro('KIEM_TOAN_VIEN');
        OPEN o_ket_qua FOR
            WITH tk AS (
                -- vai: mục đích với tài khoản nội bộ, loại tài khoản (THANH_TOAN, TIET_KIEM) với tài khoản khách
                SELECT t.tk_id, t.cn_id, t.so_du, t.trang_thai, ltk.ma_loai,
                       NVL(t.muc_dich_noi_bo, ltk.ma_loai) AS vai
                  FROM tai_khoan t
                  JOIN loai_tai_khoan ltk ON ltk.ltk_id = t.ltk_id
            ),
            tk_pv AS (
                SELECT tk_id, so_du, trang_thai, ma_loai FROM tk WHERE p_cn_id IS NULL OR cn_id = p_cn_id
            ),
            gd_pv AS (
                SELECT gd.gd_id, gd.loai_gd, gd.so_tien, gd.trang_thai, gd.gd_goc_id
                  FROM giao_dich gd
                 WHERE p_cn_id IS NULL
                    OR EXISTS (SELECT 1 FROM but_toan bt JOIN tk ON tk.tk_id = bt.tk_id
                                WHERE bt.gd_id = gd.gd_id AND tk.cn_id = p_cn_id)
            ),
            gd_tong AS (
                -- Mỗi giao dịch một dòng. so_co, vai_co, tk_co, tien_co là dòng Có không kể dòng thu phí.
                SELECT g.gd_id, g.loai_gd, g.so_tien, g.gd_goc_id,
                       COUNT(bt.dong) AS so_dong,
                       COUNT(CASE WHEN bt.loai_but_toan = 'NO' THEN 1 END) AS so_no,
                       NVL(SUM(CASE WHEN bt.loai_but_toan = 'NO' THEN bt.so_tien END), 0) AS tong_no,
                       NVL(SUM(CASE WHEN bt.loai_but_toan = 'CO' THEN bt.so_tien END), 0) AS tong_co,
                       MAX(CASE WHEN bt.loai_but_toan = 'NO' THEN tk.vai END) AS vai_no,
                       MAX(CASE WHEN bt.loai_but_toan = 'NO' THEN tk.tk_id END) AS tk_no,
                       COUNT(CASE WHEN bt.loai_but_toan = 'CO' AND tk.vai <> 'THU_PHI' THEN 1 END) AS so_co,
                       MAX(CASE WHEN bt.loai_but_toan = 'CO' AND tk.vai <> 'THU_PHI' THEN tk.vai END) AS vai_co,
                       MAX(CASE WHEN bt.loai_but_toan = 'CO' AND tk.vai <> 'THU_PHI' THEN tk.tk_id END) AS tk_co,
                       SUM(CASE WHEN bt.loai_but_toan = 'CO' AND tk.vai <> 'THU_PHI' THEN bt.so_tien END) AS tien_co
                  FROM gd_pv g
                  LEFT JOIN but_toan bt ON bt.gd_id = g.gd_id
                  LEFT JOIN tk ON tk.tk_id = bt.tk_id
                 GROUP BY g.gd_id, g.loai_gd, g.so_tien, g.gd_goc_id
            ),
            dao_lech AS (
                -- HOAN_TAC so với giao dịch gốc: đổi chiều dòng đảo rồi đếm bù trừ, còn khác 0 là có dòng không khớp
                SELECT DISTINCT gd_id
                  FROM (SELECT gd_id
                          FROM (SELECT g.gd_id, bt.tk_id, bt.loai_but_toan AS chieu, bt.so_tien, 1 AS dem
                                  FROM gd_pv g
                                  JOIN but_toan bt ON bt.gd_id = g.gd_goc_id
                                UNION ALL
                                SELECT g.gd_id, bt.tk_id, CASE bt.loai_but_toan WHEN 'NO' THEN 'CO' ELSE 'NO' END,
                                       bt.so_tien, -1
                                  FROM gd_pv g
                                  JOIN but_toan bt ON bt.gd_id = g.gd_id
                                 WHERE g.loai_gd = 'HOAN_TAC')
                         GROUP BY gd_id, tk_id, chieu, so_tien
                        HAVING SUM(dem) <> 0)
            ),
            so_cai AS (
                -- Số dư tính lại từ sổ cái: Có cộng, Nợ trừ (BR17); và so_du_sau của bút toán có gd_id lớn nhất
                SELECT bt.tk_id,
                       SUM(CASE bt.loai_but_toan WHEN 'CO' THEN bt.so_tien ELSE -bt.so_tien END) AS tong,
                       MAX(bt.so_du_sau) KEEP (DENSE_RANK LAST ORDER BY bt.gd_id, bt.dong) AS sau_cuoi
                  FROM but_toan bt
                 GROUP BY bt.tk_id
            ),
            luy_ke AS (
                -- Xếp biến động và số dư đã chốt của từng tài khoản theo ngày, cộng dồn đến hết mỗi ngày
                SELECT tk_id, ngay, so_du_cuoi,
                       SUM(bien_dong) OVER (PARTITION BY tk_id ORDER BY ngay) AS tong
                  FROM (SELECT bt.tk_id, gd.ngay_hach_toan AS ngay, CAST(NULL AS NUMBER) AS so_du_cuoi,
                               CASE bt.loai_but_toan WHEN 'CO' THEN bt.so_tien ELSE -bt.so_tien END AS bien_dong
                          FROM but_toan bt
                          JOIN giao_dich gd ON gd.gd_id = bt.gd_id
                        UNION ALL
                        SELECT sd.tk_id, sd.ngay, sd.so_du_cuoi, 0 FROM so_du_cuoi_ngay sd)
            ),
            noi_bo AS (
                -- BR20: mỗi chi nhánh một QUY_TIEN_MAT, riêng hội sở có thêm THU_PHI, CHI_LAI, NGUON_VON
                SELECT cn.cn_id, md.muc_dich, COUNT(t.tk_id) AS dang_co,
                       CASE WHEN md.muc_dich = 'QUY_TIEN_MAT' OR cn.cn_cha_id IS NULL THEN 1 ELSE 0 END AS phai_co
                  FROM chi_nhanh cn
                 CROSS JOIN (SELECT 'QUY_TIEN_MAT' AS muc_dich FROM dual UNION ALL
                             SELECT 'THU_PHI' FROM dual UNION ALL
                             SELECT 'CHI_LAI' FROM dual UNION ALL
                             SELECT 'NGUON_VON' FROM dual) md
                  LEFT JOIN tai_khoan t ON t.cn_id = cn.cn_id AND t.muc_dich_noi_bo = md.muc_dich
                 WHERE p_cn_id IS NULL OR cn.cn_id = p_cn_id
                 GROUP BY cn.cn_id, cn.cn_cha_id, md.muc_dich
            ),
            lech AS (
                -- (a) Ít nhất hai bút toán, tổng Nợ bằng tổng Có (BR01)
                SELECT 'a' AS ma_kiem_tra, gd_id, CAST(NULL AS NUMBER) AS tk_id, CAST(NULL AS NUMBER) AS cn_id,
                       CAST(NULL AS DATE) AS ngay, CAST(NULL AS NUMBER) AS gia_tri_dung, CAST(NULL AS NUMBER) AS gia_tri_ghi,
                       'Giao dịch có ' || so_dong || ' bút toán, tổng Nợ ' || tong_no || ', tổng Có ' || tong_co AS mo_ta
                  FROM gd_tong
                 WHERE so_dong < 2 OR tong_no <> tong_co
                UNION ALL
                -- (b) Cấu trúc theo loại: một dòng Nợ, một dòng Có đúng số tiền, đúng loại tài khoản hai bên; chỉ
                -- CHUYEN_TIEN được thêm một dòng Có THU_PHI. Giao dịch HOAN_TAC xét ở câu dưới.
                SELECT 'b', gd_id, NULL, NULL, NULL, NULL, NULL,
                       CASE loai_gd
                           WHEN 'CHUYEN_TIEN' THEN 'CHUYEN_TIEN phải là Nợ khách, Có khách khác đúng số tiền, tối đa một dòng Có THU_PHI'
                           WHEN 'NAP_TIEN' THEN 'NAP_TIEN phải là Nợ QUY_TIEN_MAT, Có tài khoản khách, đúng số tiền'
                           WHEN 'RUT_TIEN' THEN 'RUT_TIEN phải là Nợ tài khoản khách, Có QUY_TIEN_MAT, đúng số tiền'
                           WHEN 'TAT_TOAN' THEN 'TAT_TOAN phải là Nợ tài khoản khách, Có QUY_TIEN_MAT hoặc khách khác, đúng số tiền'
                           WHEN 'TINH_LAI' THEN 'TINH_LAI phải là Nợ CHI_LAI, Có tài khoản tiết kiệm, đúng số tiền'
                           ELSE loai_gd || ' phải là Nợ QUY_TIEN_MAT, Có NGUON_VON, đúng số tiền'
                       END
                  FROM gd_tong
                 WHERE loai_gd <> 'HOAN_TAC'
                   AND CASE
                           WHEN so_no = 1 AND so_co = 1 AND tk_no <> tk_co AND tien_co = so_tien AND tong_no = tong_co
                                AND (so_dong = 2 OR (so_dong = 3 AND loai_gd = 'CHUYEN_TIEN'))
                                AND (   (loai_gd = 'CHUYEN_TIEN' AND vai_no IN ('THANH_TOAN', 'TIET_KIEM')
                                                                 AND vai_co IN ('THANH_TOAN', 'TIET_KIEM'))
                                     OR (loai_gd = 'NAP_TIEN' AND vai_no = 'QUY_TIEN_MAT'
                                                              AND vai_co IN ('THANH_TOAN', 'TIET_KIEM'))
                                     OR (loai_gd = 'RUT_TIEN' AND vai_no IN ('THANH_TOAN', 'TIET_KIEM')
                                                              AND vai_co = 'QUY_TIEN_MAT')
                                     OR (loai_gd = 'TAT_TOAN' AND vai_no IN ('THANH_TOAN', 'TIET_KIEM')
                                                              AND vai_co IN ('QUY_TIEN_MAT', 'THANH_TOAN', 'TIET_KIEM'))
                                     OR (loai_gd = 'TINH_LAI' AND vai_no = 'CHI_LAI' AND vai_co = 'TIET_KIEM')
                                     OR (loai_gd = 'CAP_QUY' AND vai_no = 'QUY_TIEN_MAT' AND vai_co = 'NGUON_VON'))
                           THEN 1 ELSE 0
                       END = 0
                UNION ALL
                SELECT 'b', g.gd_id, NULL, NULL, NULL, NULL, NULL,
                       'HOAN_TAC phải đảo đúng từng dòng và đúng số tiền của giao dịch gốc ' || g.gd_goc_id
                  FROM gd_tong g
                  JOIN giao_dich goc ON goc.gd_id = g.gd_goc_id
                 WHERE g.so_tien <> goc.so_tien
                    OR EXISTS (SELECT 1 FROM dao_lech d WHERE d.gd_id = g.gd_id)
                UNION ALL
                -- (b) Trạng thái DA_HOAN_TAC khi và chỉ khi có giao dịch đảo (Bảng 3.4)
                SELECT 'b', g.gd_id, NULL, NULL, NULL, NULL, NULL,
                       CASE WHEN dao.gd_id IS NULL THEN 'Trạng thái DA_HOAN_TAC nhưng không có giao dịch đảo'
                            ELSE 'Đã có giao dịch đảo ' || dao.gd_id || ' nhưng trạng thái vẫn là ' || g.trang_thai END
                  FROM gd_pv g
                  LEFT JOIN giao_dich dao ON dao.gd_goc_id = g.gd_id
                 WHERE (g.trang_thai = 'DA_HOAN_TAC' AND dao.gd_id IS NULL)
                    OR (g.trang_thai <> 'DA_HOAN_TAC' AND dao.gd_id IS NOT NULL)
                UNION ALL
                -- (c) so_du và so_du_sau cuối cùng đều phải bằng tổng sổ cái. Tách hai câu để biết cột nào sai.
                SELECT 'c', NULL, t.tk_id, NULL, NULL, NVL(sc.tong, 0), t.so_du, 'TAI_KHOAN.so_du lệch sổ cái'
                  FROM tk_pv t
                  LEFT JOIN so_cai sc ON sc.tk_id = t.tk_id
                 WHERE t.so_du <> NVL(sc.tong, 0)
                UNION ALL
                SELECT 'c', NULL, t.tk_id, NULL, NULL, sc.tong, sc.sau_cuoi, 'so_du_sau của bút toán cuối lệch sổ cái'
                  FROM tk_pv t
                  JOIN so_cai sc ON sc.tk_id = t.tk_id
                 WHERE sc.sau_cuoi <> sc.tong
                UNION ALL
                -- (d) Trạng thái PHONG_TOA khi và chỉ khi có bản ghi phong tỏa đang mở (BR21)
                SELECT 'd', NULL, t.tk_id, NULL, NULL, NULL, NULL,
                       CASE WHEN pt.pt_id IS NULL THEN 'Trạng thái PHONG_TOA nhưng không có bản ghi phong tỏa đang mở'
                            ELSE 'Có bản ghi phong tỏa đang mở nhưng trạng thái là ' || t.trang_thai END
                  FROM tk_pv t
                  LEFT JOIN phong_toa pt ON pt.tk_id = t.tk_id AND pt.ket_thuc IS NULL
                 WHERE (t.trang_thai = 'PHONG_TOA' AND pt.pt_id IS NULL)
                    OR (t.trang_thai <> 'PHONG_TOA' AND pt.pt_id IS NOT NULL)
                UNION ALL
                -- (e) Số dư đã chốt bằng tổng bút toán có ngay_hach_toan đến hết ngày đó (BR22)
                SELECT 'e', NULL, t.tk_id, NULL, lk.ngay, lk.tong, lk.so_du_cuoi, 'SO_DU_CUOI_NGAY lệch sổ cái'
                  FROM tk_pv t
                  JOIN luy_ke lk ON lk.tk_id = t.tk_id
                 WHERE lk.so_du_cuoi IS NOT NULL
                   AND lk.so_du_cuoi <> lk.tong
                UNION ALL
                -- (f) Loại TIET_KIEM có đúng một bản ghi TIET_KIEM (khóa chính chặn bản ghi thứ hai), loại khác không có
                SELECT 'f', NULL, t.tk_id, NULL, NULL, NULL, NULL,
                       CASE WHEN s.tk_id IS NULL THEN 'Tài khoản tiết kiệm thiếu bản ghi TIET_KIEM'
                            ELSE 'Tài khoản loại ' || t.ma_loai || ' lại có bản ghi TIET_KIEM' END
                  FROM tk_pv t
                  LEFT JOIN tiet_kiem s ON s.tk_id = t.tk_id
                 WHERE (t.ma_loai = 'TIET_KIEM' AND s.tk_id IS NULL)
                    OR (t.ma_loai <> 'TIET_KIEM' AND s.tk_id IS NOT NULL)
                UNION ALL
                -- (g) Đủ tài khoản nội bộ và đúng một hội sở (BR20). Mã chi nhánh không có cũng báo, để không hiểu là CÂN.
                SELECT 'g', NULL, NULL, cn_id, NULL, NULL, NULL,
                       CASE WHEN dang_co < phai_co THEN 'Thiếu' ELSE 'Thừa' END || ' tài khoản nội bộ ' || muc_dich
                  FROM noi_bo
                 WHERE dang_co <> phai_co
                UNION ALL
                SELECT 'g', NULL, NULL, NULL, NULL, NULL, NULL,
                       'Có ' || COUNT(*) || ' hội sở, phải có đúng một'
                  FROM chi_nhanh
                 WHERE cn_cha_id IS NULL
                HAVING p_cn_id IS NULL AND COUNT(*) <> 1
                UNION ALL
                SELECT 'g', NULL, NULL, p_cn_id, NULL, NULL, NULL, 'Không có chi nhánh này'
                  FROM dual
                 WHERE p_cn_id IS NOT NULL
                   AND NOT EXISTS (SELECT 1 FROM chi_nhanh WHERE cn_id = p_cn_id)
            )
            SELECT CAST(ma_kiem_tra AS VARCHAR2(1))   AS ma_kiem_tra,
                   CAST(gd_id AS NUMBER(10))          AS gd_id,
                   CAST(tk_id AS NUMBER(10))          AS tk_id,
                   CAST(cn_id AS NUMBER(10))          AS cn_id,
                   ngay,
                   CAST(gia_tri_dung AS NUMBER(18))   AS gia_tri_dung,
                   CAST(gia_tri_ghi AS NUMBER(18))    AS gia_tri_ghi,
                   CAST(mo_ta AS VARCHAR2(200))       AS mo_ta
              FROM lech
             ORDER BY 1, 2, 3, 4, 5;
    END doi_soat;

    -- Cộng TAI_KHOAN.so_du của mọi tài khoản, kể cả nội bộ và đã đóng; phải bằng 0 (BR17, UC15 bước 7)
    FUNCTION tong_so_du_he_thong RETURN NUMBER IS
        l_tong NUMBER;
    BEGIN
        kiem_tra_vai_tro('KIEM_TOAN_VIEN');
        SELECT NVL(SUM(so_du), 0) INTO l_tong FROM tai_khoan;
        RETURN l_tong;
    END tong_so_du_he_thong;
END pkg_bao_cao;
/
