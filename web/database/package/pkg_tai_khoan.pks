CREATE OR REPLACE PACKAGE pkg_tai_khoan AS
    -- PKG_TAI_KHOAN: mở, phong tỏa, tất toán và đóng tài khoản; tìm khách hàng (Bảng 3.6, Bảng 4.1).
    -- Chữ ký chốt ở M1: sau M1 không đổi tên, kiểu hay thứ tự tham số; muốn đổi phải theo quy trình đổi chuẩn.
    --
    -- Quy ước tham số chung của bốn package:
    --   <x>_id            khóa đại diện, NUMBER: tk_id, kh_id, ltk_id, gd_id, cn_id, nd_id, vt_id
    --   p_nguoi_id        nd_id của người thực hiện, phải trùng ND_ID trong ngữ cảnh CTX_NGAN_HANG (BR27)
    --   p_tk_nguon, p_tk_dich, p_tk_nhan
    --                     số tài khoản (so_tai_khoan), không phải tk_id: tài khoản đích và tài khoản nhận có thể
    --                     thuộc chi nhánh khác, người dùng nhập số tài khoản (BR14)
    --   p_so_tien, p_tien_gui
    --                     số nguyên đồng; package tự kiểm tra trên tham số (BR07)
    --   p_ma_tham_chieu   Idempotency-Key dạng UUID, backend kiểm tra định dạng (BR04)
    --   p_ngay            ngày nghiệp vụ, DATE không có phần giờ
    -- Lỗi nghiệp vụ báo bằng RAISE_APPLICATION_ERROR với mã trong contract/error-codes.md. Package không COMMIT
    -- hay ROLLBACK, trừ chot_so_cuoi_ngay và phần ghi đăng nhập thất bại của PKG_AUTH (BR25).
    --
    -- mo_tai_khoan: p_ky_han là số tháng (1, 3, 6, 12) với tiết kiệm, NULL với thanh toán. p_tien_gui NULL hoặc 0
    -- là không gửi tiền ban đầu, chỉ hợp lệ với tài khoản thanh toán.
    --
    -- tim_khach_hang trả mỗi dòng một cặp khách hàng và tài khoản, sắp theo ho_ten, kh_id, tk_id; tối đa 50 khách.
    -- Khách không có tài khoản trong phạm vi vẫn có một dòng, các cột tài khoản NULL. Các cột theo thứ tự:
    --   kh_id          NUMBER
    --   ho_ten         VARCHAR2
    --   so_cccd        VARCHAR2  đã che: 8 dấu * và 4 số cuối, ví dụ ********0123
    --   ngay_sinh      DATE
    --   so_dien_thoai  VARCHAR2
    --   cn_id          NUMBER    chi nhánh quản lý hồ sơ
    --   kh_trang_thai  VARCHAR2  HOAT_DONG hoặc KHOA
    --   tk_id          NUMBER
    --   so_tai_khoan   VARCHAR2
    --   ma_loai        VARCHAR2  THANH_TOAN hoặc TIET_KIEM
    --   tk_trang_thai  VARCHAR2  HOAT_DONG, PHONG_TOA hoặc DONG
    --   so_du          NUMBER

    -- Mở tài khoản loại p_ltk_id tại chi nhánh của người thực hiện; tiết kiệm gắn biểu lãi suất, ghi tiền gửi ban đầu. Vai trò: GIAO_DICH_VIEN. Lỗi: -20007, -20009, -20010, -20013, -20015, -20018, -20022. BR02, BR04, BR18, BR19.
    PROCEDURE mo_tai_khoan(
        p_kh_id          IN  NUMBER,
        p_ltk_id         IN  NUMBER,
        p_ky_han         IN  NUMBER,
        p_tien_gui       IN  NUMBER,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_tk_id          OUT NUMBER,
        o_so_tai_khoan   OUT VARCHAR2
    );

    -- Phong tỏa tài khoản: ghi PHONG_TOA và đổi trạng thái sang PHONG_TOA cùng lúc. Vai trò: GIAO_DICH_VIEN. Lỗi: -20002, -20003, -20005, -20013, -20022. BR06, BR14, BR21.
    PROCEDURE phong_toa(
        p_tk_id     IN NUMBER,
        p_ly_do     IN VARCHAR2,
        p_nguoi_id  IN NUMBER
    );

    -- Mở phong tỏa: đóng bản ghi PHONG_TOA đang mở và trả trạng thái HOAT_DONG cùng lúc. Vai trò: GIAO_DICH_VIEN. Lỗi: -20003, -20005, -20013, -20014, -20022. BR14, BR21.
    PROCEDURE mo_phong_toa(
        p_tk_id     IN NUMBER,
        p_ly_do     IN VARCHAR2,
        p_nguoi_id  IN NUMBER
    );

    -- Tất toán toàn bộ số dư (tiền mặt khi p_tk_nhan NULL) rồi đóng; o_gd_id NULL khi số dư bằng 0. Vai trò: GIAO_DICH_VIEN. Lỗi: -20002, -20003, -20005, -20006, -20008, -20013, -20015, -20016, -20021, -20022. BR02, BR04, BR09, BR10, BR11, BR20.
    PROCEDURE dong_tai_khoan(
        p_tk_id          IN  NUMBER,
        p_tk_nhan        IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER
    );

    -- Số dư hiện tại của tài khoản. Vai trò: KHACH_HANG (tài khoản của mình), GIAO_DICH_VIEN (trong phạm vi). Lỗi: -20005, -20022. BR14.
    FUNCTION lay_so_du(
        p_tk_id  IN NUMBER
    ) RETURN NUMBER;

    -- Tìm khách trong phạm vi chi nhánh: 12 chữ số khớp đúng CCCD, chuỗi chữ số khác khớp đúng số tài khoản, còn lại tìm theo họ tên. Vai trò: GIAO_DICH_VIEN. Lỗi: -20022. BR14, BR27.
    FUNCTION tim_khach_hang(
        p_tu_khoa   IN VARCHAR2,
        p_nguoi_id  IN NUMBER
    ) RETURN SYS_REFCURSOR;
END pkg_tai_khoan;
/
