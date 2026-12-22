--liquibase formatted sql

--changeset tv1:20261210-18-yeu-cau
--comment: Bảng YEU_CAU (Phụ lục A.17) chống gửi trùng (BR04).
-- Khóa chính ma_tham_chieu chặn hai yêu cầu cùng mã chạy đồng thời.
-- Dòng được ghi trước mọi kiểm tra nghiệp vụ và bị ROLLBACK cùng yêu cầu thất bại.
CREATE TABLE yeu_cau (
    ma_tham_chieu       VARCHAR2(36)  NOT NULL,
    loai_yeu_cau        VARCHAR2(15)  NOT NULL,
    nguoi_thuc_hien_id  NUMBER(10)    NOT NULL,
    noi_dung            CLOB          NOT NULL,
    ket_qua             CLOB,
    thoi_gian           TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL,
    CONSTRAINT pk_yeu_cau          PRIMARY KEY (ma_tham_chieu),
    CONSTRAINT fk_yeu_cau_nguoi    FOREIGN KEY (nguoi_thuc_hien_id) REFERENCES nguoi_dung (nd_id),
    CONSTRAINT ck_yeu_cau_loai     CHECK (loai_yeu_cau IN ('CHUYEN_TIEN', 'NAP_TIEN', 'RUT_TIEN',
                                                           'MO_TAI_KHOAN', 'DONG_TAI_KHOAN', 'HOAN_TAC')),
    CONSTRAINT ck_yeu_cau_noi_dung CHECK (noi_dung IS JSON),
    -- NULL khi đang xử lý. Package ghi kết quả trước khi backend COMMIT.
    CONSTRAINT ck_yeu_cau_ket_qua  CHECK (ket_qua IS JSON)
);
--rollback DROP TABLE yeu_cau;
