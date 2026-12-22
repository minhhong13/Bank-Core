--liquibase formatted sql

--changeset tv1:20261210-15-phong-toa
--comment: Bảng PHONG_TOA (Phụ lục A.12), lịch sử phong tỏa. ket_thuc NULL là đang phong tỏa. PKG_TAI_KHOAN đổi bản ghi này cùng lúc với TAI_KHOAN.trang_thai (BR21).
CREATE TABLE phong_toa (
    pt_id               NUMBER(18)    GENERATED ALWAYS AS IDENTITY,
    tk_id               NUMBER(10)    NOT NULL,
    ly_do               VARCHAR2(200) NOT NULL,
    nguoi_thuc_hien_id  NUMBER(10)    NOT NULL,
    bat_dau             TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL,
    ket_thuc            TIMESTAMP,
    nguoi_mo_id         NUMBER(10),
    ly_do_mo            VARCHAR2(200),
    CONSTRAINT pk_phong_toa          PRIMARY KEY (pt_id),
    CONSTRAINT fk_phong_toa_tk       FOREIGN KEY (tk_id)              REFERENCES tai_khoan (tk_id),
    CONSTRAINT fk_phong_toa_nguoi    FOREIGN KEY (nguoi_thuc_hien_id) REFERENCES nguoi_dung (nd_id),
    CONSTRAINT fk_phong_toa_nguoi_mo FOREIGN KEY (nguoi_mo_id)        REFERENCES nguoi_dung (nd_id),
    CONSTRAINT ck_phong_toa_ket_thuc CHECK (ket_thuc > bat_dau),
    -- Đang phong tỏa thì chưa có thời điểm kết thúc, người mở, lý do mở. Đã mở thì có đủ cả ba.
    CONSTRAINT ck_phong_toa_mo       CHECK ((ket_thuc IS NULL AND nguoi_mo_id IS NULL AND ly_do_mo IS NULL)
                                         OR (ket_thuc IS NOT NULL AND nguoi_mo_id IS NOT NULL AND ly_do_mo IS NOT NULL))
);
-- BR21: mỗi tài khoản tối đa một phong tỏa đang mở. Dòng đã kết thúc cho biểu thức bằng NULL nên không vào chỉ mục.
CREATE UNIQUE INDEX uq_phong_toa_dang_mo ON phong_toa (CASE WHEN ket_thuc IS NULL THEN tk_id END);
--rollback DROP TABLE phong_toa;
