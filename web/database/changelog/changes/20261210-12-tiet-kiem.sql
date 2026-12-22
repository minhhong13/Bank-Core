--liquibase formatted sql

--changeset tv1:20261210-12-tiet-kiem
--comment: Bảng TIET_KIEM (Phụ lục A.9), chuyên biệt hóa của TAI_KHOAN nên dùng chung khóa tk_id.
-- Chỉ tài khoản loại TIET_KIEM mới có dòng ở đây (PKG_TAI_KHOAN bảo đảm, UC15 đối soát).
-- Trigger chặn sửa ngay_dao_han thêm cùng đợt trigger.
CREATE TABLE tiet_kiem (
    tk_id         NUMBER(10)  NOT NULL,
    bls_id        NUMBER(10)  NOT NULL,
    ngay_dao_han  DATE        NOT NULL,
    CONSTRAINT pk_tiet_kiem         PRIMARY KEY (tk_id),
    CONSTRAINT fk_tiet_kiem_tk      FOREIGN KEY (tk_id)  REFERENCES tai_khoan (tk_id),
    CONSTRAINT fk_tiet_kiem_bls     FOREIGN KEY (bls_id) REFERENCES bieu_lai_suat (bls_id),
    -- Ghi một lần khi mở: ADD_MONTHS(ngày nghiệp vụ mở, kỳ hạn), không có giờ phút giây.
    CONSTRAINT ck_tiet_kiem_dao_han CHECK (ngay_dao_han = TRUNC(ngay_dao_han))
);
--rollback DROP TABLE tiet_kiem;
