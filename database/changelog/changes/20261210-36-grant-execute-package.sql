--liquibase formatted sql

--changeset tv1:20261210-36-grant-execute-package
--comment: Cấp EXECUTE trên 4 package cho DT08_APP (mục 3.5). Dừng lại nếu package chưa biên dịch sạch.
--preconditions onFail:HALT onError:HALT
--precondition-sql-check expectedResult:8 SELECT COUNT(*) FROM user_objects WHERE object_name IN ('PKG_AUTH', 'PKG_TAI_KHOAN', 'PKG_GIAO_DICH', 'PKG_BAO_CAO') AND object_type IN ('PACKAGE', 'PACKAGE BODY') AND status = 'VALID'
-- Điều kiện trước: đủ 8 đối tượng PACKAGE và PACKAGE BODY ở trạng thái VALID. Oracle vẫn tạo package khi có lỗi
-- biên dịch mà Liquibase không thấy lỗi, nên kiểm tra ở đây để update dừng lại thay vì cấp quyền trên package hỏng.
-- DT08_READ (TV2) chỉ đọc bảng, không được gọi package.
GRANT EXECUTE ON pkg_auth      TO dt08_app;
GRANT EXECUTE ON pkg_tai_khoan TO dt08_app;
GRANT EXECUTE ON pkg_giao_dich TO dt08_app;
GRANT EXECUTE ON pkg_bao_cao   TO dt08_app;
--rollback REVOKE EXECUTE ON pkg_bao_cao FROM dt08_app;
--rollback REVOKE EXECUTE ON pkg_giao_dich FROM dt08_app;
--rollback REVOKE EXECUTE ON pkg_tai_khoan FROM dt08_app;
--rollback REVOKE EXECUTE ON pkg_auth FROM dt08_app;
