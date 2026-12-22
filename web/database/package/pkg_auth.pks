CREATE OR REPLACE PACKAGE pkg_auth AS
    -- PKG_AUTH: đăng nhập, mật khẩu, vai trò, trạng thái người dùng và ngữ cảnh phiên (Bảng 3.6, Bảng 4.1).
    -- Chữ ký chốt ở M1: sau M1 không đổi tên, kiểu hay thứ tự tham số; muốn đổi phải theo quy trình đổi chuẩn.
    -- Quy ước tham số chung của bốn package ghi ở đầu PKG_TAI_KHOAN.
    --
    -- Ngữ cảnh phiên là application context CTX_NGAN_HANG, chỉ dat_phien đặt được (BR27). Backend gọi dat_phien
    -- ngay sau khi lấy kết nối từ pool và gọi xoa_phien trong khối finally, trên cùng kết nối đó (BR16).
    -- Thuộc tính, đọc bằng SYS_CONTEXT('CTX_NGAN_HANG', '<tên>'):
    --   ND_ID     nd_id của người dùng
    --   VAI_TRO   KHACH_HANG, GIAO_DICH_VIEN, KIEM_TOAN_VIEN hoặc QUAN_TRI
    --   CN_ID     chi nhánh công tác của nhân viên; NULL với khách hàng
    -- CLIENT_IDENTIFIER của phiên là tên đăng nhập, để nhật ký kiểm toán ghi người thực hiện (BR16).
    --
    -- ghi_nhan_dang_nhap được gọi khi chưa có phiên nên không đọc ngữ cảnh. p_ket_qua là THANH_CONG, SAI_MAT_KHAU
    -- hoặc BI_KHOA; p_thiet_bi là ANDROID hoặc WEB. o_bi_khoa = 1 khi sau lần ghi này tài khoản đang bị tạm khóa:
    -- sai lần thứ 5, hoặc đăng nhập đúng nhưng một lần sai song song vừa khóa (UC01 bước 6a). Ngược lại o_bi_khoa = 0.
    -- Lần sai được ghi trong giao dịch tự trị nên vẫn còn khi backend ROLLBACK (BR25).

    -- Ghi một lần đăng nhập của p_ten, cập nhật so_lan_sai và khoa_den. Vai trò: chưa đăng nhập. Lỗi: không. BR12, BR25, BR26.
    PROCEDURE ghi_nhan_dang_nhap(
        p_ten       IN  VARCHAR2,
        p_ket_qua   IN  VARCHAR2,
        p_ip        IN  VARCHAR2,
        p_thiet_bi  IN  VARCHAR2,
        o_bi_khoa   OUT NUMBER
    );

    -- Đổi mật khẩu (hash do backend băm) của chính người dùng trong ngữ cảnh, trả phien_ban_token mới. Vai trò: mọi vai trò. Lỗi: -20022. BR13, BR26, BR27.
    PROCEDURE doi_mat_khau(
        p_nd_id            IN  NUMBER,
        p_hash_moi         IN  VARCHAR2,
        o_phien_ban_token  OUT NUMBER
    );

    -- Đổi vai trò của người dùng, tăng phien_ban_token. Vai trò: QUAN_TRI. Lỗi: -20022. BR16, BR23, BR26, BR27.
    PROCEDURE doi_vai_tro(
        p_nd_id  IN NUMBER,
        p_vt_id  IN NUMBER
    );

    -- Khóa (KHOA) hoặc mở khóa (HOAT_DONG) người dùng, tăng phien_ban_token; mở khóa đặt lại so_lan_sai, khoa_den. Vai trò: QUAN_TRI. Lỗi: -20022. BR16, BR26, BR27.
    PROCEDURE dat_trang_thai(
        p_nd_id       IN NUMBER,
        p_trang_thai  IN VARCHAR2
    );

    -- Đặt CLIENT_IDENTIFIER và ngữ cảnh CTX_NGAN_HANG cho p_nd_id, gọi đầu mỗi yêu cầu. Vai trò: không kiểm tra. Lỗi: -20022 khi không có người dùng. BR16, BR27.
    PROCEDURE dat_phien(
        p_nd_id  IN NUMBER
    );

    -- Xóa CLIENT_IDENTIFIER và ngữ cảnh CTX_NGAN_HANG, gọi trong khối finally của mỗi yêu cầu. Vai trò: không kiểm tra. Lỗi: không. BR16.
    PROCEDURE xoa_phien;
END pkg_auth;
/
