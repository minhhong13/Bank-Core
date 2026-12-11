CREATE OR REPLACE TRIGGER trg_cn_khong_chu_trinh
    AFTER INSERT OR UPDATE OF cn_cha_id ON chi_nhanh
DECLARE
    -- TRG_CN_KHONG_CHU_TRINH (Bảng 3.6): cây chi nhánh không có chu trình. Lưới an toàn khi script khởi tạo thêm chi
    -- nhánh hoặc sửa cn_cha_id, tài khoản ứng dụng không có quyền ghi CHI_NHANH.
    -- Mỗi chi nhánh có đúng một cha, nên cây không có chu trình khi và chỉ khi mọi chi nhánh đi ngược lên được hội sở
    -- (dòng có cn_cha_id NULL). Đếm số chi nhánh đi xuống được từ hội sở, thiếu so với tổng số là có chu trình.
    -- Trigger mức câu lệnh nên đọc được chính bảng CHI_NHANH sau khi câu lệnh chạy xong. Chi nhánh tự làm cha của
    -- mình đã bị CHECK chặn, hai hội sở đã bị chỉ mục duy nhất chặn.
    -- Lỗi -20024 INTEGRITY_VIOLATION (contract/error-codes.md), câu lệnh bị hủy.
    l_tong      NUMBER;
    l_tu_goc    NUMBER;
BEGIN
    SELECT COUNT(*) INTO l_tong FROM chi_nhanh;
    SELECT COUNT(*)
      INTO l_tu_goc
      FROM chi_nhanh
     START WITH cn_cha_id IS NULL
     CONNECT BY NOCYCLE PRIOR cn_id = cn_cha_id;
    IF l_tu_goc < l_tong THEN
        RAISE_APPLICATION_ERROR(-20024, 'INTEGRITY_VIOLATION: cây chi nhánh có chu trình, ' || (l_tong - l_tu_goc)
            || ' chi nhánh không đi ngược lên được hội sở');
    END IF;
END;
/
