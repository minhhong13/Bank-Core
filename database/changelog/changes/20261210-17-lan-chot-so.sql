--liquibase formatted sql

--changeset tv1:20261210-17-lan-chot-so
--comment: Bảng LAN_CHOT_SO (Phụ lục A.16), mỗi ngày một dòng. Chạy lại ngày bị lỗi thì cập nhật dòng cũ, đặt lại bat_dau và nguoi_chay_id (BR22).
CREATE TABLE lan_chot_so (
    ngay           DATE          NOT NULL,
    trang_thai     VARCHAR2(10)  NOT NULL,
    giai_doan      VARCHAR2(12)  NOT NULL,
    bat_dau        TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL,
    ket_thuc       TIMESTAMP,
    chi_tiet_loi   CLOB,
    nguoi_chay_id  NUMBER(10)    NOT NULL,
    CONSTRAINT pk_lan_chot_so            PRIMARY KEY (ngay),
    CONSTRAINT fk_lan_chot_so_nguoi      FOREIGN KEY (nguoi_chay_id) REFERENCES nguoi_dung (nd_id),
    CONSTRAINT ck_lan_chot_so_ngay       CHECK (ngay = TRUNC(ngay)),
    CONSTRAINT ck_lan_chot_so_trang_thai CHECK (trang_thai IN ('DANG_CHAY', 'HOAN_TAT', 'CO_LOI')),
    CONSTRAINT ck_lan_chot_so_giai_doan  CHECK (giai_doan IN ('TINH_LAI', 'CHOT_SO_DU')),
    CONSTRAINT ck_lan_chot_so_ket_thuc   CHECK (ket_thuc >= bat_dau),
    CONSTRAINT ck_lan_chot_so_loi_json   CHECK (chi_tiet_loi IS JSON)
);
--rollback DROP TABLE lan_chot_so;
