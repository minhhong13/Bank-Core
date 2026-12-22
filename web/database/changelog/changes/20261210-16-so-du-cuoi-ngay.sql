--liquibase formatted sql

--changeset tv1:20261210-16-so-du-cuoi-ngay
--comment: Bảng SO_DU_CUOI_NGAY (Phụ lục A.13), thực thể yếu của TAI_KHOAN với khóa (tk_id, ngay).
-- Chỉ thủ tục chốt sổ ghi, tính từ các bút toán có ngay_hach_toan đến hết ngày (BR22).
CREATE TABLE so_du_cuoi_ngay (
    tk_id       NUMBER(10)  NOT NULL,
    ngay        DATE        NOT NULL,
    so_du_cuoi  NUMBER(18)  NOT NULL,
    CONSTRAINT pk_so_du_cuoi_ngay      PRIMARY KEY (tk_id, ngay),
    CONSTRAINT fk_so_du_cuoi_ngay_tk   FOREIGN KEY (tk_id) REFERENCES tai_khoan (tk_id),
    CONSTRAINT ck_so_du_cuoi_ngay_ngay CHECK (ngay = TRUNC(ngay))
);
--rollback DROP TABLE so_du_cuoi_ngay;
