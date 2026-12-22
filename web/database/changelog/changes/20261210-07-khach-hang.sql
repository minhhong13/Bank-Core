--liquibase formatted sql

--changeset tv1:20261210-07-khach-hang
--comment: Bảng KHACH_HANG (Phụ lục A.2). cn_quan_ly_id là chi nhánh tạo hồ sơ, dùng cho phạm vi tra cứu của giao dịch viên (BR14).
CREATE TABLE khach_hang (
    kh_id          NUMBER(10)    GENERATED ALWAYS AS IDENTITY,
    ho_ten         VARCHAR2(100) NOT NULL,
    ngay_sinh      DATE          NOT NULL,
    so_cccd        VARCHAR2(12)  NOT NULL,
    so_dien_thoai  VARCHAR2(15),
    email          VARCHAR2(100),
    dia_chi        VARCHAR2(200),
    cn_quan_ly_id  NUMBER(10)    NOT NULL,
    trang_thai     VARCHAR2(10)  DEFAULT 'HOAT_DONG' NOT NULL,
    ngay_tao       TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL,
    CONSTRAINT pk_khach_hang            PRIMARY KEY (kh_id),
    CONSTRAINT uq_khach_hang_cccd       UNIQUE (so_cccd),
    CONSTRAINT fk_khach_hang_cn         FOREIGN KEY (cn_quan_ly_id) REFERENCES chi_nhanh (cn_id),
    -- Đúng 12 chữ số (dữ liệu giả). VARCHAR2(12) đã chặn chuỗi dài hơn.
    CONSTRAINT ck_khach_hang_cccd       CHECK (REGEXP_LIKE(so_cccd, '^[0-9]{12}$')),
    CONSTRAINT ck_khach_hang_trang_thai CHECK (trang_thai IN ('HOAT_DONG', 'KHOA'))
);
--rollback DROP TABLE khach_hang;
