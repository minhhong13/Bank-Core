--liquibase formatted sql

--changeset tv1:20261210-10-lich-su-dang-nhap
--comment: Bảng LICH_SU_DANG_NHAP (Phụ lục A.6). Lần đăng nhập thất bại được PKG_AUTH ghi trong giao dịch tự trị nên không mất khi backend rollback (BR25).
CREATE TABLE lich_su_dang_nhap (
    ls_id       NUMBER(18)    GENERATED ALWAYS AS IDENTITY,
    nd_id       NUMBER(10)    NOT NULL,
    thoi_gian   TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL,
    ket_qua     VARCHAR2(15)  NOT NULL,
    dia_chi_ip  VARCHAR2(45),
    thiet_bi    VARCHAR2(10),
    CONSTRAINT pk_lich_su_dang_nhap          PRIMARY KEY (ls_id),
    CONSTRAINT fk_lich_su_dang_nhap_nd       FOREIGN KEY (nd_id) REFERENCES nguoi_dung (nd_id),
    CONSTRAINT ck_lich_su_dang_nhap_ket_qua  CHECK (ket_qua IN ('THANH_CONG', 'SAI_MAT_KHAU', 'BI_KHOA')),
    CONSTRAINT ck_lich_su_dang_nhap_thiet_bi CHECK (thiet_bi IN ('ANDROID', 'WEB'))
);
--rollback DROP TABLE lich_su_dang_nhap;
