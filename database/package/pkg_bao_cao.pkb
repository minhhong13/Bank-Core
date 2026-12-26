CREATE OR REPLACE PACKAGE BODY pkg_bao_cao AS
    -- Thân PKG_BAO_CAO. chot_so_cuoi_ngay là bản thật (M4). Hai thủ tục còn lại vẫn là stub M1, không đọc bảng,
    -- không kiểm tra vai trò, trả giá trị cố định theo contract/seed-data.md:
    --   doi_soat             con trỏ không có dòng nào (seed cân), đủ 8 cột như phần khai báo
    --   tong_so_du_he_thong  0
    -- Phần khai báo (pkg_bao_cao.pks) giữ nguyên.
    --
    -- Trình tự của chot_so_cuoi_ngay (UC19):
    --   1. Kiểm tra quyền, xin khóa ứng dụng EOD, không chờ. Phiên khác đang chốt sổ thì -20020.
    --   2. Kiểm tra ngày, ghi dòng LAN_CHOT_SO trạng thái DANG_CHAY.
    --   3. Giai đoạn 1: PKG_GIAO_DICH.tinh_lai. Còn lỗi thì dừng, chưa chốt số dư.
    --   4. Giai đoạn 2: khóa từng tài khoản, cộng bút toán đến hết ngày, ghi SO_DU_CUOI_NGAY.
    --   5. Ghi HOAN_TAT hoặc CO_LOI, nhả khóa EOD.
    -- Mỗi bước tự COMMIT (BR25) nên nơi gọi không được có thay đổi chưa lưu.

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

    -- p_nguoi_id phải là người dùng của phiên (dat_phien đặt ND_ID), và có vai trò cho phép (BR27)
    PROCEDURE kiem_tra_quyen(
        p_nguoi_id  IN NUMBER,
        p_vai_tro   IN VARCHAR2
    ) IS
        l_nd_id    NUMBER       := TO_NUMBER(SYS_CONTEXT(c_ngu_canh, 'ND_ID'));
        l_vai_tro  VARCHAR2(30) := SYS_CONTEXT(c_ngu_canh, 'VAI_TRO');
    BEGIN
        IF l_nd_id IS NULL OR p_nguoi_id IS NULL OR p_nguoi_id <> l_nd_id THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: p_nguoi_id ' || NVL(TO_CHAR(p_nguoi_id), 'NULL')
                || ' không phải người dùng của phiên');
        END IF;
        IF NVL(l_vai_tro, '-') <> p_vai_tro THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: vai trò ' || NVL(l_vai_tro, 'trống')
                || ' không được làm thao tác này');
        END IF;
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
