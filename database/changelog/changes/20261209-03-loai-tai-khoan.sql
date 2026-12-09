--liquibase formatted sql

--changeset tv1:20261209-03-loai-tai-khoan
--comment: Bảng LOAI_TAI_KHOAN (Phụ lục A.7). Tiền là NUMBER(18), nguyên đồng; hạn mức NULL = không giới hạn.
CREATE TABLE loai_tai_khoan (
    ltk_id           NUMBER(5)     GENERATED ALWAYS AS IDENTITY,
    ma_loai          VARCHAR2(15)  NOT NULL,
    ten_loai         VARCHAR2(60)  NOT NULL,
    so_du_toi_thieu  NUMBER(18)    DEFAULT 0 NOT NULL,
    han_muc_moi_gd   NUMBER(18),
    han_muc_ngay     NUMBER(18),
    phi_chuyen_tien  NUMBER(18)    DEFAULT 0 NOT NULL,
    CONSTRAINT pk_loai_tai_khoan           PRIMARY KEY (ltk_id),
    CONSTRAINT uq_loai_tai_khoan_ma        UNIQUE (ma_loai),
    CONSTRAINT ck_loai_tai_khoan_ma        CHECK (ma_loai IN ('THANH_TOAN', 'TIET_KIEM', 'NOI_BO')),
    CONSTRAINT ck_loai_tai_khoan_toi_thieu CHECK (so_du_toi_thieu >= 0),
    CONSTRAINT ck_loai_tai_khoan_hm_gd     CHECK (han_muc_moi_gd > 0),
    CONSTRAINT ck_loai_tai_khoan_hm_ngay   CHECK (han_muc_ngay > 0),
    -- Khi một trong hai là NULL, biểu thức thành UNKNOWN và CHECK cho qua: đúng ý "chỉ so khi cả hai khác NULL".
    CONSTRAINT ck_loai_tai_khoan_hm_ngay_gd CHECK (han_muc_ngay >= han_muc_moi_gd),
    CONSTRAINT ck_loai_tai_khoan_phi       CHECK (phi_chuyen_tien >= 0)
);
--rollback DROP TABLE loai_tai_khoan;
