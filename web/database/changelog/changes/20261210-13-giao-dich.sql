--liquibase formatted sql

--changeset tv1:20261210-13-giao-dich
--comment: Bảng GIAO_DICH (Phụ lục A.10), đầu giao dịch của sổ cái bút toán kép. Chỉ package được ghi.
-- gd_goc_id UNIQUE nên mỗi giao dịch bị hoàn tác tối đa một lần (BR05).
CREATE TABLE giao_dich (
    gd_id               NUMBER(18)    GENERATED ALWAYS AS IDENTITY,
    ma_tham_chieu       VARCHAR2(36)  NOT NULL,
    loai_gd             VARCHAR2(15)  NOT NULL,
    trang_thai          VARCHAR2(12)  DEFAULT 'THANH_CONG' NOT NULL,
    so_tien             NUMBER(18)    NOT NULL,
    mo_ta               VARCHAR2(200),
    gd_goc_id           NUMBER(18),
    nguoi_thuc_hien_id  NUMBER(10)    NOT NULL,
    thoi_gian           TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL,
    ngay_hach_toan      DATE          NOT NULL,
    cn_thuc_hien_id     NUMBER(10),
    CONSTRAINT pk_giao_dich              PRIMARY KEY (gd_id),
    CONSTRAINT uq_giao_dich_tham_chieu   UNIQUE (ma_tham_chieu),
    CONSTRAINT uq_giao_dich_goc          UNIQUE (gd_goc_id),
    CONSTRAINT fk_giao_dich_goc          FOREIGN KEY (gd_goc_id)          REFERENCES giao_dich (gd_id),
    CONSTRAINT fk_giao_dich_nguoi        FOREIGN KEY (nguoi_thuc_hien_id) REFERENCES nguoi_dung (nd_id),
    CONSTRAINT fk_giao_dich_cn           FOREIGN KEY (cn_thuc_hien_id)    REFERENCES chi_nhanh (cn_id),
    CONSTRAINT ck_giao_dich_loai         CHECK (loai_gd IN ('CHUYEN_TIEN', 'NAP_TIEN', 'RUT_TIEN', 'TAT_TOAN',
                                                            'TINH_LAI', 'HOAN_TAC', 'CAP_QUY')),
    CONSTRAINT ck_giao_dich_trang_thai   CHECK (trang_thai IN ('THANH_CONG', 'DA_HOAN_TAC')),
    -- Số tiền gốc, không gồm phí. Cột NUMBER(18) tự làm tròn nên package kiểm tra số nguyên trên tham số (BR07).
    CONSTRAINT ck_giao_dich_so_tien      CHECK (so_tien > 0),
    -- Ngày nghiệp vụ theo giờ Việt Nam (BR24), không có giờ phút giây.
    CONSTRAINT ck_giao_dich_ngay         CHECK (ngay_hach_toan = TRUNC(ngay_hach_toan)),
    -- Loại HOAN_TAC khi và chỉ khi có giao dịch gốc, và không tự hoàn tác chính mình.
    CONSTRAINT ck_giao_dich_hoan_tac     CHECK ((loai_gd = 'HOAN_TAC' AND gd_goc_id IS NOT NULL)
                                             OR (loai_gd <> 'HOAN_TAC' AND gd_goc_id IS NULL)),
    CONSTRAINT ck_giao_dich_khong_tu_goc CHECK (gd_goc_id IS NULL OR gd_goc_id <> gd_id)
);
--rollback DROP TABLE giao_dich;
