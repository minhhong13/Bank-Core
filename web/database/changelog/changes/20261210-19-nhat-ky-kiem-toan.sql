--liquibase formatted sql

--changeset tv1:20261210-19-nhat-ky-kiem-toan
--comment: Bảng NHAT_KY_KIEM_TOAN (Phụ lục A.14), do các trigger kiểm toán ghi (BR16).
-- Không có khóa ngoại để nhận nhật ký của nhiều bảng. Không bao giờ ghi mat_khau_hash (BR13).
CREATE TABLE nhat_ky_kiem_toan (
    nk_id            NUMBER(18)    GENERATED ALWAYS AS IDENTITY,
    ten_bang         VARCHAR2(30)  NOT NULL,
    khoa_ban_ghi     VARCHAR2(60)  NOT NULL,
    hanh_dong        VARCHAR2(10)  NOT NULL,
    gia_tri_cu       CLOB,
    gia_tri_moi      CLOB,
    nguoi_thuc_hien  VARCHAR2(60),
    thoi_gian        TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL,
    CONSTRAINT pk_nhat_ky_kiem_toan           PRIMARY KEY (nk_id),
    CONSTRAINT ck_nhat_ky_kiem_toan_hanh_dong CHECK (hanh_dong IN ('INSERT', 'UPDATE', 'DELETE')),
    CONSTRAINT ck_nhat_ky_kiem_toan_cu_json   CHECK (gia_tri_cu IS JSON),
    CONSTRAINT ck_nhat_ky_kiem_toan_moi_json  CHECK (gia_tri_moi IS JSON)
);
--rollback DROP TABLE nhat_ky_kiem_toan;
