--liquibase formatted sql

--changeset tv1:20261209-02-vai-tro
--comment: Bảng VAI_TRO (Phụ lục A.4). Bốn vai trò cố định của ứng dụng.
CREATE TABLE vai_tro (
    vt_id       NUMBER(5)     GENERATED ALWAYS AS IDENTITY,
    ma_vai_tro  VARCHAR2(20)  NOT NULL,
    mo_ta       VARCHAR2(200),
    CONSTRAINT pk_vai_tro    PRIMARY KEY (vt_id),
    CONSTRAINT uq_vai_tro_ma UNIQUE (ma_vai_tro),
    CONSTRAINT ck_vai_tro_ma CHECK (ma_vai_tro IN ('KHACH_HANG', 'GIAO_DICH_VIEN', 'KIEM_TOAN_VIEN', 'QUAN_TRI'))
);
--rollback DROP TABLE vai_tro;
