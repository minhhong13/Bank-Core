CREATE OR REPLACE TRIGGER trg_gd_can_bang
    FOR INSERT ON but_toan
    COMPOUND TRIGGER
    -- TRG_GD_CAN_BANG (Bảng 3.6): mỗi giao dịch có ít nhất hai bút toán, có cả Nợ và Có, tổng Nợ bằng tổng Có (BR01).
    -- Phần AFTER EACH ROW chỉ ghi nhớ gd_id của các dòng vừa chèn. Phần AFTER STATEMENT đọc lại BUT_TOAN theo từng
    -- gd_id, việc này được phép vì câu INSERT đã chèn xong (đọc trong phần mức dòng sẽ bị lỗi bảng đang đổi ORA-04091).
    -- Đúng vì PKG_GIAO_DICH ghi mọi bút toán của một giao dịch bằng một câu INSERT, ứng dụng không có quyền INSERT
    -- trực tiếp. Ghi một giao dịch bằng nhiều câu INSERT thì câu đầu đã bị chặn vì chưa cân.
    -- Lỗi -20024 INTEGRITY_VIOLATION (contract/error-codes.md), chỉ xảy ra khi code sai. Lỗi làm hỏng cả câu INSERT,
    -- Oracle tự hoàn tác mọi dòng của câu đó.
    -- Biến khai báo chung ở đây vì phần AFTER EACH ROW, AFTER STATEMENT không có phần khai báo riêng. Oracle tạo lại
    -- chúng cho mỗi câu INSERT.
    -- Danh sách gd_id dùng khóa chuỗi vì gd_id NUMBER(10) có thể vượt giới hạn của PLS_INTEGER.
    TYPE t_ds_gd IS TABLE OF NUMBER INDEX BY VARCHAR2(10);
    l_ds_gd    t_ds_gd;
    l_khoa     VARCHAR2(10);
    l_gd       NUMBER;
    l_so_dong  PLS_INTEGER;
    l_so_no    PLS_INTEGER;
    l_so_co    PLS_INTEGER;
    l_tong_no  NUMBER;
    l_tong_co  NUMBER;

    AFTER EACH ROW IS
    BEGIN
        l_ds_gd(TO_CHAR(:NEW.gd_id)) := :NEW.gd_id;
    END AFTER EACH ROW;

    AFTER STATEMENT IS
    BEGIN
        l_khoa := l_ds_gd.FIRST;
        WHILE l_khoa IS NOT NULL LOOP
            l_gd := l_ds_gd(l_khoa);
            SELECT COUNT(*),
                   COUNT(CASE WHEN loai_but_toan = 'NO' THEN 1 END),
                   COUNT(CASE WHEN loai_but_toan = 'CO' THEN 1 END),
                   NVL(SUM(CASE WHEN loai_but_toan = 'NO' THEN so_tien END), 0),
                   NVL(SUM(CASE WHEN loai_but_toan = 'CO' THEN so_tien END), 0)
              INTO l_so_dong, l_so_no, l_so_co, l_tong_no, l_tong_co
              FROM but_toan
             WHERE gd_id = l_gd;
            IF l_so_dong < 2 OR l_so_no = 0 OR l_so_co = 0 OR l_tong_no <> l_tong_co THEN
                RAISE_APPLICATION_ERROR(-20024, 'INTEGRITY_VIOLATION: giao dịch ' || l_gd
                    || ' phải có ít nhất 2 bút toán, có cả Nợ và Có, tổng Nợ bằng tổng Có (BR01). Đang có '
                    || l_so_dong || ' dòng, Nợ ' || l_tong_no || ', Có ' || l_tong_co);
            END IF;
            l_khoa := l_ds_gd.NEXT(l_khoa);
        END LOOP;
    END AFTER STATEMENT;
END trg_gd_can_bang;
/
