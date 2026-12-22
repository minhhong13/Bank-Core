--liquibase formatted sql

--changeset tv1:20261209-01-chi-nhanh
--comment: Bảng CHI_NHANH (Phụ lục A.1). Cây cấp trên – cấp dưới; đúng một hội sở (cn_cha_id NULL).
CREATE TABLE chi_nhanh (
    cn_id          NUMBER(10)    GENERATED ALWAYS AS IDENTITY,
    ma_chi_nhanh   VARCHAR2(10)  NOT NULL,
    ten_chi_nhanh  VARCHAR2(100) NOT NULL,
    dia_chi        VARCHAR2(200),
    cn_cha_id      NUMBER(10),
    trang_thai     VARCHAR2(10)  DEFAULT 'HOAT_DONG' NOT NULL,
    CONSTRAINT pk_chi_nhanh            PRIMARY KEY (cn_id),
    CONSTRAINT uq_chi_nhanh_ma         UNIQUE (ma_chi_nhanh),
    CONSTRAINT fk_chi_nhanh_cha        FOREIGN KEY (cn_cha_id) REFERENCES chi_nhanh (cn_id),
    CONSTRAINT ck_chi_nhanh_trang_thai CHECK (trang_thai IN ('HOAT_DONG', 'NGUNG')),
    CONSTRAINT ck_chi_nhanh_khong_tu_cha CHECK (cn_cha_id IS NULL OR cn_cha_id <> cn_id)
);
-- Oracle không có partial unique index: biểu thức CASE trả NULL cho chi nhánh thường (không vào chỉ mục),
-- trả 1 cho hội sở, nên chỉ có tối đa một dòng cn_cha_id NULL.
CREATE UNIQUE INDEX uq_chi_nhanh_hoi_so ON chi_nhanh (CASE WHEN cn_cha_id IS NULL THEN 1 END);
-- Chỉ mục cho khóa ngoại: CTE đệ quy tìm chi nhánh cấp dưới (BR14) duyệt theo cn_cha_id.
CREATE INDEX idx_chi_nhanh_cha ON chi_nhanh (cn_cha_id);
--rollback DROP TABLE chi_nhanh;
