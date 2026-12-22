CREATE OR REPLACE VIEW v_tai_khoan_cong_khai AS
-- V_TAI_KHOAN_CONG_KHAI: tài khoản khách hàng trong phạm vi chi nhánh của người dùng hiện tại, CCCD đã che
-- (Bảng 3.6, UC11, BR14). Phạm vi là chi nhánh CN_ID trong context CTX_NGAN_HANG và mọi chi nhánh cấp dưới.
-- CN_ID chỉ PKG_AUTH.dat_phien đặt được (BR27). Chưa có phiên, hoặc phiên của khách hàng (CN_ID trống), thì
-- view không trả dòng nào. Tài khoản nội bộ không có trong view (BR18).
-- so_cccd đã che giống PKG_TAI_KHOAN.tim_khach_hang: 8 dấu * và 4 số cuối.
WITH pham_vi (cn_id) AS (
    SELECT cn.cn_id
      FROM chi_nhanh cn
     WHERE cn.cn_id = TO_NUMBER(SYS_CONTEXT('CTX_NGAN_HANG', 'CN_ID'))
    UNION ALL
    SELECT con.cn_id
      FROM chi_nhanh con
      JOIN pham_vi cha ON con.cn_cha_id = cha.cn_id
)
SELECT tk.tk_id,
       tk.so_tai_khoan,
       tk.kh_id,
       kh.ho_ten,
       '********' || SUBSTR(kh.so_cccd, -4) AS so_cccd,
       ltk.ma_loai,
       tk.cn_id,
       tk.so_du,
       tk.trang_thai,
       tk.ngay_mo,
       tk.ngay_dong
  FROM tai_khoan tk
  JOIN khach_hang kh ON kh.kh_id = tk.kh_id
  JOIN loai_tai_khoan ltk ON ltk.ltk_id = tk.ltk_id
 WHERE tk.cn_id IN (SELECT pv.cn_id FROM pham_vi pv);
