--liquibase formatted sql

--changeset tv1:20261210-11-tai-khoan
--comment: Bảng TAI_KHOAN (Phụ lục A.8): tài khoản khách hàng và tài khoản nội bộ (kh_id NULL, có muc_dich_noi_bo).
-- so_du chỉ PKG_GIAO_DICH cập nhật (mục 3.4). Chỉ mục hiệu năng thêm sau khi có dữ liệu demo, để đo EXPLAIN PLAN trước và sau.
CREATE TABLE tai_khoan (
    tk_id            NUMBER(10)    GENERATED ALWAYS AS IDENTITY,
    so_tai_khoan     VARCHAR2(14)  NOT NULL,
    kh_id            NUMBER(10),
    muc_dich_noi_bo  VARCHAR2(15),
    ltk_id           NUMBER(5)     NOT NULL,
    cn_id            NUMBER(10)    NOT NULL,
    so_du            NUMBER(18)    DEFAULT 0 NOT NULL,
    tien_te          CHAR(3)       DEFAULT 'VND' NOT NULL,
    trang_thai       VARCHAR2(12)  DEFAULT 'HOAT_DONG' NOT NULL,
    ngay_mo          TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL,
    ngay_dong        TIMESTAMP,
    CONSTRAINT pk_tai_khoan            PRIMARY KEY (tk_id),
    CONSTRAINT uq_tai_khoan_so         UNIQUE (so_tai_khoan),
    CONSTRAINT fk_tai_khoan_kh         FOREIGN KEY (kh_id)  REFERENCES khach_hang (kh_id),
    CONSTRAINT fk_tai_khoan_ltk        FOREIGN KEY (ltk_id) REFERENCES loai_tai_khoan (ltk_id),
    CONSTRAINT fk_tai_khoan_cn         FOREIGN KEY (cn_id)  REFERENCES chi_nhanh (cn_id),
    CONSTRAINT ck_tai_khoan_muc_dich   CHECK (muc_dich_noi_bo IN ('QUY_TIEN_MAT', 'THU_PHI', 'CHI_LAI', 'NGUON_VON')),
    CONSTRAINT ck_tai_khoan_tien_te    CHECK (tien_te = 'VND'),
    CONSTRAINT ck_tai_khoan_trang_thai CHECK (trang_thai IN ('HOAT_DONG', 'PHONG_TOA', 'DONG')),
    -- Số dư khách hàng không âm. Tài khoản nội bộ được âm (quy ước Có cộng, Nợ trừ, tổng toàn hệ thống bằng 0, BR17).
    CONSTRAINT ck_tai_khoan_so_du      CHECK (kh_id IS NULL OR so_du >= 0),
    -- Tài khoản nội bộ khi và chỉ khi có mục đích.
    CONSTRAINT ck_tai_khoan_noi_bo     CHECK ((kh_id IS NULL AND muc_dich_noi_bo IS NOT NULL)
                                           OR (kh_id IS NOT NULL AND muc_dich_noi_bo IS NULL)),
    -- Đã đóng thì có ngày đóng và số dư 0. Chưa đóng thì chưa có ngày đóng.
    CONSTRAINT ck_tai_khoan_dong       CHECK ((trang_thai = 'DONG' AND ngay_dong IS NOT NULL AND so_du = 0)
                                           OR (trang_thai IN ('HOAT_DONG', 'PHONG_TOA') AND ngay_dong IS NULL)),
    CONSTRAINT ck_tai_khoan_ngay_dong  CHECK (ngay_dong >= ngay_mo)
);
-- BR20: mỗi chi nhánh tối đa một tài khoản nội bộ cho mỗi mục đích. Với tài khoản khách hàng cả hai biểu thức
-- đều NULL nên dòng không vào chỉ mục. Không viết thẳng (cn_id, muc_dich_noi_bo) vì Oracle coi (1, NULL) và
-- (1, NULL) là trùng, khi đó mỗi chi nhánh chỉ mở được một tài khoản khách hàng.
CREATE UNIQUE INDEX uq_tai_khoan_noi_bo ON tai_khoan (
    CASE WHEN muc_dich_noi_bo IS NOT NULL THEN cn_id END,
    muc_dich_noi_bo
);
--rollback DROP TABLE tai_khoan;
