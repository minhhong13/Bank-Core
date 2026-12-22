--liquibase formatted sql

--changeset tv1:20261209-04-bieu-lai-suat
--comment: Bảng BIEU_LAI_SUAT (Phụ lục A.15). Đổi lãi suất = thêm dòng mới, không sửa dòng cũ (BR19).
CREATE TABLE bieu_lai_suat (
    bls_id        NUMBER(10)   GENERATED ALWAYS AS IDENTITY,
    ky_han_thang  NUMBER(2)    NOT NULL,
    lai_suat_nam  NUMBER(5,2)  NOT NULL,
    hieu_luc_tu   DATE         NOT NULL,
    CONSTRAINT pk_bieu_lai_suat          PRIMARY KEY (bls_id),
    CONSTRAINT uq_bieu_lai_suat_ky_han   UNIQUE (ky_han_thang, hieu_luc_tu),
    CONSTRAINT ck_bieu_lai_suat_ky_han   CHECK (ky_han_thang IN (1, 3, 6, 12)),
    CONSTRAINT ck_bieu_lai_suat_lai_suat CHECK (lai_suat_nam >= 0),
    -- DATE của Oracle có cả giờ phút giây; ép về đầu ngày để UNIQUE theo ngày lịch có nghĩa.
    CONSTRAINT ck_bieu_lai_suat_ngay     CHECK (hieu_luc_tu = TRUNC(hieu_luc_tu))
);
--rollback DROP TABLE bieu_lai_suat;
