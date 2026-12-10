--liquibase formatted sql

--changeset tv1:20261210-14-but-toan
--comment: Bảng BUT_TOAN (Phụ lục A.11), thực thể yếu của GIAO_DICH với khóa (gd_id, dong).
-- Bút toán bất biến (BR05) và cân Nợ – Có (BR01) do trigger TRG_BUT_TOAN_BAT_BIEN, TRG_GD_CAN_BANG kiểm tra.
-- Chỉ mục (tk_id, gd_id) cho sao kê thêm cùng các chỉ mục hiệu năng.
CREATE TABLE but_toan (
    gd_id          NUMBER(18)  NOT NULL,
    dong           NUMBER(3)   NOT NULL,
    tk_id          NUMBER(10)  NOT NULL,
    loai_but_toan  CHAR(2)     NOT NULL,
    so_tien        NUMBER(18)  NOT NULL,
    so_du_sau      NUMBER(18)  NOT NULL,
    CONSTRAINT pk_but_toan         PRIMARY KEY (gd_id, dong),
    CONSTRAINT fk_but_toan_gd      FOREIGN KEY (gd_id) REFERENCES giao_dich (gd_id),
    CONSTRAINT fk_but_toan_tk      FOREIGN KEY (tk_id) REFERENCES tai_khoan (tk_id),
    CONSTRAINT ck_but_toan_dong    CHECK (dong > 0),
    CONSTRAINT ck_but_toan_loai    CHECK (loai_but_toan IN ('NO', 'CO')),
    CONSTRAINT ck_but_toan_so_tien CHECK (so_tien > 0)
);
--rollback DROP TABLE but_toan;
