--liquibase formatted sql

--changeset tv1:20261210-20-grant-bang-nghiep-vu
--comment: Cấp quyền trên 13 bảng mới theo mục 3.5 báo cáo. DT08_READ (TV2) chỉ đọc. DT08_APP (backend) đọc mọi bảng.
-- DT08_APP chỉ ghi trực tiếp KHACH_HANG, trạng thái NHAN_VIEN và thêm NGUOI_DUNG.
-- Bảng sổ cái và vận hành chỉ ghi qua package, quyền EXECUTE cấp khi có package.
GRANT SELECT ON khach_hang        TO dt08_read;
GRANT SELECT ON nhan_vien         TO dt08_read;
GRANT SELECT ON nguoi_dung        TO dt08_read;
GRANT SELECT ON lich_su_dang_nhap TO dt08_read;
GRANT SELECT ON tai_khoan         TO dt08_read;
GRANT SELECT ON tiet_kiem         TO dt08_read;
GRANT SELECT ON giao_dich         TO dt08_read;
GRANT SELECT ON but_toan          TO dt08_read;
GRANT SELECT ON phong_toa         TO dt08_read;
GRANT SELECT ON so_du_cuoi_ngay   TO dt08_read;
GRANT SELECT ON lan_chot_so       TO dt08_read;
GRANT SELECT ON yeu_cau           TO dt08_read;
GRANT SELECT ON nhat_ky_kiem_toan TO dt08_read;

GRANT SELECT ON khach_hang        TO dt08_app;
GRANT SELECT ON nhan_vien         TO dt08_app;
GRANT SELECT ON nguoi_dung        TO dt08_app;
GRANT SELECT ON lich_su_dang_nhap TO dt08_app;
GRANT SELECT ON tai_khoan         TO dt08_app;
GRANT SELECT ON tiet_kiem         TO dt08_app;
GRANT SELECT ON giao_dich         TO dt08_app;
GRANT SELECT ON but_toan          TO dt08_app;
GRANT SELECT ON phong_toa         TO dt08_app;
GRANT SELECT ON so_du_cuoi_ngay   TO dt08_app;
GRANT SELECT ON lan_chot_so       TO dt08_app;
GRANT SELECT ON yeu_cau           TO dt08_app;
GRANT SELECT ON nhat_ky_kiem_toan TO dt08_app;
-- UC06: tạo và cập nhật hồ sơ khách hàng
GRANT INSERT, UPDATE ON khach_hang TO dt08_app;
-- UC17: thêm nhân viên, sau đó chỉ được đổi trạng thái
GRANT INSERT ON nhan_vien TO dt08_app;
GRANT UPDATE (trang_thai) ON nhan_vien TO dt08_app;
-- UC06, UC17: chỉ tạo người dùng. Khóa, đổi vai trò, đổi mật khẩu đi qua PKG_AUTH để luôn tăng phien_ban_token (BR26)
GRANT INSERT ON nguoi_dung TO dt08_app;
--rollback REVOKE SELECT ON khach_hang FROM dt08_read;
--rollback REVOKE SELECT ON nhan_vien FROM dt08_read;
--rollback REVOKE SELECT ON nguoi_dung FROM dt08_read;
--rollback REVOKE SELECT ON lich_su_dang_nhap FROM dt08_read;
--rollback REVOKE SELECT ON tai_khoan FROM dt08_read;
--rollback REVOKE SELECT ON tiet_kiem FROM dt08_read;
--rollback REVOKE SELECT ON giao_dich FROM dt08_read;
--rollback REVOKE SELECT ON but_toan FROM dt08_read;
--rollback REVOKE SELECT ON phong_toa FROM dt08_read;
--rollback REVOKE SELECT ON so_du_cuoi_ngay FROM dt08_read;
--rollback REVOKE SELECT ON lan_chot_so FROM dt08_read;
--rollback REVOKE SELECT ON yeu_cau FROM dt08_read;
--rollback REVOKE SELECT ON nhat_ky_kiem_toan FROM dt08_read;
--rollback REVOKE SELECT, INSERT, UPDATE ON khach_hang FROM dt08_app;
--rollback REVOKE SELECT, INSERT, UPDATE ON nhan_vien FROM dt08_app;
--rollback REVOKE SELECT, INSERT ON nguoi_dung FROM dt08_app;
--rollback REVOKE SELECT ON lich_su_dang_nhap FROM dt08_app;
--rollback REVOKE SELECT ON tai_khoan FROM dt08_app;
--rollback REVOKE SELECT ON tiet_kiem FROM dt08_app;
--rollback REVOKE SELECT ON giao_dich FROM dt08_app;
--rollback REVOKE SELECT ON but_toan FROM dt08_app;
--rollback REVOKE SELECT ON phong_toa FROM dt08_app;
--rollback REVOKE SELECT ON so_du_cuoi_ngay FROM dt08_app;
--rollback REVOKE SELECT ON lan_chot_so FROM dt08_app;
--rollback REVOKE SELECT ON yeu_cau FROM dt08_app;
--rollback REVOKE SELECT ON nhat_ky_kiem_toan FROM dt08_app;
