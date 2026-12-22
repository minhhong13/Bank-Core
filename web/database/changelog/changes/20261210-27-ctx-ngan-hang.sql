--liquibase formatted sql

--changeset tv1:20261210-27-ctx-ngan-hang
--comment: Application context CTX_NGAN_HANG, chỉ thủ tục trong PKG_AUTH đặt được giá trị (BR27).
-- Nhờ vậy tài khoản ứng dụng không tự gán vai trò cho mình được: DBMS_SESSION.SET_CONTEXT gọi từ ngoài PKG_AUTH bị từ chối.
-- USING không ghi schema nên trỏ tới PKG_AUTH của tài khoản đang chạy Liquibase. PKG_AUTH chưa cần có lúc tạo context.
-- Cần quyền CREATE ANY CONTEXT và DROP ANY CONTEXT, đã cấp cho DT08_OWNER trong server/init/01_users.sh.
CREATE OR REPLACE CONTEXT ctx_ngan_hang USING pkg_auth;
--rollback DROP CONTEXT ctx_ngan_hang;
