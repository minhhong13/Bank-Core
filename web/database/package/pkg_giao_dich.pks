CREATE OR REPLACE PACKAGE pkg_giao_dich AS
    -- PKG_GIAO_DICH: chuyển, nạp, rút, hoàn tác, tính lãi, cấp quỹ (Bảng 3.6, Bảng 4.1).
    -- Chữ ký chốt ở M1: sau M1 không đổi tên, kiểu hay thứ tự tham số; muốn đổi phải theo quy trình đổi chuẩn.
    -- Quy ước tham số chung của bốn package ghi ở đầu PKG_TAI_KHOAN.
    --
    -- Thủ tục ghi khóa các tài khoản theo tk_id tăng dần (BR08), lấy ngày hạch toán sau khi đã khóa (BR24), ghi mọi
    -- bút toán của một giao dịch bằng một câu INSERT (BR01) và không COMMIT (BR25).
    -- Gửi lại cùng p_ma_tham_chieu với cùng nội dung thì nhận lại kết quả đã lưu; khác nội dung thì -20015 (BR04).
    -- Gặp ORA-00060 (deadlock) thì backend thử lại với cùng p_ma_tham_chieu (BR08).

    -- Chuyển tiền giữa hai tài khoản thanh toán, Nợ nguồn gồm cả phí. Vai trò: KHACH_HANG (nguồn của mình), GIAO_DICH_VIEN. Lỗi: -20001 đến -20007, -20013, -20015, -20022. BR01–BR08, BR10, BR14, BR17, BR18, BR24.
    PROCEDURE chuyen_tien(
        p_tk_nguon       IN  VARCHAR2,
        p_tk_dich        IN  VARCHAR2,
        p_so_tien        IN  NUMBER,
        p_mo_ta          IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER,
        o_so_du_nguon    OUT NUMBER
    );

    -- Nạp tiền mặt vào tài khoản thanh toán, đối ứng quỹ tiền mặt của chi nhánh người thực hiện; không tính hạn mức. Vai trò: GIAO_DICH_VIEN. Lỗi: -20003, -20005, -20007, -20013, -20015, -20022. BR01, BR03–BR08, BR18, BR20.
    PROCEDURE nap_tien(
        p_tk_id          IN  NUMBER,
        p_so_tien        IN  NUMBER,
        p_mo_ta          IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER,
        o_so_du_moi      OUT NUMBER
    );

    -- Rút tiền mặt từ tài khoản thanh toán, đối ứng quỹ tiền mặt của chi nhánh người thực hiện. Vai trò: GIAO_DICH_VIEN. Lỗi: -20001 đến -20005, -20007, -20013, -20015, -20016, -20022. BR01–BR08, BR10, BR18, BR20.
    PROCEDURE rut_tien(
        p_tk_id          IN  NUMBER,
        p_so_tien        IN  NUMBER,
        p_mo_ta          IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER,
        o_so_du_moi      OUT NUMBER
    );

    -- Hoàn tác giao dịch bằng giao dịch đảo, không sửa bút toán cũ, mỗi giao dịch tối đa một lần. Vai trò: GIAO_DICH_VIEN. Lỗi: -20011, -20015, -20016, -20017, -20019, -20022. BR04–BR08, BR14, BR17, BR20.
    PROCEDURE hoan_tac(
        p_gd_id          IN  NUMBER,
        p_ly_do          IN  VARCHAR2,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_moi_id      OUT NUMBER
    );

    -- Cấp quỹ tiền mặt cho chi nhánh p_cn_id (Nợ quỹ, Có NGUON_VON). Vai trò: QUAN_TRI và script khởi tạo. Lỗi: -20007, -20015, -20022. BR04, BR20, BR27.
    PROCEDURE cap_quy(
        p_cn_id          IN  NUMBER,
        p_so_tien        IN  NUMBER,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER
    );

    -- Giai đoạn 1 của chốt sổ: ghi lãi ngày p_ngay cho tài khoản tiết kiệm đủ điều kiện; chot_so_cuoi_ngay gọi, backend không gọi. Vai trò: QUAN_TRI. Lỗi: -20022. BR08, BR11, BR22, BR27.
    PROCEDURE tinh_lai(
        p_ngay      IN  DATE,
        p_nguoi_id  IN  NUMBER,
        o_so_tk     OUT NUMBER,
        o_so_loi    OUT NUMBER
    );

    -- Trả 1 nếu p_so_tien không vượt hạn mức mỗi giao dịch và hạn mức còn lại trong ngày, 0 nếu vượt. Vai trò: KHACH_HANG, GIAO_DICH_VIEN. Lỗi: -20005, -20022. BR07.
    FUNCTION kiem_tra_han_muc(
        p_tk_id    IN NUMBER,
        p_so_tien  IN NUMBER
    ) RETURN NUMBER;

    -- Hai thủ tục dưới thêm ở M3, không có trong Bảng 4.1: phần dùng chung với PKG_TAI_KHOAN. Bảng 3.4 chỉ cho
    -- PKG_GIAO_DICH cập nhật so_du, nên tiền gửi ban đầu (UC07 bước 6) và tất toán (UC13) ghi qua đây.
    -- ACCESSIBLE BY: chỉ PKG_TAI_KHOAN gọi được, backend và DT08_APP không gọi được dù có quyền EXECUTE.

    -- Tiền gửi ban đầu khi mở tài khoản (UC07 bước 6): phần ghi dùng chung với nap_tien, nhận cả tài khoản tiết kiệm; mã tham chiếu là mã của yêu cầu mở tài khoản. Vai trò: GIAO_DICH_VIEN. Lỗi: -20003, -20005, -20007, -20013, -20015, -20022. BR04, BR18, BR19, BR20.
    PROCEDURE nap_tien_mo_tai_khoan(
        p_tk_id          IN  NUMBER,
        p_so_tien        IN  NUMBER,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER
    ) ACCESSIBLE BY (PACKAGE pkg_tai_khoan);

    -- Giao dịch TAT_TOAN chi toàn bộ số dư sang tài khoản p_tk_nhan_id, hoặc tiền mặt từ quỹ chi nhánh người thực hiện khi p_tk_nhan_id NULL; o_gd_id NULL khi số dư bằng 0. Vai trò: GIAO_DICH_VIEN. Lỗi: -20015, -20016, -20022. BR02, BR07, BR09, BR20.
    PROCEDURE tat_toan(
        p_tk_id          IN  NUMBER,
        p_tk_nhan_id     IN  NUMBER,
        p_ma_tham_chieu  IN  VARCHAR2,
        p_nguoi_id       IN  NUMBER,
        o_gd_id          OUT NUMBER
    ) ACCESSIBLE BY (PACKAGE pkg_tai_khoan);
END pkg_giao_dich;
/
