# SQL tham chiếu cho báo cáo Web

Các truy vấn chỉ đọc dùng để đối chiếu nguồn dữ liệu và kiểm thử. Quyền truy cập thực tế phải được kiểm tra theo danh tính và phạm vi được cấp.

## 1. Danh sách khách hàng

**Nguồn:** `DT08_OWNER.KHACH_HANG`  
**Trường:** `KH_ID`, `HO_TEN`, `CN_ID`, `TRANG_THAI`, `NGAY_TAO`. Bỏ `SO_CCCD`, điện thoại, email và địa chỉ khỏi danh sách báo cáo vì không cần cho mục đích tổng hợp.

```sql
SELECT KH_ID, HO_TEN, CN_ID, TRANG_THAI, NGAY_TAO
FROM DT08_OWNER.KHACH_HANG
WHERE (:p_branch_id IS NULL OR CN_ID = :p_branch_id)
  AND (:p_status IS NULL OR TRANG_THAI = :p_status)
ORDER BY NGAY_TAO DESC, KH_ID;
```

## 2. Khách hàng theo chi nhánh

**Nguồn:** `KHACH_HANG`; nhóm theo mã chi nhánh. Nếu có `CN_ID IS NULL`, giữ thành nhóm riêng.

```sql
SELECT CN_ID, COUNT(KH_ID) AS SO_KHACH_HANG
FROM DT08_OWNER.KHACH_HANG
GROUP BY CN_ID
ORDER BY CN_ID NULLS LAST;
```

## 3. Danh sách tài khoản

**Nguồn:** `V_TAI_KHOAN_CONG_KHAI`, view đã cung cấp tên các cột hiển thị công khai.

```sql
SELECT TK_ID, SO_TAI_KHOAN, KH_ID, HO_TEN, MA_LOAI, CN_ID,
       SO_DU, TRANG_THAI, NGAY_MO, NGAY_DONG
FROM DT08_OWNER.V_TAI_KHOAN_CONG_KHAI
WHERE (:p_branch_id IS NULL OR CN_ID = :p_branch_id)
  AND (:p_status IS NULL OR TRANG_THAI = :p_status)
  AND (:p_type IS NULL OR MA_LOAI = :p_type)
ORDER BY NGAY_MO DESC, TK_ID;
```

## 4. Tổng số dư theo trạng thái và tiền tệ

**Nguồn:** `V_TAI_KHOAN_CONG_KHAI` nối `TAI_KHOAN` theo `TK_ID` để lấy `TIEN_TE`. Tổng số dư chỉ cộng tài khoản công khai; không trộn tài khoản nội bộ.

```sql
SELECT v.TRANG_THAI, t.TIEN_TE, COUNT(v.TK_ID) AS SO_TAI_KHOAN,
       SUM(v.SO_DU) AS TONG_SO_DU
FROM DT08_OWNER.V_TAI_KHOAN_CONG_KHAI v
JOIN DT08_OWNER.TAI_KHOAN t ON t.TK_ID = v.TK_ID
WHERE (:p_branch_id IS NULL OR v.CN_ID = :p_branch_id)
  AND (:p_status IS NULL OR v.TRANG_THAI = :p_status)
GROUP BY v.TRANG_THAI, t.TIEN_TE
ORDER BY v.TRANG_THAI, t.TIEN_TE;
```

## 5. Số lượng tài khoản theo loại

**Nguồn:** `V_TAI_KHOAN_CONG_KHAI`; phân loại theo `MA_LOAI`, không suy đoán tên cột ở bảng danh mục.

```sql
SELECT MA_LOAI, COUNT(TK_ID) AS SO_TAI_KHOAN, SUM(SO_DU) AS TONG_SO_DU
FROM DT08_OWNER.V_TAI_KHOAN_CONG_KHAI
WHERE (:p_branch_id IS NULL OR CN_ID = :p_branch_id)
  AND (:p_status IS NULL OR TRANG_THAI = :p_status)
  AND (:p_type IS NULL OR MA_LOAI = :p_type)
GROUP BY MA_LOAI
ORDER BY MA_LOAI;
```

## 6. Lịch sử giao dịch

**Nguồn:** `GIAO_DICH`. Không nối `BUT_TOAN` để tránh một giao dịch nhiều dòng bị nhân bản; không lấy các trường xác thực/người dùng.

```sql
SELECT GD_ID, MA_THAM_CHIEU, LOAI_GD, TRANG_THAI, SO_TIEN,
       MO_TA, GD_GOC_ID, THOI_GIAN, NGAY_HACH_TOAN, CN_ID
FROM DT08_OWNER.GIAO_DICH
WHERE (:p_from IS NULL OR NGAY_HACH_TOAN >= :p_from)
  AND (:p_to IS NULL OR NGAY_HACH_TOAN < :p_to + 1)
  AND (:p_branch_id IS NULL OR CN_ID = :p_branch_id)
  AND (:p_status IS NULL OR TRANG_THAI = :p_status)
  AND (:p_type IS NULL OR LOAI_GD = :p_type)
ORDER BY NGAY_HACH_TOAN DESC, THOI_GIAN DESC, GD_ID;
```

## 7. Tổng hợp giao dịch theo loại

**Nguồn:** `GIAO_DICH`. Mỗi giao dịch đóng góp `SO_TIEN` một lần. Giao dịch hoàn tác vẫn hiện theo loại/trạng thái ghi trong bảng; việc tính net turnover cần quy tắc nghiệp vụ được Backend/DBA xác nhận.

```sql
SELECT LOAI_GD, COUNT(GD_ID) AS SO_GIAO_DICH, SUM(SO_TIEN) AS TONG_SO_TIEN
FROM DT08_OWNER.GIAO_DICH
WHERE (:p_from IS NULL OR NGAY_HACH_TOAN >= :p_from)
  AND (:p_to IS NULL OR NGAY_HACH_TOAN < :p_to + 1)
  AND (:p_branch_id IS NULL OR CN_ID = :p_branch_id)
  AND (:p_status IS NULL OR TRANG_THAI = :p_status)
  AND (:p_type IS NULL OR LOAI_GD = :p_type)
GROUP BY LOAI_GD
ORDER BY LOAI_GD;
```

## 8. Tổng hợp giao dịch theo trạng thái

**Nguồn:** `GIAO_DICH`; giá trị là tổng các giao dịch trong trạng thái, không phải tổng bút toán.

```sql
SELECT TRANG_THAI, COUNT(GD_ID) AS SO_GIAO_DICH,
       SUM(SO_TIEN) AS TONG_SO_TIEN
FROM DT08_OWNER.GIAO_DICH
WHERE (:p_from IS NULL OR NGAY_HACH_TOAN >= :p_from)
  AND (:p_to IS NULL OR NGAY_HACH_TOAN < :p_to + 1)
  AND (:p_branch_id IS NULL OR CN_ID = :p_branch_id)
  AND (:p_status IS NULL OR TRANG_THAI = :p_status)
  AND (:p_type IS NULL OR LOAI_GD = :p_type)
GROUP BY TRANG_THAI
ORDER BY TRANG_THAI;
```

## 9. Tổng hợp giao dịch theo ngày

**Nguồn:** `V_TONG_HOP_NGAY`, đã có `SO_GIAO_DICH` và `TONG_SO_TIEN` theo ngày, loại, trạng thái, chi nhánh. Khi lọc tất cả chi nhánh, không loại dòng `CN_ID IS NULL`.

```sql
SELECT NGAY_HACH_TOAN, LOAI_GD, TRANG_THAI, CN_ID,
       SO_GIAO_DICH, TONG_SO_TIEN
FROM DT08_OWNER.V_TONG_HOP_NGAY
WHERE (:p_from IS NULL OR NGAY_HACH_TOAN >= :p_from)
  AND (:p_to IS NULL OR NGAY_HACH_TOAN <= :p_to)
  AND (:p_branch_id IS NULL OR CN_ID = :p_branch_id)
  AND (:p_status IS NULL OR TRANG_THAI = :p_status)
  AND (:p_type IS NULL OR LOAI_GD = :p_type)
ORDER BY NGAY_HACH_TOAN DESC, LOAI_GD, TRANG_THAI, CN_ID NULLS LAST;
```

## 10. Sao kê tài khoản

**Nguồn:** `V_SAO_KE`. Giữ từng dòng bút toán; không gộp theo `GD_ID`, vì một giao dịch có thể có nhiều posting trên tài khoản. `SO_DU_SAU` là số dư sau posting theo view.

```sql
SELECT TK_ID, GD_ID, DONG, NGAY_HACH_TOAN, THOI_GIAN, LOAI_GD,
       TRANG_THAI, MA_THAM_CHIEU, GD_GOC_ID, LOAI_BUT_TOAN,
       SO_TIEN, SO_DU_SAU, MO_TA
FROM DT08_OWNER.V_SAO_KE
WHERE TK_ID = :p_tk_id
  AND (:p_from IS NULL OR NGAY_HACH_TOAN >= :p_from)
  AND (:p_to IS NULL OR NGAY_HACH_TOAN <= :p_to)
ORDER BY NGAY_HACH_TOAN DESC, GD_ID DESC, DONG DESC;
```

## 11. Số dư cuối ngày

**Nguồn:** `SO_DU_CUOI_NGAY`, nối `TAI_KHOAN` theo `TK_ID` để lọc theo chi nhánh/trạng thái. Ngày thiếu snapshot không được tự sinh trong báo cáo.

```sql
SELECT s.TK_ID, t.SO_TAI_KHOAN, t.KH_ID, t.CN_ID, t.TIEN_TE,
       t.TRANG_THAI, s.NGAY, s.SO_DU_CUOI
FROM DT08_OWNER.SO_DU_CUOI_NGAY s
JOIN DT08_OWNER.TAI_KHOAN t ON t.TK_ID = s.TK_ID
WHERE (:p_from IS NULL OR s.NGAY >= :p_from)
  AND (:p_to IS NULL OR s.NGAY <= :p_to)
  AND (:p_branch_id IS NULL OR t.CN_ID = :p_branch_id)
  AND (:p_status IS NULL OR t.TRANG_THAI = :p_status)
ORDER BY s.NGAY DESC, s.TK_ID;
```

## 12. Tổng hợp giao dịch theo chi nhánh

**Nguồn:** `V_TONG_HOP_NGAY`. Tổng hợp lại các nhóm ngày/loại/trạng thái thành chi nhánh; `CN_ID NULL` được giữ thành nhóm riêng. Không dùng join chi nhánh.

```sql
SELECT CN_ID, SUM(SO_GIAO_DICH) AS SO_GIAO_DICH,
       SUM(TONG_SO_TIEN) AS TONG_SO_TIEN
FROM DT08_OWNER.V_TONG_HOP_NGAY
WHERE (:p_from IS NULL OR NGAY_HACH_TOAN >= :p_from)
  AND (:p_to IS NULL OR NGAY_HACH_TOAN <= :p_to)
  AND (:p_status IS NULL OR TRANG_THAI = :p_status)
  AND (:p_type IS NULL OR LOAI_GD = :p_type)
GROUP BY CN_ID
ORDER BY CN_ID NULLS LAST;
```
