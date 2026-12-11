CREATE OR REPLACE TRIGGER trg_but_toan_bat_bien
    BEFORE UPDATE OR DELETE ON but_toan
BEGIN
    -- TRG_BUT_TOAN_BAT_BIEN (Bảng 3.6): bút toán đã ghi không được sửa hay xóa (BR05).
    -- Sai sót xử lý bằng giao dịch hoàn tác (bút toán đảo, UC21), không sửa dòng cũ.
    -- Trigger mức câu lệnh nên chặn cả câu UPDATE, DELETE không khớp dòng nào. TRUNCATE là DDL, không qua trigger,
    -- và tài khoản ứng dụng không có quyền TRUNCATE.
    -- Lỗi -20024 INTEGRITY_VIOLATION (contract/error-codes.md), chỉ xảy ra khi code sai hoặc có người sửa tay dữ liệu.
    RAISE_APPLICATION_ERROR(-20024, 'INTEGRITY_VIOLATION: bút toán đã ghi không được sửa hay xóa (BR05)');
END;
/
