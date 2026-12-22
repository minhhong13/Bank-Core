--liquibase formatted sql

--changeset tv1:20261210-23-doi-kieu-khoa-dai-dien
--comment: Đổi kiểu khóa đại diện và các khóa ngoại trỏ tới chúng về NUMBER(10) theo tài liệu chuẩn.
-- Tài liệu chuẩn: khóa đại diện là NUMBER(10) GENERATED AS IDENTITY. Phụ lục A cũ ghi NUMBER(5) và NUMBER(18), báo cáo v7 đã sửa.
-- Tăng NUMBER(5) lên NUMBER(10) làm được cả khi bảng có dữ liệu. Giảm NUMBER(18) xuống NUMBER(10) cần cột rỗng (ORA-01440):
-- GIAO_DICH và BUT_TOAN đã được changeset 22 làm rỗng, LICH_SU_DANG_NHAP, PHONG_TOA, NHAT_KY_KIEM_TOAN chưa có dữ liệu.
-- Khi hoàn tác, chỉ trả bốn cột lớn về NUMBER(18). vt_id, ltk_id giữ NUMBER(10) vì VAI_TRO, LOAI_TAI_KHOAN có dữ liệu (ORA-01440).
ALTER TABLE vai_tro MODIFY vt_id NUMBER(10);
ALTER TABLE nguoi_dung MODIFY vt_id NUMBER(10);
ALTER TABLE loai_tai_khoan MODIFY ltk_id NUMBER(10);
ALTER TABLE tai_khoan MODIFY ltk_id NUMBER(10);
ALTER TABLE lich_su_dang_nhap MODIFY ls_id NUMBER(10);
ALTER TABLE giao_dich MODIFY gd_id NUMBER(10);
ALTER TABLE giao_dich MODIFY gd_goc_id NUMBER(10);
ALTER TABLE but_toan MODIFY gd_id NUMBER(10);
ALTER TABLE phong_toa MODIFY pt_id NUMBER(10);
ALTER TABLE nhat_ky_kiem_toan MODIFY nk_id NUMBER(10);
--rollback ALTER TABLE nhat_ky_kiem_toan MODIFY nk_id NUMBER(18);
--rollback ALTER TABLE phong_toa MODIFY pt_id NUMBER(18);
--rollback ALTER TABLE but_toan MODIFY gd_id NUMBER(18);
--rollback ALTER TABLE giao_dich MODIFY gd_goc_id NUMBER(18);
--rollback ALTER TABLE giao_dich MODIFY gd_id NUMBER(18);
--rollback ALTER TABLE lich_su_dang_nhap MODIFY ls_id NUMBER(18);
