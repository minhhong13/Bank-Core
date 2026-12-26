CREATE OR REPLACE PACKAGE BODY pkg_giao_dich AS
    -- Thân thật của PKG_GIAO_DICH (M3, tinh_lai ở M4), thay bản stub M1. Phần khai báo (pkg_giao_dich.pks) giữ nguyên.
    -- nap_tien_mo_tai_khoan và tat_toan chỉ PKG_TAI_KHOAN gọi được (ACCESSIBLE BY), xem phần khai báo.
    --
    -- Trình tự chung của chuyen_tien, nap_tien, rut_tien, hoan_tac:
    --   1. Kiểm tra p_nguoi_id trùng ND_ID trong ngữ cảnh CTX_NGAN_HANG và vai trò được phép (BR27).
    --   2. Ghi YEU_CAU trước mọi kiểm tra nghiệp vụ (BR04). Mã đã có thì trả kết quả đã lưu, hoặc -20015.
    --   3. Kiểm tra số tiền trên tham số (BR07), tìm các tài khoản liên quan.
    --   4. Khóa các tài khoản theo tk_id tăng dần (BR08), sau đó mới kiểm tra trạng thái, loại, số dư, hạn mức,
    --      tồn quỹ. Hai yêu cầu đồng thời trên cùng tài khoản vì vậy chạy lần lượt (TC01, TC02, TC14).
    --   5. Lấy ngày hạch toán sau khi đã khóa (BR24), ghi GIAO_DICH và mọi bút toán bằng một câu INSERT (BR01),
    --      cập nhật so_du, lưu kết quả vào YEU_CAU. Không COMMIT hay ROLLBACK (BR25).
    -- Quy ước số dư: Có cộng, Nợ trừ, kể cả tài khoản nội bộ (BR17). Tồn quỹ tiền mặt là số dư tài khoản quỹ
    -- đổi dấu (BR20). Dòng bút toán Nợ đứng trước dòng Có, như dữ liệu seed.
    --
    -- Riêng tinh_lai là giai đoạn 1 của chốt sổ nên COMMIT sau từng tài khoản (UC19 bước 4, ngoại lệ của BR25).

    c_ngu_canh  CONSTANT VARCHAR2(30) := 'CTX_NGAN_HANG';
    c_tien_max  CONSTANT NUMBER := 999999999999999999;    -- giới hạn của cột NUMBER(18)

    -- Một tài khoản cùng các thuộc tính của loại tài khoản
    TYPE t_tk IS RECORD (
        tk_id            tai_khoan.tk_id%TYPE,
        so_tai_khoan     tai_khoan.so_tai_khoan%TYPE,
        kh_id            tai_khoan.kh_id%TYPE,
        muc_dich         tai_khoan.muc_dich_noi_bo%TYPE,
        cn_id            tai_khoan.cn_id%TYPE,
        so_du            tai_khoan.so_du%TYPE,
        trang_thai       tai_khoan.trang_thai%TYPE,
        ma_loai          loai_tai_khoan.ma_loai%TYPE,
        so_du_toi_thieu  loai_tai_khoan.so_du_toi_thieu%TYPE,
        han_muc_moi_gd   loai_tai_khoan.han_muc_moi_gd%TYPE,
        han_muc_ngay     loai_tai_khoan.han_muc_ngay%TYPE,
        phi              loai_tai_khoan.phi_chuyen_tien%TYPE
    );

    TYPE t_ds_so IS TABLE OF NUMBER INDEX BY PLS_INTEGER;

    -- Ngày nghiệp vụ theo giờ Việt Nam, đúng công thức của BR24
    FUNCTION ngay_nghiep_vu RETURN DATE IS
        l_ngay DATE;
    BEGIN
        SELECT TRUNC(CAST(SYSTIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh' AS DATE)) INTO l_ngay FROM dual;
        RETURN l_ngay;
    END ngay_nghiep_vu;

    -- Thời điểm hiện tại theo giờ Việt Nam cho GIAO_DICH.thoi_gian, không phụ thuộc múi giờ máy chủ
    FUNCTION bay_gio RETURN TIMESTAMP IS
        l_bay_gio TIMESTAMP;
    BEGIN
        SELECT CAST(SYSTIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh' AS TIMESTAMP) INTO l_bay_gio FROM dual;
        RETURN l_bay_gio;
    END bay_gio;

    -- Chi nhánh của nhân viên trong phiên; NULL với khách hàng
    FUNCTION cn_id_phien RETURN NUMBER IS
    BEGIN
        RETURN TO_NUMBER(SYS_CONTEXT(c_ngu_canh, 'CN_ID'));
    END cn_id_phien;

    -- Vai trò trong ngữ cảnh phải là một trong các vai trò cho phép (BR27)
    PROCEDURE kiem_tra_vai_tro(
        p_vai_tro_1  IN VARCHAR2,
        p_vai_tro_2  IN VARCHAR2 DEFAULT NULL
    ) IS
        l_vai_tro VARCHAR2(30) := SYS_CONTEXT(c_ngu_canh, 'VAI_TRO');
    BEGIN
        IF NVL(l_vai_tro, '-') NOT IN (p_vai_tro_1, NVL(p_vai_tro_2, p_vai_tro_1)) THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: vai trò ' || NVL(l_vai_tro, 'trống')
                || ' không được làm thao tác này');
        END IF;
    END kiem_tra_vai_tro;

    -- p_nguoi_id phải là người dùng của phiên (dat_phien đặt ND_ID), và có vai trò cho phép (BR27)
    PROCEDURE kiem_tra_quyen(
        p_nguoi_id   IN NUMBER,
        p_vai_tro_1  IN VARCHAR2,
        p_vai_tro_2  IN VARCHAR2 DEFAULT NULL
    ) IS
        l_nd_id NUMBER := TO_NUMBER(SYS_CONTEXT(c_ngu_canh, 'ND_ID'));
    BEGIN
        IF l_nd_id IS NULL OR p_nguoi_id IS NULL OR p_nguoi_id <> l_nd_id THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: p_nguoi_id ' || NVL(TO_CHAR(p_nguoi_id), 'NULL')
                || ' không phải người dùng của phiên');
        END IF;
        kiem_tra_vai_tro(p_vai_tro_1, p_vai_tro_2);
    END kiem_tra_quyen;

    -- Số tiền là số nguyên đồng lớn hơn 0 và vừa cột NUMBER(18). Kiểm tra trên tham số vì cột tự làm tròn (BR07).
    PROCEDURE kiem_tra_so_tien(
        p_so_tien  IN NUMBER
    ) IS
    BEGIN
        IF p_so_tien IS NULL OR p_so_tien <= 0 OR p_so_tien <> TRUNC(p_so_tien) OR p_so_tien > c_tien_max THEN
            RAISE_APPLICATION_ERROR(-20007, 'INVALID_AMOUNT: số tiền ' || NVL(TO_CHAR(p_so_tien), 'NULL')
                || ' không phải số nguyên đồng lớn hơn 0');
        END IF;
    END kiem_tra_so_tien;

    -- Ghi YEU_CAU trước mọi kiểm tra nghiệp vụ (BR04). Trả NULL với yêu cầu mới. Mã đã có với cùng loại, cùng
    -- người, cùng nội dung thì trả ket_qua đã lưu; khác thì -20015. Hai yêu cầu cùng mã đến đồng thời: câu INSERT
    -- sau chờ khóa chính, yêu cầu trước COMMIT thì câu sau nhận DUP_VAL_ON_INDEX và đọc được kết quả đã lưu.
    -- Yêu cầu trước ROLLBACK thì dòng YEU_CAU cũng mất, câu sau chạy như yêu cầu mới.
    FUNCTION ghi_yeu_cau(
        p_ma_tham_chieu  IN VARCHAR2,
        p_loai           IN VARCHAR2,
        p_nguoi_id       IN NUMBER,
        p_noi_dung       IN VARCHAR2
    ) RETURN VARCHAR2 IS
        l_loai      yeu_cau.loai_yeu_cau%TYPE;
        l_nd_id     yeu_cau.nd_id%TYPE;
        l_noi_dung  VARCHAR2(32767);
        l_ket_qua   VARCHAR2(32767);
    BEGIN
        INSERT INTO yeu_cau (ma_tham_chieu, loai_yeu_cau, nd_id, noi_dung)
        VALUES (p_ma_tham_chieu, p_loai, p_nguoi_id, p_noi_dung);
        RETURN NULL;
    EXCEPTION
        WHEN DUP_VAL_ON_INDEX THEN
            SELECT loai_yeu_cau, nd_id, noi_dung, ket_qua
              INTO l_loai, l_nd_id, l_noi_dung, l_ket_qua
              FROM yeu_cau
             WHERE ma_tham_chieu = p_ma_tham_chieu;
            IF l_loai = p_loai AND l_nd_id = p_nguoi_id AND l_noi_dung = p_noi_dung AND l_ket_qua IS NOT NULL THEN
                RETURN l_ket_qua;
            END IF;
            RAISE_APPLICATION_ERROR(-20015, 'REFERENCE_CONFLICT: mã tham chiếu ' || p_ma_tham_chieu
                || ' đã dùng cho một yêu cầu khác loại, khác người hoặc khác nội dung');
    END ghi_yeu_cau;

    -- Lưu kết quả vào YEU_CAU để lần gửi lại cùng mã nhận đúng kết quả này (BR04)
    PROCEDURE luu_ket_qua(
        p_ma_tham_chieu  IN VARCHAR2,
        p_gd_id          IN NUMBER,
        p_so_du          IN NUMBER
    ) IS
    BEGIN
        UPDATE yeu_cau
           SET ket_qua = JSON_OBJECT('gd_id' VALUE p_gd_id, 'so_du' VALUE p_so_du ABSENT ON NULL
                                     RETURNING VARCHAR2(4000))
         WHERE ma_tham_chieu = p_ma_tham_chieu;
    END luu_ket_qua;

    -- Lấy một số trong ket_qua đã lưu
    FUNCTION so_trong_ket_qua(
        p_ket_qua  IN VARCHAR2,
        p_khoa     IN VARCHAR2
    ) RETURN NUMBER IS
        l_so NUMBER;
    BEGIN
        IF p_khoa = 'gd_id' THEN
            SELECT JSON_VALUE(p_ket_qua, '$.gd_id' RETURNING NUMBER) INTO l_so FROM dual;
        ELSE
            SELECT JSON_VALUE(p_ket_qua, '$.so_du' RETURNING NUMBER) INTO l_so FROM dual;
        END IF;
        RETURN l_so;
    END so_trong_ket_qua;

    -- Đọc tài khoản và loại tài khoản. Không có tài khoản thì NO_DATA_FOUND. Sau khi đã khóa dòng, lần đọc này
    -- thấy số dư và trạng thái mới nhất.
    FUNCTION doc_tk(
        p_tk_id  IN NUMBER
    ) RETURN t_tk IS
        l_tk t_tk;
    BEGIN
        SELECT tk.tk_id, tk.so_tai_khoan, tk.kh_id, tk.muc_dich_noi_bo, tk.cn_id, tk.so_du, tk.trang_thai,
               ltk.ma_loai, ltk.so_du_toi_thieu, ltk.han_muc_moi_gd, ltk.han_muc_ngay, ltk.phi_chuyen_tien
          INTO l_tk
          FROM tai_khoan tk
          JOIN loai_tai_khoan ltk ON ltk.ltk_id = tk.ltk_id
         WHERE tk.tk_id = p_tk_id;
        RETURN l_tk;
    END doc_tk;

    -- Tìm tài khoản theo số tài khoản (p_so_tai_khoan khác NULL) hoặc theo tk_id; không có thì -20005
    FUNCTION tim_tk(
        p_tk_id         IN NUMBER,
        p_so_tai_khoan  IN VARCHAR2
    ) RETURN t_tk IS
        l_tk_id NUMBER := p_tk_id;
    BEGIN
        IF p_so_tai_khoan IS NOT NULL THEN
            SELECT tk_id INTO l_tk_id FROM tai_khoan WHERE so_tai_khoan = p_so_tai_khoan;
        END IF;
        RETURN doc_tk(l_tk_id);
    EXCEPTION
        WHEN NO_DATA_FOUND THEN
            RAISE_APPLICATION_ERROR(-20005, 'ACCOUNT_NOT_FOUND: không có tài khoản '
                || NVL(p_so_tai_khoan, NVL(TO_CHAR(p_tk_id), 'NULL')));
    END tim_tk;

    -- Số dư hiện tại của tài khoản đã khóa
    FUNCTION so_du_hien_tai(
        p_tk_id  IN NUMBER
    ) RETURN NUMBER IS
        l_so_du NUMBER;
    BEGIN
        SELECT so_du INTO l_so_du FROM tai_khoan WHERE tk_id = p_tk_id;
        RETURN l_so_du;
    END so_du_hien_tai;

    -- Khóa các tài khoản theo tk_id tăng dần (BR08), bỏ qua NULL và tk_id lặp lại
    PROCEDURE khoa_theo_thu_tu(
        p_ds  IN t_ds_so
    ) IS
        l_ds     t_ds_so := p_ds;
        l_tam    NUMBER;
        l_truoc  NUMBER;
        l_tk_id  NUMBER;
        l_khoa   NUMBER;
    BEGIN
        FOR i IN 2 .. l_ds.COUNT LOOP
            FOR j IN REVERSE 2 .. i LOOP
                EXIT WHEN NVL(l_ds(j - 1), -1) <= NVL(l_ds(j), -1);
                l_tam       := l_ds(j);
                l_ds(j)     := l_ds(j - 1);
                l_ds(j - 1) := l_tam;
            END LOOP;
        END LOOP;
        FOR i IN 1 .. l_ds.COUNT LOOP
            l_tk_id := l_ds(i);
            IF l_tk_id IS NOT NULL AND (l_truoc IS NULL OR l_tk_id <> l_truoc) THEN
                SELECT tk_id INTO l_khoa FROM tai_khoan WHERE tk_id = l_tk_id FOR UPDATE;
                l_truoc := l_tk_id;
            END IF;
        END LOOP;
    END khoa_theo_thu_tu;

    -- Chi nhánh p_cn_id thuộc phạm vi của phiên: chi nhánh CN_ID trong ngữ cảnh và các chi nhánh cấp dưới (BR14)
    FUNCTION trong_pham_vi(
        p_cn_id  IN NUMBER
    ) RETURN BOOLEAN IS
        l_goc  NUMBER := cn_id_phien;
        l_dem  NUMBER;
    BEGIN
        SELECT COUNT(*) INTO l_dem
          FROM chi_nhanh
         WHERE cn_id = p_cn_id
         START WITH cn_id = l_goc
         CONNECT BY PRIOR cn_id = cn_cha_id;
        RETURN l_dem > 0;
    END trong_pham_vi;

    -- Tài khoản dùng làm nguồn phải thuộc quyền của phiên (BR14): khách hàng chỉ dùng tài khoản của mình,
    -- giao dịch viên chỉ dùng tài khoản thuộc chi nhánh mình và chi nhánh cấp dưới
    PROCEDURE kiem_tra_pham_vi(
        p_tk  IN t_tk
    ) IS
        l_kh_id NUMBER;
    BEGIN
        IF SYS_CONTEXT(c_ngu_canh, 'VAI_TRO') = 'KHACH_HANG' THEN
            SELECT kh_id INTO l_kh_id FROM nguoi_dung WHERE nd_id = TO_NUMBER(SYS_CONTEXT(c_ngu_canh, 'ND_ID'));
            IF p_tk.kh_id IS NULL OR l_kh_id IS NULL OR p_tk.kh_id <> l_kh_id THEN
                RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: tài khoản ' || p_tk.so_tai_khoan
                    || ' không phải của khách hàng đang đăng nhập');
            END IF;
        ELSIF NOT trong_pham_vi(p_tk.cn_id) THEN
            RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: tài khoản ' || p_tk.so_tai_khoan
                || ' ngoài phạm vi chi nhánh của người dùng');
        END IF;
    END kiem_tra_pham_vi;

    -- Tài khoản QUY_TIEN_MAT của chi nhánh (BR20). Script khởi tạo tạo đủ cho mọi chi nhánh, nên không có là lỗi
    -- dữ liệu: để NO_DATA_FOUND đi lên.
    FUNCTION tk_quy(
        p_cn_id  IN NUMBER
    ) RETURN NUMBER IS
        l_tk_id NUMBER;
    BEGIN
        SELECT tk_id INTO l_tk_id FROM tai_khoan WHERE cn_id = p_cn_id AND muc_dich_noi_bo = 'QUY_TIEN_MAT';
        RETURN l_tk_id;
    END tk_quy;

    -- Tài khoản nội bộ THU_PHI, CHI_LAI hoặc NGUON_VON: hội sở có đúng một tài khoản mỗi loại (BR20)
    FUNCTION tk_hoi_so(
        p_muc_dich  IN VARCHAR2
    ) RETURN NUMBER IS
        l_tk_id NUMBER;
    BEGIN
        SELECT tk.tk_id INTO l_tk_id
          FROM tai_khoan tk
          JOIN chi_nhanh cn ON cn.cn_id = tk.cn_id
         WHERE cn.cn_cha_id IS NULL
           AND tk.muc_dich_noi_bo = p_muc_dich;
        RETURN l_tk_id;
    END tk_hoi_so;

    -- Tổng tiền gốc đã chuyển đi và rút từ tài khoản trong ngày hạch toán p_ngay, bỏ giao dịch đã hoàn tác (BR07)
    FUNCTION da_dung_trong_ngay(
        p_tk_id  IN NUMBER,
        p_ngay   IN DATE
    ) RETURN NUMBER IS
        l_tong NUMBER;
    BEGIN
        SELECT NVL(SUM(gd.so_tien), 0) INTO l_tong
          FROM giao_dich gd
         WHERE gd.ngay_hach_toan = p_ngay
           AND gd.loai_gd IN ('CHUYEN_TIEN', 'RUT_TIEN')
           AND gd.trang_thai = 'THANH_CONG'
           AND EXISTS (SELECT 1
                         FROM but_toan bt
                        WHERE bt.gd_id = gd.gd_id
                          AND bt.tk_id = p_tk_id
                          AND bt.loai_but_toan = 'NO');
        RETURN l_tong;
    END da_dung_trong_ngay;

    -- Số tiền gốc không vượt hạn mức mỗi giao dịch và hạn mức còn lại trong ngày; hạn mức NULL là không giới hạn (BR07)
    FUNCTION trong_han_muc(
        p_tk       IN t_tk,
        p_so_tien  IN NUMBER,
        p_ngay     IN DATE
    ) RETURN BOOLEAN IS
    BEGIN
        IF p_tk.han_muc_moi_gd IS NOT NULL AND p_so_tien > p_tk.han_muc_moi_gd THEN
            RETURN FALSE;
        END IF;
        IF p_tk.han_muc_ngay IS NOT NULL AND da_dung_trong_ngay(p_tk.tk_id, p_ngay) + p_so_tien > p_tk.han_muc_ngay THEN
            RETURN FALSE;
        END IF;
        RETURN TRUE;
    END trong_han_muc;

    -- Biến động số dư của một dòng bút toán: Có cộng, Nợ trừ (BR17)
    FUNCTION bien_dong(
        p_loai     IN VARCHAR2,
        p_so_tien  IN NUMBER
    ) RETURN NUMBER IS
    BEGIN
        RETURN CASE p_loai WHEN 'CO' THEN p_so_tien ELSE -p_so_tien END;
    END bien_dong;

    -- Ghi GIAO_DICH và mọi bút toán bằng một câu INSERT (BR01), rồi cập nhật so_du. Hai hoặc ba dòng: p_tk_3 NULL
    -- là không có dòng 3. Nơi gọi phải đã khóa các tài khoản (BR08) và lấy p_ngay sau khi khóa (BR24).
    -- so_du_sau tính từ số dư hiện tại; hai dòng cùng tài khoản thì dòng sau tính tiếp từ dòng trước.
    -- Mã tham chiếu trùng một giao dịch đã có (ví dụ giao dịch seed) thì -20015. Trùng gd_goc_id thì đẩy
    -- DUP_VAL_ON_INDEX lên cho hoan_tac xử lý.
    PROCEDURE ghi_giao_dich(
        p_loai_gd        IN  VARCHAR2,
        p_so_tien        IN  NUMBER,
        p_mo_ta          IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        p_cn_id          IN  NUMBER,
        p_gd_goc_id      IN  NUMBER,
        p_ngay           IN  DATE,
        p_tk_1           IN  NUMBER,
        p_loai_1         IN  VARCHAR2,
        p_tien_1         IN  NUMBER,
        p_tk_2           IN  NUMBER,
        p_loai_2         IN  VARCHAR2,
        p_tien_2         IN  NUMBER,
        p_tk_3           IN  NUMBER,
        p_loai_3         IN  VARCHAR2,
        p_tien_3         IN  NUMBER,
        o_gd_id          OUT NUMBER
    ) IS
        l_gd_id    NUMBER;
        l_so_dong  PLS_INTEGER;
        l_sau_1    NUMBER;
        l_sau_2    NUMBER;
        l_sau_3    NUMBER;
        l_bay_gio  TIMESTAMP := bay_gio;
    BEGIN
        l_so_dong := CASE WHEN p_tk_3 IS NULL THEN 2 ELSE 3 END;
        l_sau_1 := so_du_hien_tai(p_tk_1) + bien_dong(p_loai_1, p_tien_1);
        IF p_tk_2 = p_tk_1 THEN
            l_sau_2 := l_sau_1 + bien_dong(p_loai_2, p_tien_2);
        ELSE
            l_sau_2 := so_du_hien_tai(p_tk_2) + bien_dong(p_loai_2, p_tien_2);
        END IF;
        IF l_so_dong = 3 THEN
            IF p_tk_3 = p_tk_2 THEN
                l_sau_3 := l_sau_2 + bien_dong(p_loai_3, p_tien_3);
            ELSIF p_tk_3 = p_tk_1 THEN
                l_sau_3 := l_sau_1 + bien_dong(p_loai_3, p_tien_3);
            ELSE
                l_sau_3 := so_du_hien_tai(p_tk_3) + bien_dong(p_loai_3, p_tien_3);
            END IF;
        END IF;

        BEGIN
            INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, gd_goc_id, nd_id, thoi_gian,
                                   ngay_hach_toan, cn_id)
            VALUES (p_ma_tham_chieu, p_loai_gd, p_so_tien, p_mo_ta, p_gd_goc_id, p_nguoi_id, l_bay_gio,
                    p_ngay, p_cn_id)
            RETURNING gd_id INTO l_gd_id;
        EXCEPTION
            WHEN DUP_VAL_ON_INDEX THEN
                IF INSTR(SQLERRM, 'UQ_GIAO_DICH_MA_THAM_CHIEU') > 0 THEN
                    RAISE_APPLICATION_ERROR(-20015, 'REFERENCE_CONFLICT: mã tham chiếu ' || p_ma_tham_chieu
                        || ' đã dùng cho một giao dịch khác');
                END IF;
                RAISE;
        END;

        INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
        SELECT l_gd_id, 1, p_tk_1, p_loai_1, p_tien_1, l_sau_1 FROM dual
        UNION ALL
        SELECT l_gd_id, 2, p_tk_2, p_loai_2, p_tien_2, l_sau_2 FROM dual
        UNION ALL
        SELECT l_gd_id, 3, p_tk_3, p_loai_3, p_tien_3, l_sau_3 FROM dual WHERE l_so_dong = 3;

        -- Cập nhật theo thứ tự dòng: tài khoản lặp lại thì lần cập nhật sau mang số dư cuối cùng
        UPDATE tai_khoan SET so_du = l_sau_1 WHERE tk_id = p_tk_1;
        UPDATE tai_khoan SET so_du = l_sau_2 WHERE tk_id = p_tk_2;
        IF l_so_dong = 3 THEN
            UPDATE tai_khoan SET so_du = l_sau_3 WHERE tk_id = p_tk_3;
        END IF;
        o_gd_id := l_gd_id;
    END ghi_giao_dich;

    -- Phần ghi của nạp tiền mặt, dùng chung cho nap_tien và tiền gửi ban đầu khi mở tài khoản (UC07 bước 6).
    -- Nợ quỹ tiền mặt của chi nhánh người thực hiện, Có tài khoản p_tk_id. Nơi gọi đã ghi YEU_CAU và kiểm tra
    -- số tiền. p_cho_tiet_kiem chỉ TRUE khi mở tài khoản tiết kiệm: tiết kiệm chỉ nhận tiền gửi ban đầu (BR18).
    PROCEDURE ghi_nap_tien(
        p_tk_id          IN  NUMBER,
        p_so_tien        IN  NUMBER,
        p_mo_ta          IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        p_cho_tiet_kiem  IN  BOOLEAN,
        o_gd_id          OUT NUMBER,
        o_so_du_moi      OUT NUMBER
    ) IS
        l_tk    t_tk;
        l_quy   NUMBER;
        l_ngay  DATE;
        l_ds    t_ds_so;
    BEGIN
        l_tk  := tim_tk(p_tk_id, NULL);
        l_quy := tk_quy(cn_id_phien);
        l_ds(1) := l_tk.tk_id;
        l_ds(2) := l_quy;
        khoa_theo_thu_tu(l_ds);
        l_tk   := doc_tk(l_tk.tk_id);
        l_ngay := ngay_nghiep_vu;
        -- UC08 bước 4: trạng thái rồi loại. Tài khoản phong tỏa vẫn được nạp (BR06).
        IF l_tk.trang_thai = 'DONG' THEN
            RAISE_APPLICATION_ERROR(-20003, 'ACCOUNT_CLOSED: tài khoản ' || l_tk.so_tai_khoan || ' đã đóng');
        END IF;
        IF l_tk.ma_loai = 'NOI_BO' OR (l_tk.ma_loai = 'TIET_KIEM' AND NOT p_cho_tiet_kiem) THEN
            RAISE_APPLICATION_ERROR(-20013, 'ACCOUNT_TYPE_NOT_ALLOWED: không nạp tiền vào tài khoản '
                || LOWER(l_tk.ma_loai) || ' ' || l_tk.so_tai_khoan || ' (BR18)');
        END IF;
        ghi_giao_dich('NAP_TIEN', p_so_tien, p_mo_ta, p_ma_tham_chieu, p_nguoi_id, cn_id_phien, NULL, l_ngay,
                      l_quy, 'NO', p_so_tien,
                      l_tk.tk_id, 'CO', p_so_tien,
                      NULL, NULL, NULL,
                      o_gd_id);
        o_so_du_moi := so_du_hien_tai(l_tk.tk_id);
    END ghi_nap_tien;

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
        l_noi_dung  VARCHAR2(4000);
        l_ket_qua   VARCHAR2(32767);
        l_nguon     t_tk;
        l_dich      t_tk;
        l_phi       NUMBER;
        l_tk_phi    NUMBER;
        l_ngay      DATE;
        l_ds        t_ds_so;
        l_gd_id     NUMBER;
    BEGIN
        kiem_tra_quyen(p_nguoi_id, 'KHACH_HANG', 'GIAO_DICH_VIEN');
        SELECT JSON_OBJECT('nguon' VALUE p_tk_nguon, 'dich' VALUE p_tk_dich, 'so_tien' VALUE p_so_tien,
                           'mo_ta' VALUE p_mo_ta RETURNING VARCHAR2(4000))
          INTO l_noi_dung FROM dual;
        l_ket_qua := ghi_yeu_cau(p_ma_tham_chieu, 'CHUYEN_TIEN', p_nguoi_id, l_noi_dung);
        IF l_ket_qua IS NOT NULL THEN
            o_gd_id       := so_trong_ket_qua(l_ket_qua, 'gd_id');
            o_so_du_nguon := so_trong_ket_qua(l_ket_qua, 'so_du');
            RETURN;
        END IF;

        kiem_tra_so_tien(p_so_tien);
        l_nguon := tim_tk(NULL, p_tk_nguon);
        l_dich  := tim_tk(NULL, p_tk_dich);
        IF l_nguon.tk_id = l_dich.tk_id THEN
            RAISE_APPLICATION_ERROR(-20006, 'SAME_ACCOUNT: tài khoản nhận trùng tài khoản nguồn ' || p_tk_nguon);
        END IF;
        kiem_tra_pham_vi(l_nguon);
        -- Phí theo loại tài khoản nguồn. Có phí thì thêm dòng Có THU_PHI và khóa cả tài khoản đó (UC05 bước 5).
        l_phi := l_nguon.phi;
        IF l_phi > 0 THEN
            l_tk_phi := tk_hoi_so('THU_PHI');
        END IF;
        l_ds(1) := l_nguon.tk_id;
        l_ds(2) := l_dich.tk_id;
        l_ds(3) := l_tk_phi;
        khoa_theo_thu_tu(l_ds);
        l_nguon := doc_tk(l_nguon.tk_id);
        l_dich  := doc_tk(l_dich.tk_id);
        l_ngay  := ngay_nghiep_vu;

        -- UC05 bước 6: trạng thái và loại của hai tài khoản, số dư sau khi trừ cả phí, hạn mức trên tiền gốc
        IF l_nguon.trang_thai = 'DONG' OR l_dich.trang_thai = 'DONG' THEN
            RAISE_APPLICATION_ERROR(-20003, 'ACCOUNT_CLOSED: tài khoản '
                || CASE WHEN l_nguon.trang_thai = 'DONG' THEN p_tk_nguon ELSE p_tk_dich END || ' đã đóng');
        END IF;
        IF l_nguon.trang_thai = 'PHONG_TOA' THEN
            RAISE_APPLICATION_ERROR(-20002, 'ACCOUNT_FROZEN: tài khoản nguồn ' || p_tk_nguon || ' đang bị phong tỏa');
        END IF;
        IF l_nguon.ma_loai <> 'THANH_TOAN' OR l_dich.ma_loai <> 'THANH_TOAN' THEN
            RAISE_APPLICATION_ERROR(-20013, 'ACCOUNT_TYPE_NOT_ALLOWED: chỉ chuyển giữa hai tài khoản thanh toán'
                || ' (BR10, BR18)');
        END IF;
        IF l_nguon.so_du - p_so_tien - l_phi < l_nguon.so_du_toi_thieu THEN
            RAISE_APPLICATION_ERROR(-20001, 'INSUFFICIENT_FUNDS: số dư ' || l_nguon.so_du
                || ' không đủ chuyển ' || p_so_tien || ' và phí ' || l_phi || ', còn phải giữ tối thiểu '
                || l_nguon.so_du_toi_thieu);
        END IF;
        IF NOT trong_han_muc(l_nguon, p_so_tien, l_ngay) THEN
            RAISE_APPLICATION_ERROR(-20004, 'LIMIT_EXCEEDED: vượt hạn mức mỗi giao dịch hoặc hạn mức trong ngày');
        END IF;

        IF l_tk_phi IS NULL THEN
            ghi_giao_dich('CHUYEN_TIEN', p_so_tien, p_mo_ta, p_ma_tham_chieu, p_nguoi_id, cn_id_phien, NULL, l_ngay,
                          l_nguon.tk_id, 'NO', p_so_tien,
                          l_dich.tk_id, 'CO', p_so_tien,
                          NULL, NULL, NULL,
                          l_gd_id);
        ELSE
            ghi_giao_dich('CHUYEN_TIEN', p_so_tien, p_mo_ta, p_ma_tham_chieu, p_nguoi_id, cn_id_phien, NULL, l_ngay,
                          l_nguon.tk_id, 'NO', p_so_tien + l_phi,
                          l_dich.tk_id, 'CO', p_so_tien,
                          l_tk_phi, 'CO', l_phi,
                          l_gd_id);
        END IF;
        o_gd_id       := l_gd_id;
        o_so_du_nguon := so_du_hien_tai(l_nguon.tk_id);
        luu_ket_qua(p_ma_tham_chieu, o_gd_id, o_so_du_nguon);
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
        l_noi_dung  VARCHAR2(4000);
        l_ket_qua   VARCHAR2(32767);
    BEGIN
        kiem_tra_quyen(p_nguoi_id, 'GIAO_DICH_VIEN');
        SELECT JSON_OBJECT('tk_id' VALUE p_tk_id, 'so_tien' VALUE p_so_tien, 'mo_ta' VALUE p_mo_ta
                           RETURNING VARCHAR2(4000))
          INTO l_noi_dung FROM dual;
        l_ket_qua := ghi_yeu_cau(p_ma_tham_chieu, 'NAP_TIEN', p_nguoi_id, l_noi_dung);
        IF l_ket_qua IS NOT NULL THEN
            o_gd_id     := so_trong_ket_qua(l_ket_qua, 'gd_id');
            o_so_du_moi := so_trong_ket_qua(l_ket_qua, 'so_du');
            RETURN;
        END IF;

        kiem_tra_so_tien(p_so_tien);
        -- Nạp tiền không tính hạn mức (BR07); tài khoản ở chi nhánh nào cũng nạp được (BR14)
        ghi_nap_tien(p_tk_id, p_so_tien, p_mo_ta, p_ma_tham_chieu, p_nguoi_id, FALSE, o_gd_id, o_so_du_moi);
        luu_ket_qua(p_ma_tham_chieu, o_gd_id, o_so_du_moi);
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
        l_noi_dung  VARCHAR2(4000);
        l_ket_qua   VARCHAR2(32767);
        l_tk        t_tk;
        l_quy       t_tk;
        l_ngay      DATE;
        l_ds        t_ds_so;
        l_gd_id     NUMBER;
    BEGIN
        kiem_tra_quyen(p_nguoi_id, 'GIAO_DICH_VIEN');
        SELECT JSON_OBJECT('tk_id' VALUE p_tk_id, 'so_tien' VALUE p_so_tien, 'mo_ta' VALUE p_mo_ta
                           RETURNING VARCHAR2(4000))
          INTO l_noi_dung FROM dual;
        l_ket_qua := ghi_yeu_cau(p_ma_tham_chieu, 'RUT_TIEN', p_nguoi_id, l_noi_dung);
        IF l_ket_qua IS NOT NULL THEN
            o_gd_id     := so_trong_ket_qua(l_ket_qua, 'gd_id');
            o_so_du_moi := so_trong_ket_qua(l_ket_qua, 'so_du');
            RETURN;
        END IF;

        kiem_tra_so_tien(p_so_tien);
        l_tk := tim_tk(p_tk_id, NULL);
        -- Giao dịch viên chỉ rút từ tài khoản thuộc phạm vi chi nhánh (BR14); backend cũng kiểm tra (UC09 2b)
        kiem_tra_pham_vi(l_tk);
        l_ds(1) := l_tk.tk_id;
        l_ds(2) := tk_quy(cn_id_phien);
        khoa_theo_thu_tu(l_ds);
        l_tk   := doc_tk(l_tk.tk_id);
        l_quy  := doc_tk(l_ds(2));
        l_ngay := ngay_nghiep_vu;

        -- UC09 bước 4: trạng thái, loại, số dư tối thiểu, hạn mức, tồn quỹ
        IF l_tk.trang_thai = 'DONG' THEN
            RAISE_APPLICATION_ERROR(-20003, 'ACCOUNT_CLOSED: tài khoản ' || l_tk.so_tai_khoan || ' đã đóng');
        END IF;
        IF l_tk.trang_thai = 'PHONG_TOA' THEN
            RAISE_APPLICATION_ERROR(-20002, 'ACCOUNT_FROZEN: tài khoản ' || l_tk.so_tai_khoan || ' đang bị phong tỏa');
        END IF;
        IF l_tk.ma_loai <> 'THANH_TOAN' THEN
            RAISE_APPLICATION_ERROR(-20013, 'ACCOUNT_TYPE_NOT_ALLOWED: chỉ rút tiền mặt từ tài khoản thanh toán,'
                || ' tiết kiệm tất toán qua UC13 (BR10, BR18)');
        END IF;
        IF l_tk.so_du - p_so_tien < l_tk.so_du_toi_thieu THEN
            RAISE_APPLICATION_ERROR(-20001, 'INSUFFICIENT_FUNDS: số dư ' || l_tk.so_du || ' không đủ rút '
                || p_so_tien || ', còn phải giữ tối thiểu ' || l_tk.so_du_toi_thieu);
        END IF;
        IF NOT trong_han_muc(l_tk, p_so_tien, l_ngay) THEN
            RAISE_APPLICATION_ERROR(-20004, 'LIMIT_EXCEEDED: vượt hạn mức mỗi giao dịch hoặc hạn mức trong ngày');
        END IF;
        IF -l_quy.so_du < p_so_tien THEN
            RAISE_APPLICATION_ERROR(-20016, 'CASH_INSUFFICIENT: tồn quỹ ' || (-l_quy.so_du)
                || ' không đủ chi ' || p_so_tien || ' (BR20)');
        END IF;

        ghi_giao_dich('RUT_TIEN', p_so_tien, p_mo_ta, p_ma_tham_chieu, p_nguoi_id, cn_id_phien, NULL, l_ngay,
                      l_tk.tk_id, 'NO', p_so_tien,
                      l_quy.tk_id, 'CO', p_so_tien,
                      NULL, NULL, NULL,
                      l_gd_id);
        o_gd_id     := l_gd_id;
        o_so_du_moi := so_du_hien_tai(l_tk.tk_id);
        luu_ket_qua(p_ma_tham_chieu, o_gd_id, o_so_du_moi);
    END rut_tien;

    PROCEDURE hoan_tac(
        p_gd_id          IN  NUMBER,
        p_ly_do          IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_moi_id      OUT NUMBER
    ) IS
        l_noi_dung    VARCHAR2(4000);
        l_ket_qua     VARCHAR2(32767);
        l_loai_gd     giao_dich.loai_gd%TYPE;
        l_trang_thai  giao_dich.trang_thai%TYPE;
        l_so_tien     giao_dich.so_tien%TYPE;
        l_so_dong     PLS_INTEGER := 0;
        l_tk_ds       t_ds_so;
        l_tien_ds     t_ds_so;
        l_loai_ds     t_ds_so;     -- 1 là dòng gốc Nợ, 0 là dòng gốc Có
        l_tk          t_tk;
        l_dem         NUMBER;
        l_ngay        DATE;
        l_gd_moi      NUMBER;
    BEGIN
        kiem_tra_quyen(p_nguoi_id, 'GIAO_DICH_VIEN');
        SELECT JSON_OBJECT('gd_id' VALUE p_gd_id, 'ly_do' VALUE p_ly_do RETURNING VARCHAR2(4000))
          INTO l_noi_dung FROM dual;
        l_ket_qua := ghi_yeu_cau(p_ma_tham_chieu, 'HOAN_TAC', p_nguoi_id, l_noi_dung);
        IF l_ket_qua IS NOT NULL THEN
            -- Gửi lại cùng mã, cùng nội dung: trả kết quả thành công đã lưu, không báo ALREADY_REVERSED (UC21 4a)
            o_gd_moi_id := so_trong_ket_qua(l_ket_qua, 'gd_id');
            RETURN;
        END IF;

        -- Khóa dòng GIAO_DICH gốc trước các tài khoản (BR08). Hai yêu cầu hoàn tác cùng giao dịch chạy lần lượt:
        -- yêu cầu sau thấy DA_HOAN_TAC; UNIQUE gd_goc_id chặn nốt nếu có đường khác.
        BEGIN
            SELECT loai_gd, trang_thai, so_tien
              INTO l_loai_gd, l_trang_thai, l_so_tien
              FROM giao_dich
             WHERE gd_id = p_gd_id
               FOR UPDATE;
        EXCEPTION
            WHEN NO_DATA_FOUND THEN
                RAISE_APPLICATION_ERROR(-20019, 'TRANSACTION_NOT_FOUND: không có giao dịch '
                    || NVL(TO_CHAR(p_gd_id), 'NULL'));
        END;
        IF l_trang_thai = 'DA_HOAN_TAC' THEN
            RAISE_APPLICATION_ERROR(-20011, 'ALREADY_REVERSED: giao dịch ' || p_gd_id || ' đã được hoàn tác');
        END IF;
        IF l_loai_gd IN ('HOAN_TAC', 'TAT_TOAN', 'TINH_LAI', 'CAP_QUY') THEN
            RAISE_APPLICATION_ERROR(-20017, 'REVERSAL_NOT_ALLOWED: không hoàn tác giao dịch loại ' || l_loai_gd
                || ' (BR05)');
        END IF;
        SELECT COUNT(*) INTO l_dem
          FROM but_toan bt
          JOIN tai_khoan tk ON tk.tk_id = bt.tk_id
          JOIN loai_tai_khoan ltk ON ltk.ltk_id = tk.ltk_id
         WHERE bt.gd_id = p_gd_id
           AND ltk.ma_loai = 'TIET_KIEM';
        IF l_dem > 0 THEN
            RAISE_APPLICATION_ERROR(-20017, 'REVERSAL_NOT_ALLOWED: giao dịch có bút toán vào tài khoản tiết kiệm'
                || ' (BR05)');
        END IF;

        FOR r IN (SELECT tk_id, loai_but_toan, so_tien FROM but_toan WHERE gd_id = p_gd_id ORDER BY dong) LOOP
            l_so_dong := l_so_dong + 1;
            l_tk_ds(l_so_dong)   := r.tk_id;
            l_tien_ds(l_so_dong) := r.so_tien;
            l_loai_ds(l_so_dong) := CASE r.loai_but_toan WHEN 'NO' THEN 1 ELSE 0 END;
        END LOOP;
        IF l_so_dong NOT IN (2, 3) THEN
            RAISE_APPLICATION_ERROR(-20017, 'REVERSAL_NOT_ALLOWED: giao dịch có ' || l_so_dong
                || ' bút toán, thủ tục chỉ đảo được 2 hoặc 3 dòng');
        END IF;
        -- Mọi tài khoản khách hàng có bút toán phải thuộc phạm vi chi nhánh của giao dịch viên (BR14, UC21 bước 3)
        FOR i IN 1 .. l_so_dong LOOP
            l_tk := doc_tk(l_tk_ds(i));
            IF l_tk.kh_id IS NOT NULL AND NOT trong_pham_vi(l_tk.cn_id) THEN
                RAISE_APPLICATION_ERROR(-20022, 'PERMISSION_DENIED: tài khoản ' || l_tk.so_tai_khoan
                    || ' ngoài phạm vi chi nhánh của người dùng');
            END IF;
        END LOOP;

        khoa_theo_thu_tu(l_tk_ds);
        l_ngay := ngay_nghiep_vu;
        -- UC21 bước 6. Dòng gốc Có thành dòng Nợ: tài khoản khách hàng không phong tỏa, không âm (được dưới mức
        -- tối thiểu, BR02). Dòng gốc Nợ vào quỹ tiền mặt thành dòng Có: tồn quỹ phải đủ (BR20).
        FOR i IN 1 .. l_so_dong LOOP
            l_tk := doc_tk(l_tk_ds(i));
            IF l_tk.trang_thai = 'DONG' THEN
                RAISE_APPLICATION_ERROR(-20017, 'REVERSAL_NOT_ALLOWED: tài khoản ' || l_tk.so_tai_khoan || ' đã đóng');
            END IF;
            IF l_loai_ds(i) = 0 AND l_tk.kh_id IS NOT NULL THEN
                IF l_tk.trang_thai = 'PHONG_TOA' THEN
                    RAISE_APPLICATION_ERROR(-20017, 'REVERSAL_NOT_ALLOWED: tài khoản ' || l_tk.so_tai_khoan
                        || ' đang bị phong tỏa, không ghi nợ được (BR06)');
                END IF;
                IF l_tk.so_du - l_tien_ds(i) < 0 THEN
                    RAISE_APPLICATION_ERROR(-20017, 'REVERSAL_NOT_ALLOWED: tài khoản ' || l_tk.so_tai_khoan
                        || ' không đủ số dư để ghi nợ ' || l_tien_ds(i));
                END IF;
            END IF;
            IF l_loai_ds(i) = 1 AND l_tk.muc_dich = 'QUY_TIEN_MAT' AND -l_tk.so_du < l_tien_ds(i) THEN
                RAISE_APPLICATION_ERROR(-20016, 'CASH_INSUFFICIENT: tồn quỹ ' || (-l_tk.so_du)
                    || ' không đủ hoàn tác ' || l_tien_ds(i) || ' (BR20)');
            END IF;
        END LOOP;

        -- Giao dịch đảo: mỗi dòng gốc giữ số dòng, đổi chiều Nợ và Có
        BEGIN
            ghi_giao_dich('HOAN_TAC', l_so_tien, p_ly_do, p_ma_tham_chieu, p_nguoi_id, cn_id_phien, p_gd_id, l_ngay,
                          l_tk_ds(1), CASE l_loai_ds(1) WHEN 1 THEN 'CO' ELSE 'NO' END, l_tien_ds(1),
                          l_tk_ds(2), CASE l_loai_ds(2) WHEN 1 THEN 'CO' ELSE 'NO' END, l_tien_ds(2),
                          CASE WHEN l_so_dong = 3 THEN l_tk_ds(3) END,
                          CASE WHEN l_so_dong = 3 THEN CASE l_loai_ds(3) WHEN 1 THEN 'CO' ELSE 'NO' END END,
                          CASE WHEN l_so_dong = 3 THEN l_tien_ds(3) END,
                          l_gd_moi);
        EXCEPTION
            WHEN DUP_VAL_ON_INDEX THEN
                RAISE_APPLICATION_ERROR(-20011, 'ALREADY_REVERSED: giao dịch ' || p_gd_id || ' đã được hoàn tác');
        END;
        UPDATE giao_dich SET trang_thai = 'DA_HOAN_TAC' WHERE gd_id = p_gd_id;
        o_gd_moi_id := l_gd_moi;
        luu_ket_qua(p_ma_tham_chieu, o_gd_moi_id, NULL);
    END hoan_tac;

    PROCEDURE cap_quy(
        p_cn_id          IN  NUMBER,
        p_so_tien        IN  NUMBER,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER
    ) IS
        l_quy        NUMBER;
        l_nguon_von  NUMBER;
        l_ds         t_ds_so;
        l_ngay       DATE;
        l_gd_cu      NUMBER;
        l_dem        NUMBER;
    BEGIN
        kiem_tra_quyen(p_nguoi_id, 'QUAN_TRI');
        kiem_tra_so_tien(p_so_tien);
        -- Chi nhánh không có quỹ thì NO_DATA_FOUND đi lên (BR20: script khởi tạo tạo đủ quỹ cho mọi chi nhánh)
        l_quy       := tk_quy(p_cn_id);
        l_nguon_von := tk_hoi_so('NGUON_VON');
        l_ds(1) := l_quy;
        l_ds(2) := l_nguon_von;
        khoa_theo_thu_tu(l_ds);

        -- Cấp quỹ không có loại YEU_CAU nên chống gửi trùng bằng GIAO_DICH.ma_tham_chieu (BR04). Kiểm tra sau khi
        -- khóa: mọi lần cấp quỹ đều khóa NGUON_VON nên hai lần cùng mã chạy lần lượt.
        BEGIN
            SELECT gd_id INTO l_gd_cu FROM giao_dich WHERE ma_tham_chieu = p_ma_tham_chieu;
            SELECT COUNT(*) INTO l_dem
              FROM giao_dich gd
             WHERE gd.gd_id = l_gd_cu
               AND gd.loai_gd = 'CAP_QUY'
               AND gd.so_tien = p_so_tien
               AND gd.nd_id = p_nguoi_id
               AND EXISTS (SELECT 1 FROM but_toan bt
                            WHERE bt.gd_id = gd.gd_id AND bt.tk_id = l_quy AND bt.loai_but_toan = 'NO');
            IF l_dem = 0 THEN
                RAISE_APPLICATION_ERROR(-20015, 'REFERENCE_CONFLICT: mã tham chiếu ' || p_ma_tham_chieu
                    || ' đã dùng cho một giao dịch khác');
            END IF;
            o_gd_id := l_gd_cu;
            RETURN;
        EXCEPTION
            WHEN NO_DATA_FOUND THEN
                NULL;
        END;

        l_ngay := ngay_nghiep_vu;
        ghi_giao_dich('CAP_QUY', p_so_tien, 'Cấp quỹ tiền mặt', p_ma_tham_chieu, p_nguoi_id, NULL, NULL, l_ngay,
                      l_quy, 'NO', p_so_tien,
                      l_nguon_von, 'CO', p_so_tien,
                      NULL, NULL, NULL,
                      o_gd_id);
    END cap_quy;

    -- Ghi lãi ngày p_ngay cho một tài khoản tiết kiệm (BR11): lãi đơn trên tiền gửi ban đầu, Nợ CHI_LAI, Có tài khoản.
    -- tinh_lai gọi trong giao dịch riêng của từng tài khoản. Lãi dưới 1 đồng thì không ghi.
    PROCEDURE ghi_lai(
        p_tk_id     IN NUMBER,
        p_ngay      IN DATE,
        p_nguoi_id  IN NUMBER
    ) IS
        l_ma        giao_dich.ma_tham_chieu%TYPE;
        l_chi_lai   NUMBER;
        l_ds        t_ds_so;
        l_dem       NUMBER;
        l_goc       NUMBER;
        l_lai_suat  bieu_lai_suat.lai_suat_nam%TYPE;
        l_lai       NUMBER;
        l_gd_id     NUMBER;
    BEGIN
        l_ma      := 'LAI-' || TO_CHAR(p_ngay, 'YYYYMMDD') || '-' || TO_CHAR(p_tk_id);
        l_chi_lai := tk_hoi_so('CHI_LAI');
        l_ds(1) := p_tk_id;
        l_ds(2) := l_chi_lai;
        khoa_theo_thu_tu(l_ds);
        -- Kiểm tra lại sau khi khóa: lần chạy khác có thể vừa ghi lãi ngày này xong
        SELECT COUNT(*) INTO l_dem FROM giao_dich WHERE ma_tham_chieu = l_ma;
        IF l_dem > 0 THEN
            RETURN;
        END IF;
        -- Tiền gốc là tiền gửi ban đầu, không gồm lãi đã nhận. Tiết kiệm chỉ có một lần nạp, khi mở (BR18).
        SELECT NVL(SUM(bt.so_tien), 0) INTO l_goc
          FROM but_toan bt
          JOIN giao_dich gd ON gd.gd_id = bt.gd_id
         WHERE bt.tk_id = p_tk_id
           AND bt.loai_but_toan = 'CO'
           AND gd.loai_gd = 'NAP_TIEN';
        -- Lãi suất đã chốt khi mở (BR19)
        SELECT bls.lai_suat_nam INTO l_lai_suat
          FROM tiet_kiem s
          JOIN bieu_lai_suat bls ON bls.bls_id = s.bls_id
         WHERE s.tk_id = p_tk_id;
        l_lai := ROUND(l_goc * l_lai_suat / 100 / 365, 0);
        IF l_lai < 1 THEN
            RETURN;
        END IF;
        ghi_giao_dich('TINH_LAI', l_lai, 'Lãi tiết kiệm ngày ' || TO_CHAR(p_ngay, 'DD/MM/YYYY'), l_ma, p_nguoi_id,
                      NULL, NULL, p_ngay,
                      l_chi_lai, 'NO', l_lai,
                      p_tk_id, 'CO', l_lai,
                      NULL, NULL, NULL,
                      l_gd_id);
    END ghi_lai;

    -- Mỗi tài khoản một giao dịch, xong thì COMMIT. Lỗi ở tài khoản nào thì ROLLBACK riêng tài khoản đó, đếm vào
    -- o_so_loi rồi làm tiếp; chạy lại cùng ngày chỉ làm các tài khoản còn thiếu (UC19 3c). Vì có COMMIT và ROLLBACK,
    -- nơi gọi không được có thay đổi chưa lưu.
    -- o_so_tk là số tài khoản làm xong trong lần gọi này, không đếm tài khoản đã có lãi từ trước.
    -- Ngày chưa kết thúc theo giờ Việt Nam thì không có tài khoản nào đủ điều kiện: không ghi, không COMMIT.
    PROCEDURE tinh_lai(
        p_ngay      IN  DATE,
        p_nguoi_id  IN  NUMBER,
        o_so_tk     OUT NUMBER,
        o_so_loi    OUT NUMBER
    ) IS
        l_ngay       DATE := TRUNC(p_ngay);
        l_hom_nay    DATE;
        l_dau_ma     VARCHAR2(20);
        l_ds_tk      t_ds_so;
        l_so_tk      PLS_INTEGER := 0;
        l_so_loi     PLS_INTEGER := 0;
        l_thong_bao  VARCHAR2(2000);
        l_loi        JSON_OBJECT_T;
        l_ds_loi     JSON_ARRAY_T := JSON_ARRAY_T();
        l_chi_tiet   CLOB;
    BEGIN
        kiem_tra_quyen(p_nguoi_id, 'QUAN_TRI');
        l_hom_nay := ngay_nghiep_vu;
        l_dau_ma  := 'LAI-' || TO_CHAR(l_ngay, 'YYYYMMDD') || '-';
        -- BR11: hưởng lãi ngày d khi ngày mở <= d < ngày đáo hạn, không xét trạng thái hiện tại. ngay_mo đã lưu theo
        -- giờ Việt Nam (BR24).
        SELECT tk.tk_id BULK COLLECT INTO l_ds_tk
          FROM tiet_kiem s
          JOIN tai_khoan tk ON tk.tk_id = s.tk_id
         WHERE TRUNC(CAST(tk.ngay_mo AS DATE)) <= l_ngay
           AND s.ngay_dao_han > l_ngay
           AND l_ngay < l_hom_nay
           AND NOT EXISTS (SELECT 1 FROM giao_dich gd WHERE gd.ma_tham_chieu = l_dau_ma || TO_CHAR(tk.tk_id))
         ORDER BY tk.tk_id;

        FOR i IN 1 .. l_ds_tk.COUNT LOOP
            BEGIN
                ghi_lai(l_ds_tk(i), l_ngay, p_nguoi_id);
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

        -- Danh sách lỗi cho lần chốt sổ đang chạy (Bảng A.16). Gọi ngoài chốt sổ thì không có dòng nào để ghi.
        IF l_so_loi > 0 THEN
            l_chi_tiet := l_ds_loi.to_clob();
            UPDATE lan_chot_so SET chi_tiet_loi = l_chi_tiet WHERE ngay = l_ngay AND trang_thai = 'DANG_CHAY';
            COMMIT;
        END IF;
        o_so_tk  := l_so_tk;
        o_so_loi := l_so_loi;
    END tinh_lai;

    FUNCTION kiem_tra_han_muc(
        p_tk_id    IN NUMBER,
        p_so_tien  IN NUMBER
    ) RETURN NUMBER IS
        l_tk t_tk;
    BEGIN
        kiem_tra_vai_tro('KHACH_HANG', 'GIAO_DICH_VIEN');
        l_tk := tim_tk(p_tk_id, NULL);
        kiem_tra_pham_vi(l_tk);
        -- Số tiền không hợp lệ thì trả 0: chuyen_tien, rut_tien sẽ báo -20007 khi gửi thật
        IF p_so_tien IS NULL OR p_so_tien <= 0 OR p_so_tien <> TRUNC(p_so_tien) THEN
            RETURN 0;
        END IF;
        RETURN CASE WHEN trong_han_muc(l_tk, p_so_tien, ngay_nghiep_vu) THEN 1 ELSE 0 END;
    END kiem_tra_han_muc;

    PROCEDURE nap_tien_mo_tai_khoan(
        p_tk_id          IN  NUMBER,
        p_so_tien        IN  NUMBER,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER
    ) ACCESSIBLE BY (PACKAGE pkg_tai_khoan) IS
        l_so_du NUMBER;
    BEGIN
        -- mo_tai_khoan đã ghi YEU_CAU và kiểm tra tham số; kiểm tra lại vai trò và số tiền cho chắc (BR27)
        kiem_tra_quyen(p_nguoi_id, 'GIAO_DICH_VIEN');
        kiem_tra_so_tien(p_so_tien);
        ghi_nap_tien(p_tk_id, p_so_tien, 'Tiền gửi ban đầu', p_ma_tham_chieu, p_nguoi_id, TRUE, o_gd_id, l_so_du);
    END nap_tien_mo_tai_khoan;

    PROCEDURE tat_toan(
        p_tk_id          IN  NUMBER,
        p_tk_nhan_id     IN  NUMBER,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER
    ) ACCESSIBLE BY (PACKAGE pkg_tai_khoan) IS
        l_doi_ung  NUMBER;
        l_tk       t_tk;
        l_quy      t_tk;
        l_ds       t_ds_so;
        l_ngay     DATE;
    BEGIN
        -- dong_tai_khoan đã ghi YEU_CAU, khóa và kiểm tra hai tài khoản (UC13 bước 4). Khóa lại theo cùng thứ tự
        -- không chờ gì vì dòng đã do chính giao dịch này giữ. Tất toán không áp số dư tối thiểu và hạn mức (BR02, BR07).
        kiem_tra_quyen(p_nguoi_id, 'GIAO_DICH_VIEN');
        IF p_tk_nhan_id IS NOT NULL THEN
            l_doi_ung := p_tk_nhan_id;
        ELSE
            l_doi_ung := tk_quy(cn_id_phien);
        END IF;
        l_ds(1) := p_tk_id;
        l_ds(2) := l_doi_ung;
        khoa_theo_thu_tu(l_ds);
        l_tk    := doc_tk(p_tk_id);
        o_gd_id := NULL;
        IF l_tk.so_du <= 0 THEN
            RETURN;
        END IF;
        -- Chi tiền mặt không được vượt tồn quỹ của chi nhánh (BR20, UC13 5a)
        IF p_tk_nhan_id IS NULL THEN
            l_quy := doc_tk(l_doi_ung);
            IF -l_quy.so_du < l_tk.so_du THEN
                RAISE_APPLICATION_ERROR(-20016, 'CASH_INSUFFICIENT: tồn quỹ ' || (-l_quy.so_du)
                    || ' không đủ chi tất toán ' || l_tk.so_du || ' (BR20)');
            END IF;
        END IF;
        l_ngay := ngay_nghiep_vu;
        ghi_giao_dich('TAT_TOAN', l_tk.so_du, 'Tất toán tài khoản ' || l_tk.so_tai_khoan, p_ma_tham_chieu, p_nguoi_id,
                      cn_id_phien, NULL, l_ngay,
                      p_tk_id, 'NO', l_tk.so_du,
                      l_doi_ung, 'CO', l_tk.so_du,
                      NULL, NULL, NULL,
                      o_gd_id);
    END tat_toan;
END pkg_giao_dich;
/
