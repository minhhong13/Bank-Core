CREATE OR REPLACE TRIGGER trg_tiet_kiem_dao_han
    BEFORE UPDATE OF ngay_dao_han ON tiet_kiem
    FOR EACH ROW
    WHEN (NEW.ngay_dao_han <> OLD.ngay_dao_han)
BEGIN
    -- Trigger chặn sửa TIET_KIEM.ngay_dao_han sau khi tạo (Bảng 3.4). Ngày đáo hạn là cột phi chuẩn hóa, ghi một lần
    -- trong PKG_TAI_KHOAN.mo_tai_khoan bằng ADD_MONTHS(ngày nghiệp vụ mở, kỳ hạn). Tất toán (BR10), tính lãi (BR11) và báo
    -- cáo sắp đáo hạn đều dựa vào cột này. Tài liệu chuẩn không đặt tên trigger này, tên ghi ở database/CHANGES.md.
    -- Câu UPDATE giữ nguyên giá trị thì cho qua. Thêm dòng mới không bị chặn.
    -- Lỗi -20024 INTEGRITY_VIOLATION (contract/error-codes.md), chỉ xảy ra khi code sai hoặc có người sửa tay dữ liệu.
    RAISE_APPLICATION_ERROR(-20024, 'INTEGRITY_VIOLATION: ngày đáo hạn của tài khoản tiết kiệm tk_id ' || :OLD.tk_id
        || ' ghi một lần khi mở, không được sửa (Bảng 3.4)');
END;
/
