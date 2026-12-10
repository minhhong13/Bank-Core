CREATE OR REPLACE PACKAGE pkg_bao_cao AS
    -- PKG_BAO_CAO: chốt sổ, đối soát (Bảng 3.6, Bảng 4.1).
    -- Chữ ký chốt ở M1: sau M1 không đổi tên, kiểu hay thứ tự tham số; muốn đổi phải theo quy trình đổi chuẩn.
    -- Quy ước tham số chung của bốn package ghi ở đầu PKG_TAI_KHOAN.
    --
    -- chot_so_cuoi_ngay tự COMMIT sau từng bước, nên backend gọi ngoài mọi giao dịch Spring (BR25).
    -- doi_soat chạy trong giao dịch chỉ đọc do backend mở trước khi gọi (BR25). Con trỏ o_ket_qua mỗi dòng một
    -- chênh lệch, không có dòng nào là CÂN. Các cột theo thứ tự, cột không áp dụng là NULL:
    --   ma_kiem_tra   VARCHAR2  a đến g, theo UC15
    --   gd_id         NUMBER    giao dịch sai (a, b)
    --   tk_id         NUMBER    tài khoản sai (c đến f)
    --   cn_id         NUMBER    chi nhánh thiếu hoặc thừa tài khoản nội bộ (g)
    --   ngay          DATE      ngày của SO_DU_CUOI_NGAY lệch (e)
    --   gia_tri_dung  NUMBER    giá trị tính từ sổ cái (c, e)
    --   gia_tri_ghi   NUMBER    giá trị đang lưu (c, e)
    --   mo_ta         VARCHAR2  mô tả ngắn
    -- tong_so_du_he_thong chỉ dùng khi đối soát toàn hệ thống (UC15 bước 7).

    -- Chốt sổ ngày p_ngay theo hai giai đoạn dưới khóa ứng dụng EOD, tự COMMIT từng bước. Vai trò: QUAN_TRI. Lỗi: -20012, -20020, -20022. BR08, BR11, BR22, BR24, BR25, BR27.
    PROCEDURE chot_so_cuoi_ngay(
        p_ngay      IN  DATE,
        p_nguoi_id  IN  NUMBER,
        o_so_tk     OUT NUMBER,
        o_so_loi    OUT NUMBER
    );

    -- Đối soát sổ cái và dữ liệu phi chuẩn hóa (a đến g của UC15) cho toàn hệ thống (p_cn_id NULL) hoặc một chi nhánh. Vai trò: KIEM_TOAN_VIEN. Lỗi: -20022. BR01, BR17, BR20, BR21.
    PROCEDURE doi_soat(
        p_cn_id     IN  NUMBER,
        o_ket_qua   OUT SYS_REFCURSOR
    );

    -- Tổng số dư mọi tài khoản, kể cả tài khoản nội bộ; luôn phải bằng 0. Vai trò: KIEM_TOAN_VIEN. Lỗi: -20022. BR17.
    FUNCTION tong_so_du_he_thong RETURN NUMBER;
END pkg_bao_cao;
/
