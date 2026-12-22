--liquibase formatted sql

--changeset tv1:20261210-24-doi-ten-cot-khoa-ngoai
--comment: Đổi tên 6 cột khóa ngoại về đúng tên khóa chính chúng trỏ tới, theo tài liệu chuẩn.
-- Tài liệu chuẩn: khóa ngoại trùng tên khóa chính nó trỏ tới, trừ khi cần phân biệt (cn_cha_id, nguoi_mo_id).
-- PHONG_TOA có hai khóa ngoại tới NGUOI_DUNG: giữ nguoi_mo_id như ví dụ trong tài liệu, cột còn lại thành nd_id.
-- Tên khóa ngoại của PHONG_TOA có tên cột ở cuối nên đổi theo cột mới. Báo cáo v7 đã sửa Phụ lục A cho khớp.
ALTER TABLE khach_hang RENAME COLUMN cn_quan_ly_id TO cn_id;
ALTER TABLE giao_dich RENAME COLUMN nguoi_thuc_hien_id TO nd_id;
ALTER TABLE giao_dich RENAME COLUMN cn_thuc_hien_id TO cn_id;
ALTER TABLE phong_toa RENAME COLUMN nguoi_thuc_hien_id TO nd_id;
ALTER TABLE lan_chot_so RENAME COLUMN nguoi_chay_id TO nd_id;
ALTER TABLE yeu_cau RENAME COLUMN nguoi_thuc_hien_id TO nd_id;
ALTER TABLE phong_toa RENAME CONSTRAINT fk_phong_toa_nguoi_dung_nguoi_thuc_hien_id TO fk_phong_toa_nguoi_dung_nd_id;
--rollback ALTER TABLE phong_toa RENAME CONSTRAINT fk_phong_toa_nguoi_dung_nd_id TO fk_phong_toa_nguoi_dung_nguoi_thuc_hien_id;
--rollback ALTER TABLE yeu_cau RENAME COLUMN nd_id TO nguoi_thuc_hien_id;
--rollback ALTER TABLE lan_chot_so RENAME COLUMN nd_id TO nguoi_chay_id;
--rollback ALTER TABLE phong_toa RENAME COLUMN nd_id TO nguoi_thuc_hien_id;
--rollback ALTER TABLE giao_dich RENAME COLUMN cn_id TO cn_thuc_hien_id;
--rollback ALTER TABLE giao_dich RENAME COLUMN nd_id TO nguoi_thuc_hien_id;
--rollback ALTER TABLE khach_hang RENAME COLUMN cn_id TO cn_quan_ly_id;
