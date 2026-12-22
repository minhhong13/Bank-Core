--liquibase formatted sql

--changeset tv1:20261211-37-vai-tro-csdl
--comment: 3 vai trò CSDL theo 3 loại quyền ở mục 3.5: đọc bảng, ghi bảng danh mục, gọi package.
-- R_DT08_DOC: SELECT trên 17 bảng. Gán cho DT08_READ (TV2) và DT08_APP (backend) ở changeset 38.
-- R_DT08_GHI_DANH_MUC: ghi thẳng các bảng danh mục, hồ sơ mà mục 3.5 cho phép. Chỉ gán cho DT08_APP.
-- R_DT08_GOI_PACKAGE: EXECUTE trên 4 package, mọi thao tác ghi sổ cái đi qua đây. Chỉ gán cho DT08_APP.
-- Cần quyền CREATE ROLE của DT08_OWNER (server/init/01_users.sh). Người tạo vai trò được gán và xóa nó.
CREATE ROLE r_dt08_doc;
CREATE ROLE r_dt08_ghi_danh_muc;
CREATE ROLE r_dt08_goi_package;
GRANT SELECT ON chi_nhanh TO r_dt08_doc;
GRANT SELECT ON vai_tro TO r_dt08_doc;
GRANT SELECT ON loai_tai_khoan TO r_dt08_doc;
GRANT SELECT ON bieu_lai_suat TO r_dt08_doc;
GRANT SELECT ON khach_hang TO r_dt08_doc;
GRANT SELECT ON nhan_vien TO r_dt08_doc;
GRANT SELECT ON nguoi_dung TO r_dt08_doc;
GRANT SELECT ON lich_su_dang_nhap TO r_dt08_doc;
GRANT SELECT ON tai_khoan TO r_dt08_doc;
GRANT SELECT ON tiet_kiem TO r_dt08_doc;
GRANT SELECT ON giao_dich TO r_dt08_doc;
GRANT SELECT ON but_toan TO r_dt08_doc;
GRANT SELECT ON phong_toa TO r_dt08_doc;
GRANT SELECT ON so_du_cuoi_ngay TO r_dt08_doc;
GRANT SELECT ON lan_chot_so TO r_dt08_doc;
GRANT SELECT ON yeu_cau TO r_dt08_doc;
GRANT SELECT ON nhat_ky_kiem_toan TO r_dt08_doc;
GRANT UPDATE (han_muc_moi_gd, han_muc_ngay, phi_chuyen_tien) ON loai_tai_khoan TO r_dt08_ghi_danh_muc;
GRANT INSERT ON bieu_lai_suat TO r_dt08_ghi_danh_muc;
GRANT INSERT, UPDATE ON khach_hang TO r_dt08_ghi_danh_muc;
GRANT INSERT, UPDATE (trang_thai) ON nhan_vien TO r_dt08_ghi_danh_muc;
GRANT INSERT ON nguoi_dung TO r_dt08_ghi_danh_muc;
GRANT EXECUTE ON pkg_auth TO r_dt08_goi_package;
GRANT EXECUTE ON pkg_tai_khoan TO r_dt08_goi_package;
GRANT EXECUTE ON pkg_giao_dich TO r_dt08_goi_package;
GRANT EXECUTE ON pkg_bao_cao TO r_dt08_goi_package;
--rollback DROP ROLE r_dt08_goi_package;
--rollback DROP ROLE r_dt08_ghi_danh_muc;
--rollback DROP ROLE r_dt08_doc;
