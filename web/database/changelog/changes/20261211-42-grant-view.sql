--liquibase formatted sql

--changeset tv1:20261211-42-grant-view
--comment: Cấp SELECT trên 3 view cho vai trò R_DT08_DOC. DT08_APP, DT08_READ đọc view qua vai trò này.
GRANT SELECT ON v_sao_ke TO r_dt08_doc;
GRANT SELECT ON v_tai_khoan_cong_khai TO r_dt08_doc;
GRANT SELECT ON v_tong_hop_ngay TO r_dt08_doc;
--rollback REVOKE SELECT ON v_tong_hop_ngay FROM r_dt08_doc;
--rollback REVOKE SELECT ON v_tai_khoan_cong_khai FROM r_dt08_doc;
--rollback REVOKE SELECT ON v_sao_ke FROM r_dt08_doc;
