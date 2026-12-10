--liquibase formatted sql

--changeset tv1:20261210-08-nhan-vien
--comment: Bảng NHAN_VIEN (Phụ lục A.3). Chức vụ không lưu ở đây mà thể hiện bằng vai trò của NGUOI_DUNG (mục 3.4).
CREATE TABLE nhan_vien (
    nv_id         NUMBER(10)    GENERATED ALWAYS AS IDENTITY,
    ma_nhan_vien  VARCHAR2(10)  NOT NULL,
    ho_ten        VARCHAR2(100) NOT NULL,
    cn_id         NUMBER(10)    NOT NULL,
    trang_thai    VARCHAR2(10)  DEFAULT 'HOAT_DONG' NOT NULL,
    CONSTRAINT pk_nhan_vien            PRIMARY KEY (nv_id),
    CONSTRAINT uq_nhan_vien_ma         UNIQUE (ma_nhan_vien),
    CONSTRAINT fk_nhan_vien_cn         FOREIGN KEY (cn_id) REFERENCES chi_nhanh (cn_id),
    CONSTRAINT ck_nhan_vien_trang_thai CHECK (trang_thai IN ('HOAT_DONG', 'NGHI'))
);
--rollback DROP TABLE nhan_vien;
