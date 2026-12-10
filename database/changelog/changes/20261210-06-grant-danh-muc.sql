--liquibase formatted sql

--changeset tv1:20261210-06-grant-danh-muc
--comment: Cấp quyền trên 4 bảng danh mục theo mục 3.5 báo cáo. DT08_READ (TV2) chỉ đọc; DT08_APP (backend) đọc, sửa hạn mức và phí, thêm dòng lãi suất. Oracle chỉ nhận một đối tượng trong mỗi câu GRANT.
GRANT SELECT ON chi_nhanh      TO dt08_read;
GRANT SELECT ON vai_tro        TO dt08_read;
GRANT SELECT ON loai_tai_khoan TO dt08_read;
GRANT SELECT ON bieu_lai_suat  TO dt08_read;

GRANT SELECT ON chi_nhanh      TO dt08_app;
GRANT SELECT ON vai_tro        TO dt08_app;
GRANT SELECT ON loai_tai_khoan TO dt08_app;
GRANT SELECT ON bieu_lai_suat  TO dt08_app;
-- UC18: chỉ được sửa đúng các cột hạn mức và phí, không sửa mã loại hay số dư tối thiểu
GRANT UPDATE (han_muc_moi_gd, han_muc_ngay, phi_chuyen_tien) ON loai_tai_khoan TO dt08_app;
-- BR19: biểu lãi suất chỉ thêm dòng mới, không sửa, không xóa
GRANT INSERT ON bieu_lai_suat  TO dt08_app;
--rollback REVOKE SELECT ON chi_nhanh FROM dt08_read; REVOKE SELECT ON vai_tro FROM dt08_read; REVOKE SELECT ON loai_tai_khoan FROM dt08_read; REVOKE SELECT ON bieu_lai_suat FROM dt08_read; REVOKE SELECT ON chi_nhanh FROM dt08_app; REVOKE SELECT ON vai_tro FROM dt08_app; REVOKE SELECT, UPDATE ON loai_tai_khoan FROM dt08_app; REVOKE SELECT, INSERT ON bieu_lai_suat FROM dt08_app;
