--liquibase formatted sql

--changeset tv1:20261210-09-nguoi-dung
--comment: Bảng NGUOI_DUNG (Phụ lục A.5). Mỗi người dùng gắn đúng một khách hàng hoặc một nhân viên.
-- Vai trò khớp loại người dùng (BR23) do trigger TRG_ND_VAI_TRO kiểm tra, thêm cùng đợt trigger.
CREATE TABLE nguoi_dung (
    nd_id            NUMBER(10)    GENERATED ALWAYS AS IDENTITY,
    ten_dang_nhap    VARCHAR2(50)  NOT NULL,
    mat_khau_hash    VARCHAR2(255) NOT NULL,
    vt_id            NUMBER(5)     NOT NULL,
    kh_id            NUMBER(10),
    nv_id            NUMBER(10),
    so_lan_sai       NUMBER(2)     DEFAULT 0 NOT NULL,
    khoa_den         TIMESTAMP,
    phien_ban_token  NUMBER(10)    DEFAULT 0 NOT NULL,
    trang_thai       VARCHAR2(10)  DEFAULT 'HOAT_DONG' NOT NULL,
    CONSTRAINT pk_nguoi_dung            PRIMARY KEY (nd_id),
    CONSTRAINT uq_nguoi_dung_ten        UNIQUE (ten_dang_nhap),
    -- UNIQUE một cột cho phép nhiều dòng NULL, nên đúng bản số 0..1 – 0..1 với KHACH_HANG và NHAN_VIEN.
    CONSTRAINT uq_nguoi_dung_kh         UNIQUE (kh_id),
    CONSTRAINT uq_nguoi_dung_nv         UNIQUE (nv_id),
    CONSTRAINT fk_nguoi_dung_vt         FOREIGN KEY (vt_id) REFERENCES vai_tro (vt_id),
    CONSTRAINT fk_nguoi_dung_kh         FOREIGN KEY (kh_id) REFERENCES khach_hang (kh_id),
    CONSTRAINT fk_nguoi_dung_nv         FOREIGN KEY (nv_id) REFERENCES nhan_vien (nv_id),
    CONSTRAINT ck_nguoi_dung_so_lan_sai CHECK (so_lan_sai >= 0),
    CONSTRAINT ck_nguoi_dung_phien_ban  CHECK (phien_ban_token >= 0),
    CONSTRAINT ck_nguoi_dung_trang_thai CHECK (trang_thai IN ('HOAT_DONG', 'KHOA')),
    CONSTRAINT ck_nguoi_dung_mot_loai   CHECK ((kh_id IS NOT NULL AND nv_id IS NULL)
                                            OR (kh_id IS NULL AND nv_id IS NOT NULL))
);
--rollback DROP TABLE nguoi_dung;
