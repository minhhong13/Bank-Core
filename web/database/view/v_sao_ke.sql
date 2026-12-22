CREATE OR REPLACE VIEW v_sao_ke AS
-- V_SAO_KE: sao kê, mỗi dòng một bút toán kèm thông tin giao dịch (Bảng 3.6, UC04).
-- Sắp mới nhất trước theo ngay_hach_toan, gd_id, dong (UC04 bước 4). Backend lọc theo tk_id và khoảng ngay_hach_toan.
-- Thứ tự này khớp so_du_sau vì gd_id được cấp sau khi khóa tài khoản.
-- Câu truy vấn có phân trang (OFFSET, FETCH) vẫn ghi lại ORDER BY này vì Oracle chỉ bảo đảm thứ tự của câu ngoài cùng.
-- Backend kiểm tra tài khoản thuộc khách đang đăng nhập trước khi đọc view (BR14).
-- trang_thai là trạng thái giao dịch (THANH_CONG hoặc DA_HOAN_TAC). gd_goc_id khác NULL ở giao dịch HOAN_TAC.
SELECT bt.tk_id,
       bt.gd_id,
       bt.dong,
       gd.ngay_hach_toan,
       gd.thoi_gian,
       gd.loai_gd,
       gd.trang_thai,
       gd.ma_tham_chieu,
       gd.gd_goc_id,
       bt.loai_but_toan,
       bt.so_tien,
       bt.so_du_sau,
       gd.mo_ta
  FROM but_toan bt
  JOIN giao_dich gd ON gd.gd_id = bt.gd_id
 ORDER BY gd.ngay_hach_toan DESC, bt.gd_id DESC, bt.dong DESC;
