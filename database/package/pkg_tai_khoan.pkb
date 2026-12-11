CREATE OR REPLACE PACKAGE BODY pkg_tai_khoan AS
    -- Thân thật của PKG_TAI_KHOAN (M3), thay bản stub M1. Phần khai báo (pkg_tai_khoan.pks) giữ nguyên.
    -- Bảng 3.4 chỉ cho PKG_GIAO_DICH cập nhật so_du: tiền gửi ban đầu và tất toán ghi qua
    -- PKG_GIAO_DICH.nap_tien_mo_tai_khoan, tat_toan (chỉ package này gọi được). Package này chỉ đổi trạng thái tài
    -- khoản: PHONG_TOA cùng lúc với bản ghi PHONG_TOA (BR21), DONG khi đóng.
    -- Các hàm nhỏ (ngày nghiệp vụ, kiểm tra quyền, YEU_CAU, phạm vi chi nhánh) giống PKG_GIAO_DICH. Chép lại ở đây
    -- thay vì mở thêm thủ tục ra phần khai báo của package kia.
    -- Không COMMIT hay ROLLBACK (BR25).

    c_ngu_canh  CONSTANT VARCHAR2(30) := 'CTX_NGAN_HANG';
    c_tien_max  CONSTANT NUMBER := 999999999999999999;    -- giới hạn của cột NUMBER(18)

    -- Một tài khoản cùng mã loại tài khoản
    TYPE t_tk IS RECORD (
        tk_id         tai_khoan.tk_id%TYPE,
        so_tai_khoan  tai_khoan.so_tai_khoan%TYPE,
        kh_id         tai_khoan.kh_id%TYPE,
        cn_id         tai_khoan.cn_id%TYPE,
        so_du         tai_khoan.so_du%TYPE,
        trang_thai    tai_khoan.trang_thai%TYPE,
        ma_loai       loai_tai_khoan.ma_loai%TYPE
    );

    -- Ngày nghiệp vụ theo giờ Việt Nam, đúng công thức của BR24
    FUNCTION ngay_nghiep_vu RETURN DATE IS
        l_ngay DATE;
    BEGIN
        SELECT TRUNC(CAST(SYSTIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh' AS DATE)) INTO l_ngay FROM dual;
        RETURN l_ngay;
    END ngay_nghiep_vu;

    -- Thời điểm hiện tại theo giờ Việt Nam cho ngay_mo, ngay_dong, bat_dau, ket_thuc (BR24)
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

    -- Ghi YEU_CAU trước mọi kiểm tra nghiệp vụ (BR04). Trả NULL với yêu cầu mới. Mã đã có với cùng loại, cùng
    -- người, cùng nội dung thì trả ket_qua đã lưu; khác thì -20015. Cách chạy đồng thời như PKG_GIAO_DICH.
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

    -- Lưu kết quả (chuỗi JSON) vào YEU_CAU để lần gửi lại cùng mã nhận đúng kết quả này (BR04)
    PROCEDURE luu_ket_qua(
        p_ma_tham_chieu  IN VARCHAR2,
        p_ket_qua        IN VARCHAR2
    ) IS
    BEGIN
        UPDATE yeu_cau SET ket_qua = p_ket_qua WHERE ma_tham_chieu = p_ma_tham_chieu;
    END luu_ket_qua;

    -- Đọc tài khoản và mã loại. Không có tài khoản thì NO_DATA_FOUND. Sau khi đã khóa dòng, lần đọc này thấy
    -- số dư và trạng thái mới nhất.
    FUNCTION doc_tk(
        p_tk_id  IN NUMBER
    ) RETURN t_tk IS
        l_tk t_tk;
    BEGIN
        SELECT tk.tk_id, tk.so_tai_khoan, tk.kh_id, tk.cn_id, tk.so_du, tk.trang_thai, ltk.ma_loai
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

    -- Khóa một hoặc hai tài khoản theo tk_id tăng dần (BR08); p_tk_2 NULL hoặc trùng p_tk_1 thì khóa một dòng
    PROCEDURE khoa_tk(
        p_tk_1  IN NUMBER,
        p_tk_2  IN NUMBER
    ) IS
        l_dau   NUMBER := LEAST(p_tk_1, NVL(p_tk_2, p_tk_1));
        l_sau   NUMBER := GREATEST(p_tk_1, NVL(p_tk_2, p_tk_1));
        l_khoa  NUMBER;
    BEGIN
        SELECT tk_id INTO l_khoa FROM tai_khoan WHERE tk_id = l_dau FOR UPDATE;
        IF l_sau <> l_dau THEN
            SELECT tk_id INTO l_khoa FROM tai_khoan WHERE tk_id = l_sau FOR UPDATE;
        END IF;
    END khoa_tk;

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

    -- Tài khoản thuộc quyền của phiên (BR14): khách hàng chỉ xem tài khoản của mình, giao dịch viên chỉ thao tác
    -- trên tài khoản thuộc chi nhánh mình và chi nhánh cấp dưới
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

    -- Số tài khoản mới theo contract/seed-data.md: 1 chữ số loại (1 thanh toán, 2 tiết kiệm), 3 chữ số cn_id,
    -- 6 chữ số thứ tự trong chi nhánh và loại đó. Nơi gọi đã khóa dòng CHI_NHANH nên hai lần mở tài khoản cùng
    -- chi nhánh chạy lần lượt và không lấy trùng số.
    FUNCTION so_tai_khoan_moi(
        p_ma_loai  IN VARCHAR2,
        p_cn_id    IN NUMBER
    ) RETURN VARCHAR2 IS
        l_dau  VARCHAR2(4);
        l_so   NUMBER;
    BEGIN
        l_dau := CASE p_ma_loai WHEN 'TIET_KIEM' THEN '2' ELSE '1' END || LPAD(TO_CHAR(p_cn_id), 3, '0');
        SELECT NVL(MAX(TO_NUMBER(SUBSTR(so_tai_khoan, 5))), 0) + 1 INTO l_so
          FROM tai_khoan
         WHERE so_tai_khoan LIKE l_dau || '%'
           AND LENGTH(so_tai_khoan) = 10;
        RETURN l_dau || LPAD(TO_CHAR(l_so), 6, '0');
    END so_tai_khoan_moi;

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
        l_noi_dung   VARCHAR2(4000);
        l_ket_qua    VARCHAR2(32767);
        l_kh_tt      khach_hang.trang_thai%TYPE;
        l_ma_loai    loai_tai_khoan.ma_loai%TYPE;
        l_toi_thieu  loai_tai_khoan.so_du_toi_thieu%TYPE;
        l_bls_id     NUMBER;
        l_cn_id      NUMBER;
        l_ngay       DATE;
        l_bay_gio    TIMESTAMP;
        l_khoa       NUMBER;
        l_tk_id      NUMBER;
        l_so_tk      VARCHAR2(14);
        l_gd_id      NUMBER;
    BEGIN
        kiem_tra_quyen(p_nguoi_id, 'GIAO_DICH_VIEN');
        SELECT JSON_OBJECT('kh_id' VALUE p_kh_id, 'ltk_id' VALUE p_ltk_id, 'ky_han' VALUE p_ky_han,
                           'tien_gui' VALUE p_tien_gui RETURNING VARCHAR2(4000))
          INTO l_noi_dung FROM dual;
        l_ket_qua := ghi_yeu_cau(p_ma_tham_chieu, 'MO_TAI_KHOAN', p_nguoi_id, l_noi_dung);
        IF l_ket_qua IS NOT NULL THEN
            -- Gửi lại cùng mã: trả tài khoản đã mở ở lần đầu, không mở thêm (UC07 4a, TC05)
            SELECT JSON_VALUE(l_ket_qua, '$.tk_id' RETURNING NUMBER), JSON_VALUE(l_ket_qua, '$.so_tai_khoan')
              INTO o_tk_id, o_so_tai_khoan FROM dual;
            RETURN;
        END IF;

        -- UC07 4b: tiền gửi ban đầu không âm, không lẻ dưới một đồng. NULL hoặc 0 là không gửi.
        IF p_tien_gui IS NOT NULL
           AND (p_tien_gui < 0 OR p_tien_gui <> TRUNC(p_tien_gui) OR p_tien_gui > c_tien_max) THEN
            RAISE_APPLICATION_ERROR(-20007, 'INVALID_AMOUNT: tiền gửi ban đầu ' || p_tien_gui
                || ' không phải số nguyên đồng không âm');
        END IF;
        -- UC07 4c: khách hàng phải có và đang hoạt động
        BEGIN
            SELECT trang_thai INTO l_kh_tt FROM khach_hang WHERE kh_id = p_kh_id;
        EXCEPTION
            WHEN NO_DATA_FOUND THEN
                l_kh_tt := NULL;
        END;
        IF NVL(l_kh_tt, '-') <> 'HOAT_DONG' THEN
            RAISE_APPLICATION_ERROR(-20009, 'CUSTOMER_INACTIVE: khách hàng ' || NVL(TO_CHAR(p_kh_id), 'NULL')
                || ' không có hoặc đang bị khóa');
        END IF;
        -- UC07 4d: tài khoản nội bộ chỉ tạo bằng script khởi tạo (BR18, BR20)
        BEGIN
            SELECT ma_loai, so_du_toi_thieu INTO l_ma_loai, l_toi_thieu FROM loai_tai_khoan WHERE ltk_id = p_ltk_id;
        EXCEPTION
            WHEN NO_DATA_FOUND THEN
                l_ma_loai := NULL;
        END;
        IF l_ma_loai IS NULL OR l_ma_loai = 'NOI_BO' THEN
            RAISE_APPLICATION_ERROR(-20013, 'ACCOUNT_TYPE_NOT_ALLOWED: không mở được tài khoản loại '
                || NVL(l_ma_loai, NVL(TO_CHAR(p_ltk_id), 'NULL')));
        END IF;

        l_ngay := ngay_nghiep_vu;
        IF l_ma_loai = 'TIET_KIEM' THEN
            -- UC07 bước 5, BR19: dòng biểu lãi suất cùng kỳ hạn có hieu_luc_tu lớn nhất không vượt quá ngày mở
            BEGIN
                SELECT bls_id INTO l_bls_id
                  FROM (SELECT bls_id
                          FROM bieu_lai_suat
                         WHERE ky_han_thang = p_ky_han
                           AND hieu_luc_tu <= l_ngay
                         ORDER BY hieu_luc_tu DESC)
                 WHERE ROWNUM = 1;
            EXCEPTION
                WHEN NO_DATA_FOUND THEN
                    RAISE_APPLICATION_ERROR(-20018, 'INVALID_TERM: không có kỳ hạn '
                        || NVL(TO_CHAR(p_ky_han), 'NULL') || ' tháng trong biểu lãi suất');
            END;
            -- UC07 6a, BR19: tiết kiệm bắt buộc có tiền gửi ban đầu, không thấp hơn số dư tối thiểu
            IF NVL(p_tien_gui, 0) = 0 OR p_tien_gui < l_toi_thieu THEN
                RAISE_APPLICATION_ERROR(-20010, 'BELOW_MINIMUM: tiền gửi ban đầu ' || NVL(p_tien_gui, 0)
                    || ' thấp hơn mức tối thiểu ' || l_toi_thieu);
            END IF;
        ELSIF p_ky_han IS NOT NULL THEN
            RAISE_APPLICATION_ERROR(-20018, 'INVALID_TERM: tài khoản thanh toán không có kỳ hạn');
        END IF;

        -- UC07 bước 4: tài khoản tại chi nhánh của giao dịch viên. Khóa dòng CHI_NHANH để sinh số không trùng.
        l_cn_id   := cn_id_phien;
        l_bay_gio := bay_gio;
        SELECT cn_id INTO l_khoa FROM chi_nhanh WHERE cn_id = l_cn_id FOR UPDATE;
        l_so_tk := so_tai_khoan_moi(l_ma_loai, l_cn_id);
        INSERT INTO tai_khoan (so_tai_khoan, kh_id, ltk_id, cn_id, ngay_mo)
        VALUES (l_so_tk, p_kh_id, p_ltk_id, l_cn_id, l_bay_gio)
        RETURNING tk_id INTO l_tk_id;
        IF l_ma_loai = 'TIET_KIEM' THEN
            -- Ngày đáo hạn ghi một lần khi mở (Bảng 3.4): ADD_MONTHS(ngày nghiệp vụ mở, kỳ hạn)
            INSERT INTO tiet_kiem (tk_id, bls_id, ngay_dao_han)
            VALUES (l_tk_id, l_bls_id, ADD_MONTHS(l_ngay, p_ky_han));
        END IF;
        -- UC07 bước 6: tiền gửi ban đầu qua phần ghi dùng chung với nap_tien (Nợ quỹ chi nhánh, Có tài khoản mới)
        IF NVL(p_tien_gui, 0) > 0 THEN
            pkg_giao_dich.nap_tien_mo_tai_khoan(l_tk_id, p_tien_gui, p_ma_tham_chieu, p_nguoi_id, l_gd_id);
        END IF;

        -- UC07 bước 7
        SELECT JSON_OBJECT('tk_id' VALUE l_tk_id, 'so_tai_khoan' VALUE l_so_tk RETURNING VARCHAR2(4000))
          INTO l_ket_qua FROM dual;
        luu_ket_qua(p_ma_tham_chieu, l_ket_qua);
        o_tk_id        := l_tk_id;
        o_so_tai_khoan := l_so_tk;
    END mo_tai_khoan;

    PROCEDURE phong_toa(
        p_tk_id     IN NUMBER,
        p_ly_do     IN VARCHAR2,
        p_nguoi_id  IN NUMBER
    ) IS
        l_tk       t_tk;
        l_bay_gio  TIMESTAMP;
    BEGIN
        kiem_tra_quyen(p_nguoi_id, 'GIAO_DICH_VIEN');
        l_tk := tim_tk(p_tk_id, NULL);
        kiem_tra_pham_vi(l_tk);
        -- UC12 bước 4: khóa dòng TAI_KHOAN rồi kiểm tra trạng thái
        khoa_tk(l_tk.tk_id, NULL);
        l_tk := doc_tk(l_tk.tk_id);
        IF l_tk.trang_thai = 'DONG' THEN
            RAISE_APPLICATION_ERROR(-20003, 'ACCOUNT_CLOSED: tài khoản ' || l_tk.so_tai_khoan || ' đã đóng');
        END IF;
        IF l_tk.ma_loai = 'NOI_BO' THEN
            RAISE_APPLICATION_ERROR(-20013, 'ACCOUNT_TYPE_NOT_ALLOWED: không phong tỏa tài khoản nội bộ');
        END IF;
        IF l_tk.trang_thai = 'PHONG_TOA' THEN
            RAISE_APPLICATION_ERROR(-20002, 'ACCOUNT_FROZEN: tài khoản ' || l_tk.so_tai_khoan || ' đang bị phong tỏa');
        END IF;
        -- BR21: bản ghi PHONG_TOA và trạng thái đổi cùng nhau
        l_bay_gio := bay_gio;
        INSERT INTO phong_toa (tk_id, ly_do, nd_id, bat_dau)
        VALUES (l_tk.tk_id, p_ly_do, p_nguoi_id, l_bay_gio);
        UPDATE tai_khoan SET trang_thai = 'PHONG_TOA' WHERE tk_id = l_tk.tk_id;
    END phong_toa;

    PROCEDURE mo_phong_toa(
        p_tk_id     IN NUMBER,
        p_ly_do     IN VARCHAR2,
        p_nguoi_id  IN NUMBER
    ) IS
        l_tk       t_tk;
        l_bay_gio  TIMESTAMP;
    BEGIN
        kiem_tra_quyen(p_nguoi_id, 'GIAO_DICH_VIEN');
        l_tk := tim_tk(p_tk_id, NULL);
        kiem_tra_pham_vi(l_tk);
        khoa_tk(l_tk.tk_id, NULL);
        l_tk := doc_tk(l_tk.tk_id);
        IF l_tk.trang_thai = 'DONG' THEN
            RAISE_APPLICATION_ERROR(-20003, 'ACCOUNT_CLOSED: tài khoản ' || l_tk.so_tai_khoan || ' đã đóng');
        END IF;
        IF l_tk.ma_loai = 'NOI_BO' THEN
            RAISE_APPLICATION_ERROR(-20013, 'ACCOUNT_TYPE_NOT_ALLOWED: không mở phong tỏa tài khoản nội bộ');
        END IF;
        IF l_tk.trang_thai <> 'PHONG_TOA' THEN
            RAISE_APPLICATION_ERROR(-20014, 'ACCOUNT_NOT_FROZEN: tài khoản ' || l_tk.so_tai_khoan
                || ' không bị phong tỏa');
        END IF;
        -- BR21: đóng bản ghi đang mở và trả trạng thái cùng lúc
        l_bay_gio := bay_gio;
        UPDATE phong_toa
           SET ket_thuc = l_bay_gio, nguoi_mo_id = p_nguoi_id, ly_do_mo = p_ly_do
         WHERE tk_id = l_tk.tk_id
           AND ket_thuc IS NULL;
        UPDATE tai_khoan SET trang_thai = 'HOAT_DONG' WHERE tk_id = l_tk.tk_id;
    END mo_phong_toa;

    PROCEDURE dong_tai_khoan(
        p_tk_id          IN  NUMBER,
        p_tk_nhan        IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER
    ) IS
        l_noi_dung  VARCHAR2(4000);
        l_ket_qua   VARCHAR2(32767);
        l_tk        t_tk;
        l_nhan      t_tk;
        l_nhan_id   NUMBER;
        l_doi_ung   NUMBER;
        l_cn_id     NUMBER;
        l_ngay      DATE;
        l_bay_gio   TIMESTAMP;
        l_dao_han   DATE;
        l_dem       NUMBER;
        l_gd_id     NUMBER;
    BEGIN
        kiem_tra_quyen(p_nguoi_id, 'GIAO_DICH_VIEN');
        SELECT JSON_OBJECT('tk_id' VALUE p_tk_id, 'tk_nhan' VALUE p_tk_nhan RETURNING VARCHAR2(4000))
          INTO l_noi_dung FROM dual;
        l_ket_qua := ghi_yeu_cau(p_ma_tham_chieu, 'DONG_TAI_KHOAN', p_nguoi_id, l_noi_dung);
        IF l_ket_qua IS NOT NULL THEN
            -- UC13 4a: trả kết quả đã lưu, kể cả khi số dư bằng 0 và không sinh giao dịch (gd_id NULL)
            SELECT JSON_VALUE(l_ket_qua, '$.gd_id' RETURNING NUMBER) INTO o_gd_id FROM dual;
            RETURN;
        END IF;

        l_tk := tim_tk(p_tk_id, NULL);
        -- Giao dịch viên chỉ đóng tài khoản thuộc phạm vi chi nhánh (BR14); backend cũng kiểm tra (UC13 bước 3)
        kiem_tra_pham_vi(l_tk);
        IF p_tk_nhan IS NOT NULL THEN
            -- Tài khoản nhận có thể ở chi nhánh bất kỳ (BR14)
            l_nhan := tim_tk(NULL, p_tk_nhan);
            IF l_nhan.tk_id = l_tk.tk_id THEN
                RAISE_APPLICATION_ERROR(-20006, 'SAME_ACCOUNT: tài khoản nhận trùng tài khoản bị đóng');
            END IF;
            l_nhan_id := l_nhan.tk_id;
            l_doi_ung := l_nhan_id;
        ELSE
            -- Chi tiền mặt: đối ứng là quỹ tiền mặt của chi nhánh giao dịch viên (BR20)
            l_cn_id := cn_id_phien;
            SELECT tk_id INTO l_doi_ung FROM tai_khoan WHERE cn_id = l_cn_id AND muc_dich_noi_bo = 'QUY_TIEN_MAT';
        END IF;
        -- UC13 bước 4: khóa tài khoản bị đóng và tài khoản nhận (hoặc quỹ tiền mặt) theo tk_id tăng dần
        khoa_tk(l_tk.tk_id, l_doi_ung);
        l_tk   := doc_tk(l_tk.tk_id);
        l_ngay := ngay_nghiep_vu;
        IF l_tk.ma_loai = 'NOI_BO' THEN
            RAISE_APPLICATION_ERROR(-20013, 'ACCOUNT_TYPE_NOT_ALLOWED: không đóng tài khoản nội bộ');
        END IF;
        IF l_tk.trang_thai = 'DONG' THEN
            RAISE_APPLICATION_ERROR(-20003, 'ACCOUNT_CLOSED: tài khoản ' || l_tk.so_tai_khoan || ' đã đóng');
        END IF;
        IF l_tk.trang_thai = 'PHONG_TOA' THEN
            RAISE_APPLICATION_ERROR(-20002, 'ACCOUNT_FROZEN: tài khoản ' || l_tk.so_tai_khoan
                || ' đang bị phong tỏa, không đóng được (BR09)');
        END IF;
        IF l_nhan_id IS NOT NULL THEN
            -- UC13 4g: tài khoản nhận phải là tài khoản thanh toán chưa đóng của cùng khách hàng
            l_nhan := doc_tk(l_nhan_id);
            IF l_nhan.ma_loai <> 'THANH_TOAN' OR l_nhan.trang_thai = 'DONG'
               OR l_nhan.kh_id IS NULL OR l_nhan.kh_id <> l_tk.kh_id THEN
                RAISE_APPLICATION_ERROR(-20013, 'ACCOUNT_TYPE_NOT_ALLOWED: tài khoản nhận ' || l_nhan.so_tai_khoan
                    || ' không phải tài khoản thanh toán chưa đóng của cùng khách hàng');
            END IF;
        END IF;
        IF l_tk.ma_loai = 'TIET_KIEM' THEN
            SELECT ngay_dao_han INTO l_dao_han FROM tiet_kiem WHERE tk_id = l_tk.tk_id;
            -- UC13 4d, BR10: chỉ tất toán từ ngày đáo hạn trở đi
            IF l_ngay < l_dao_han THEN
                RAISE_APPLICATION_ERROR(-20008, 'TERM_NOT_REACHED: tài khoản tiết kiệm đáo hạn ngày '
                    || TO_CHAR(l_dao_han, 'YYYY-MM-DD'));
            END IF;
            -- UC13 4e, BR11: ngày trước ngày đáo hạn phải đã chốt sổ xong, tức lãi đã ghi đủ
            SELECT COUNT(*) INTO l_dem FROM lan_chot_so WHERE ngay = l_dao_han - 1 AND trang_thai = 'HOAN_TAT';
            IF l_dem = 0 THEN
                RAISE_APPLICATION_ERROR(-20021, 'INTEREST_PENDING: ngày ' || TO_CHAR(l_dao_han - 1, 'YYYY-MM-DD')
                    || ' chưa chốt sổ xong nên chưa ghi đủ lãi');
            END IF;
        END IF;

        -- UC13 bước 5: TAT_TOAN chi toàn bộ số dư qua PKG_GIAO_DICH; chi tiền mặt quá tồn quỹ thì -20016 (5a)
        pkg_giao_dich.tat_toan(l_tk.tk_id, l_nhan_id, p_ma_tham_chieu, p_nguoi_id, l_gd_id);
        -- UC13 bước 6: số dư đã về 0, đặt DONG và ngày đóng theo giờ Việt Nam (BR24)
        l_bay_gio := bay_gio;
        UPDATE tai_khoan SET trang_thai = 'DONG', ngay_dong = l_bay_gio WHERE tk_id = l_tk.tk_id;
        SELECT JSON_OBJECT('gd_id' VALUE l_gd_id NULL ON NULL RETURNING VARCHAR2(4000)) INTO l_ket_qua FROM dual;
        luu_ket_qua(p_ma_tham_chieu, l_ket_qua);
        o_gd_id := l_gd_id;
    END dong_tai_khoan;

    FUNCTION lay_so_du(
        p_tk_id  IN NUMBER
    ) RETURN NUMBER IS
        l_tk t_tk;
    BEGIN
        kiem_tra_vai_tro('KHACH_HANG', 'GIAO_DICH_VIEN');
        l_tk := tim_tk(p_tk_id, NULL);
        kiem_tra_pham_vi(l_tk);
        RETURN l_tk.so_du;
    END lay_so_du;

    FUNCTION tim_khach_hang(
        p_tu_khoa   IN VARCHAR2,
        p_nguoi_id  IN NUMBER
    ) RETURN SYS_REFCURSOR IS
        l_tu_khoa  VARCHAR2(4000) := TRIM(p_tu_khoa);
        l_goc      NUMBER;
        l_kq       SYS_REFCURSOR;
    BEGIN
        kiem_tra_quyen(p_nguoi_id, 'GIAO_DICH_VIEN');
        l_goc := cn_id_phien;
        -- UC11 bước 4, 5: phạm vi là chi nhánh của giao dịch viên và chi nhánh cấp dưới; khách có KHACH_HANG.cn_id
        -- trong phạm vi hoặc có tài khoản trong phạm vi. 12 chữ số khớp đúng CCCD, chuỗi chữ số khác khớp đúng số
        -- tài khoản, còn lại tìm theo họ tên không phân biệt hoa thường. Tối đa 50 khách.
        -- Số tài khoản chỉ khớp tài khoản trong phạm vi: kết quả không cho biết tài khoản ở chi nhánh khác là của ai
        -- (UC11 4a), và tài khoản tìm thấy luôn có trong danh sách trả về.
        -- UC11 bước 6: tài khoản của từng khách lấy từ V_TAI_KHOAN_CONG_KHAI, nên chỉ có tài khoản trong phạm vi.
        OPEN l_kq FOR
            WITH pham_vi (cn_id) AS (
                SELECT cn.cn_id
                  FROM chi_nhanh cn
                 WHERE cn.cn_id = l_goc
                UNION ALL
                SELECT con.cn_id
                  FROM chi_nhanh con
                  JOIN pham_vi cha ON con.cn_cha_id = cha.cn_id
            ),
            kh_tim AS (
                SELECT kh.kh_id, kh.ho_ten, kh.so_cccd, kh.ngay_sinh, kh.so_dien_thoai, kh.cn_id, kh.trang_thai
                  FROM khach_hang kh
                 WHERE (kh.cn_id IN (SELECT pv.cn_id FROM pham_vi pv)
                        OR EXISTS (SELECT 1
                                     FROM tai_khoan t
                                    WHERE t.kh_id = kh.kh_id
                                      AND t.cn_id IN (SELECT pv.cn_id FROM pham_vi pv)))
                   AND ((REGEXP_LIKE(l_tu_khoa, '^[0-9]+$') AND LENGTH(l_tu_khoa) = 12 AND kh.so_cccd = l_tu_khoa)
                        OR (REGEXP_LIKE(l_tu_khoa, '^[0-9]+$') AND LENGTH(l_tu_khoa) <> 12
                            AND EXISTS (SELECT 1
                                          FROM tai_khoan t
                                         WHERE t.kh_id = kh.kh_id
                                           AND t.so_tai_khoan = l_tu_khoa
                                           AND t.cn_id IN (SELECT pv.cn_id FROM pham_vi pv)))
                        OR (NOT REGEXP_LIKE(l_tu_khoa, '^[0-9]+$') AND INSTR(UPPER(kh.ho_ten), UPPER(l_tu_khoa)) > 0))
                 ORDER BY kh.ho_ten, kh.kh_id
                 FETCH FIRST 50 ROWS ONLY
            )
            SELECT k.kh_id,
                   k.ho_ten,
                   '********' || SUBSTR(k.so_cccd, -4) AS so_cccd,
                   k.ngay_sinh,
                   k.so_dien_thoai,
                   k.cn_id,
                   k.trang_thai AS kh_trang_thai,
                   v.tk_id,
                   v.so_tai_khoan,
                   v.ma_loai,
                   v.trang_thai AS tk_trang_thai,
                   v.so_du
              FROM kh_tim k
              LEFT JOIN v_tai_khoan_cong_khai v ON v.kh_id = k.kh_id
             ORDER BY k.ho_ten, k.kh_id, v.tk_id;
        RETURN l_kq;
    END tim_khach_hang;
END pkg_tai_khoan;
/
