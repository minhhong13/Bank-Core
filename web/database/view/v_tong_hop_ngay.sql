CREATE OR REPLACE VIEW v_tong_hop_ngay AS
-- V_TONG_HOP_NGAY: số giao dịch và tổng số tiền theo ngày hạch toán, loại, trạng thái và chi nhánh (Bảng 3.6, UC16).
-- trang_thai tách giao dịch đã bị hoàn tác (DA_HOAN_TAC) khỏi giao dịch còn hiệu lực. Giao dịch đảo có loai_gd
-- HOAN_TAC nên cũng nằm ở dòng riêng, không cộng hai lần.
-- cn_id: giao dịch có bút toán vào tài khoản QUY_TIEN_MAT thì lấy chi nhánh của quỹ đó (tiền mặt theo quỹ, BR20).
-- Giao dịch khác lấy GIAO_DICH.cn_id, là chi nhánh của giao dịch viên. NULL là giao dịch qua app hoặc của hệ thống.
-- tong_so_tien cộng GIAO_DICH.so_tien, là số tiền gốc, không gồm phí.
WITH quy AS (
    SELECT bt.gd_id,
           MAX(tk.cn_id) AS cn_id
      FROM but_toan bt
      JOIN tai_khoan tk ON tk.tk_id = bt.tk_id
     WHERE tk.muc_dich_noi_bo = 'QUY_TIEN_MAT'
     GROUP BY bt.gd_id
)
SELECT gd.ngay_hach_toan,
       gd.loai_gd,
       gd.trang_thai,
       NVL(quy.cn_id, gd.cn_id) AS cn_id,
       COUNT(*) AS so_giao_dich,
       SUM(gd.so_tien) AS tong_so_tien
  FROM giao_dich gd
  LEFT JOIN quy ON quy.gd_id = gd.gd_id
 GROUP BY gd.ngay_hach_toan, gd.loai_gd, gd.trang_thai, NVL(quy.cn_id, gd.cn_id);
