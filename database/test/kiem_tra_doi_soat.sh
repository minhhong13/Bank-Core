#!/bin/bash
# Kiem tra PKG_BAO_CAO.doi_soat va tong_so_du_he_thong (UC15). Package phai duoc cai truoc bang Liquibase.
# Chay tren may chu Oracle: bash kiem_tra_doi_soat.sh
# Moi loi co y deu duoc ROLLBACK, khong luu gi vao du lieu, nen chay lai bao nhieu lan cung duoc.
cd /opt/dt08-db || exit 1
set -a; source .env; set +a
chay() {
  docker exec -i -e NLS_LANG=AMERICAN_AMERICA.AL32UTF8 dt08-oracle sqlplus -s -l "dt08_owner/$DT08_DEV_OWNER_PASSWORD@//localhost:1521/DT08DEV"
}

echo "=== PHAN 0: kiem tra dieu kien"
chay <<'SQL'
SET DEFINE OFF
SET SQLBLANKLINES ON
SET FEEDBACK OFF
WHENEVER SQLERROR EXIT FAILURE
DECLARE
    l NUMBER;
BEGIN
    IF SYS_CONTEXT('USERENV', 'CON_NAME') <> 'DT08DEV' THEN
        RAISE_APPLICATION_ERROR(-20999, 'Khong o DT08DEV, dung lai');
    END IF;
    SELECT COUNT(*) INTO l FROM user_source
     WHERE name = 'PKG_GIAO_DICH' AND type = 'PACKAGE BODY' AND text LIKE '%PROCEDURE ghi_lai(%';
    IF l = 0 THEN
        RAISE_APPLICATION_ERROR(-20999, 'PKG_GIAO_DICH chua co tinh_lai ban that');
    END IF;
END;
/
SQL
if [ $? -ne 0 ]; then echo "DUNG LAI: xem dong loi o tren"; exit 1; fi

echo "=== PHAN 1: bien dich tren DT08DEV"
chay <<'SQL'
SET FEEDBACK OFF
SET HEADING OFF
SET LINESIZE 200
SELECT object_name || ' ' || object_type || ' ' || status FROM user_objects WHERE object_name = 'PKG_BAO_CAO' ORDER BY object_type;
SELECT 'loi: ' || name || ' dong ' || line || ': ' || SUBSTR(text, 1, 150) FROM user_errors WHERE ROWNUM <= 15 ORDER BY name, sequence;
SELECT 'so loi bien dich: ' || COUNT(*) FROM user_errors;
SELECT 'chu Viet trong package: ' || CASE WHEN COUNT(*) > 0 THEN 'dung' ELSE 'HONG' END
  FROM user_source WHERE name = 'PKG_BAO_CAO' AND type = 'PACKAGE BODY' AND text LIKE UNISTR('%l\1EC7ch s\1ED5 c\00E1i%');
SQL

echo "=== PHAN 2: thu nghiep vu"
chay <<'SQL'
SET EXITCOMMIT OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
SET FEEDBACK OFF
SET LINESIZE 250
DECLARE
    c_d2 CONSTANT DATE := DATE '2026-12-02';
    l_qt NUMBER; l_gdv NUMBER; l_kt NUMBER;
    l_an NUMBER; l_hoa NUMBER; l_trang NUMBER; l_an_tk NUMBER; l_quy NUMBER; l_phi NUMBER; l_chi_lai NUMBER; l_von NUMBER;
    l_hs NUMBER; l_cn1 NUMBER; l_cn2 NUMBER;
    l_n NUMBER; l_m NUMBER; l_x NUMBER; l_gd0 NUMBER; l_nk0 NUMBER;
    l_s VARCHAR2(4000);
    l_ngay DATE; l_gt_dung NUMBER; l_gt_ghi NUMBER;
    l_hom_nay DATE;
    l_ma PLS_INTEGER := 0;
    l_dung PLS_INTEGER := 0;
    l_tong PLS_INTEGER := 0;
    PROCEDURE kq(p_ten VARCHAR2, p_thuc VARCHAR2, p_mong VARCHAR2) IS
    BEGIN
        l_tong := l_tong + 1;
        IF p_thuc = p_mong OR (p_thuc IS NULL AND p_mong IS NULL) THEN
            l_dung := l_dung + 1;
            DBMS_OUTPUT.PUT_LINE(RPAD(p_ten, 62) || 'ok');
        ELSE
            DBMS_OUTPUT.PUT_LINE(RPAD(p_ten, 62) || 'SAI: ' || NVL(p_thuc, 'NULL') || ' (mong ' || NVL(p_mong, 'NULL') || ')');
        END IF;
    END;
    FUNCTION nd(p_ten VARCHAR2) RETURN NUMBER IS
        l NUMBER;
    BEGIN
        SELECT nd_id INTO l FROM nguoi_dung WHERE ten_dang_nhap = p_ten;
        RETURN l;
    END;
    FUNCTION tk(p_so VARCHAR2) RETURN NUMBER IS
        l NUMBER;
    BEGIN
        SELECT tk_id INTO l FROM tai_khoan WHERE so_tai_khoan = p_so;
        RETURN l;
    END;
    FUNCTION cn(p_ma VARCHAR2) RETURN NUMBER IS
        l NUMBER;
    BEGIN
        SELECT cn_id INTO l FROM chi_nhanh WHERE ma_chi_nhanh = p_ma;
        RETURN l;
    END;
    -- Goi doi soat, tra danh sach "ma kiem tra:id"; rong la CAN. p_in thi in ca mo ta.
    FUNCTION doi(p_cn NUMBER, p_in BOOLEAN DEFAULT FALSE) RETURN VARCHAR2 IS
        rc SYS_REFCURSOR;
        l_ds VARCHAR2(4000);
        l_dem PLS_INTEGER := 0;
        l_ma_kt VARCHAR2(1);
        l_gd NUMBER; l_tk NUMBER; l_cn NUMBER;
        l_mo_ta VARCHAR2(200);
    BEGIN
        pkg_bao_cao.doi_soat(p_cn, rc);
        LOOP
            FETCH rc INTO l_ma_kt, l_gd, l_tk, l_cn, l_ngay, l_gt_dung, l_gt_ghi, l_mo_ta;
            EXIT WHEN rc%NOTFOUND;
            l_dem := l_dem + 1;
            IF l_dem <= 20 THEN
                l_ds := l_ds || CASE WHEN l_dem > 1 THEN ' ' END || l_ma_kt || ':' || NVL(TO_CHAR(NVL(l_gd, NVL(l_tk, l_cn))), '-');
                IF p_in THEN
                    DBMS_OUTPUT.PUT_LINE('   ' || l_ma_kt || ' gd=' || l_gd || ' tk=' || l_tk || ' cn=' || l_cn || ' | ' || l_mo_ta);
                END IF;
            END IF;
        END LOOP;
        CLOSE rc;
        RETURN l_ds;
    EXCEPTION WHEN OTHERS THEN RETURN TO_CHAR(SQLCODE);
    END;
    FUNCTION tong RETURN VARCHAR2 IS
    BEGIN
        RETURN TO_CHAR(pkg_bao_cao.tong_so_du_he_thong);
    EXCEPTION WHEN OTHERS THEN RETURN TO_CHAR(SQLCODE);
    END;
    FUNCTION chot(p_ngay DATE, p_nd NUMBER) RETURN VARCHAR2 IS
        l1 NUMBER;
        l2 NUMBER;
    BEGIN
        pkg_bao_cao.chot_so_cuoi_ngay(p_ngay, p_nd, l1, l2);
        RETURN l1 || ',' || l2;
    EXCEPTION WHEN OTHERS THEN RETURN TO_CHAR(SQLCODE);
    END;
    FUNCTION ma RETURN VARCHAR2 IS
    BEGIN
        l_ma := l_ma + 1;
        RETURN 'THU-VIEC3-' || l_ma;
    END;
    PROCEDURE cong(p_tk NUMBER, p_loai VARCHAR2, p_tien NUMBER, o_sau OUT NUMBER) IS
    BEGIN
        UPDATE tai_khoan SET so_du = so_du + CASE p_loai WHEN 'CO' THEN p_tien ELSE -p_tien END WHERE tk_id = p_tk
        RETURNING so_du INTO o_sau;
    END;
    -- Chen thang mot giao dich hai but toan, khong qua package (TC20). p_lech lam sai so_du_sau cua dong 1.
    FUNCTION chen(p_loai VARCHAR2, p_tien NUMBER, p_no NUMBER, p_co NUMBER, p_tien_dong NUMBER DEFAULT NULL,
                  p_goc NUMBER DEFAULT NULL, p_lech NUMBER DEFAULT 0) RETURN NUMBER IS
        l_id NUMBER;
        l_1 NUMBER;
        l_2 NUMBER;
        l_t NUMBER := NVL(p_tien_dong, p_tien);
        l_mtc VARCHAR2(36) := ma;
    BEGIN
        INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, gd_goc_id, nd_id, ngay_hach_toan)
        VALUES (l_mtc, p_loai, p_tien, p_goc, l_qt, l_hom_nay) RETURNING gd_id INTO l_id;
        cong(p_no, 'NO', l_t, l_1);
        cong(p_co, 'CO', l_t, l_2);
        INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
        SELECT l_id, 1, p_no, 'NO', l_t, l_1 + p_lech FROM dual UNION ALL
        SELECT l_id, 2, p_co, 'CO', l_t, l_2 FROM dual;
        RETURN l_id;
    END;
    FUNCTION dong(p_bang VARCHAR2) RETURN NUMBER IS
        l NUMBER;
    BEGIN
        EXECUTE IMMEDIATE 'SELECT COUNT(*) FROM ' || p_bang INTO l;
        RETURN l;
    END;
BEGIN
    l_qt := nd('dung.pham'); l_gdv := nd('binh.tran'); l_kt := nd('cuong.le');
    l_an := tk('1002000001'); l_hoa := tk('1002000002'); l_trang := tk('1003000001'); l_an_tk := tk('2002000001');
    l_quy := tk('9002000001'); l_phi := tk('9001000002'); l_chi_lai := tk('9001000003'); l_von := tk('9001000004');
    l_hs := cn('HSO01'); l_cn1 := cn('CN001'); l_cn2 := cn('CN002');
    SELECT TRUNC(CAST(SYSTIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh' AS DATE)) INTO l_hom_nay FROM dual;
    l_gd0 := dong('giao_dich'); l_nk0 := dong('nhat_ky_kiem_toan');

    -- Quyen: chi kiem toan vien (BR27)
    kq('Q1 chua dat phien', doi(NULL) || ' ' || tong, '-20022 -20022');
    pkg_auth.dat_phien(l_gdv);
    kq('Q2 giao dich vien', doi(NULL) || ' ' || tong, '-20022 -20022');
    pkg_auth.dat_phien(l_qt);
    kq('Q3 quan tri', doi(NULL) || ' ' || tong, '-20022 -20022');
    -- Chot so (viec 2) van kiem tra dung quyen va ngay
    kq('Q4 chot so: ngay NULL, sai nguoi', chot(NULL, l_qt) || ' ' || chot(NULL, l_gdv), '-20020 -20022');
    pkg_auth.dat_phien(l_kt);
    kq('Q5 kiem toan vien khong duoc chot so', chot(NULL, l_kt), '-20022');

    -- Du lieu dang co phai CAN
    l_s := doi(NULL, TRUE);
    kq('C1 toan he thong CAN (co ca lai ghi lui ngay, TC13)', l_s, NULL);
    kq('C2 hoi so, CN001, CN002 deu CAN (TC17)', doi(l_hs) || doi(l_cn1) || doi(l_cn2), NULL);
    kq('C3 tong so du toan he thong', tong, '0');
    kq('C4 ma chi nhanh khong co thi bao, khong tra CAN', doi(999), 'g:999');
    ROLLBACK;
    SET TRANSACTION READ ONLY;
    kq('C5 chay duoc trong giao dich chi doc (BR25)', doi(NULL) || tong, '0');
    ROLLBACK;

    -- Nghiep vu that qua package: van phai CAN
    UPDATE loai_tai_khoan SET phi_chuyen_tien = 1000 WHERE ma_loai = 'THANH_TOAN';
    pkg_auth.dat_phien(l_gdv);
    pkg_giao_dich.chuyen_tien('1002000001', '1003000001', 50000, 'thu', ma, l_gdv, l_n, l_x);
    pkg_auth.dat_phien(l_kt);
    kq('T1 chuyen tien co phi, khac chi nhanh', doi(NULL) || doi(l_hs) || doi(l_cn1) || doi(l_cn2) || tong, '0');
    pkg_auth.dat_phien(l_gdv);
    pkg_giao_dich.chuyen_tien('1002000001', '1002000002', 40000, 'thu', ma, l_gdv, l_n, l_x);
    pkg_giao_dich.hoan_tac(l_n, 'thu', ma, l_gdv, l_m);
    pkg_giao_dich.nap_tien(l_an, 70000, 'thu', ma, l_gdv, l_n, l_x);
    pkg_giao_dich.rut_tien(l_hoa, 60000, 'thu', ma, l_gdv, l_n, l_x);
    pkg_auth.dat_phien(l_kt);
    kq('T2 hoan tac giao dich co phi, nap, rut', doi(NULL) || tong, '0');
    pkg_auth.dat_phien(l_gdv);
    pkg_tai_khoan.phong_toa(l_an, 'thu', l_gdv);
    pkg_auth.dat_phien(l_kt);
    kq('T3 phong toa qua package', doi(NULL), NULL);
    DELETE FROM so_du_cuoi_ngay WHERE ngay = c_d2;
    INSERT INTO so_du_cuoi_ngay (tk_id, ngay, so_du_cuoi) VALUES (l_an_tk, c_d2, 10001644);
    INSERT INTO so_du_cuoi_ngay (tk_id, ngay, so_du_cuoi) VALUES (l_chi_lai, c_d2, -4658);
    kq('T4 so du cuoi ngay dung', doi(NULL), NULL);
    ROLLBACK;

    -- (a), (b): giao dich chen thang, khong qua package
    INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, nd_id, ngay_hach_toan)
    VALUES ('THU-VIEC3-A', 'NAP_TIEN', 5000, l_qt, l_hom_nay) RETURNING gd_id INTO l_n;
    kq('A1 giao dich khong co but toan', doi(NULL), 'a:' || l_n || ' b:' || l_n);
    ROLLBACK;
    l_n := chen('CHUYEN_TIEN', 5000, l_an, l_phi);
    kq('B1 can No Co nhung sai cau truc (TC20)', doi(NULL), 'b:' || l_n);
    kq('B2 luc do tong so du van bang 0', tong, '0');
    ROLLBACK;
    l_n := chen('NAP_TIEN', 5000, l_von, l_an);
    kq('B3 nap tien khong qua quy tien mat', doi(NULL), 'b:' || l_n);
    ROLLBACK;
    l_n := chen('TINH_LAI', 5000, l_quy, l_an_tk);
    kq('B4 tra lai khong tu CHI_LAI', doi(NULL), 'b:' || l_n);
    ROLLBACK;
    l_n := chen('CHUYEN_TIEN', 5000, l_an, l_trang, 6000);
    kq('B5 but toan khac so tien cua giao dich', doi(NULL), 'b:' || l_n);
    kq('B6 hai chi nhanh lien quan deu thay, hoi so khong', doi(l_cn1) || ' ' || doi(l_cn2) || ' ' || doi(l_hs),
       'b:' || l_n || ' b:' || l_n || ' ');
    ROLLBACK;
    l_n := chen('CHUYEN_TIEN', 5000, l_an, l_trang);
    l_m := chen('HOAN_TAC', 5000, l_trang, l_hoa, NULL, l_n);
    UPDATE giao_dich SET trang_thai = 'DA_HOAN_TAC' WHERE gd_id = l_n;
    kq('B7 hoan tac tra tien nham nguoi', doi(NULL), 'b:' || l_m);
    ROLLBACK;
    l_n := chen('CHUYEN_TIEN', 5000, l_an, l_trang);
    UPDATE giao_dich SET trang_thai = 'DA_HOAN_TAC' WHERE gd_id = l_n;
    kq('B8 danh dau hoan tac ma khong co giao dich dao', doi(NULL), 'b:' || l_n);
    ROLLBACK;

    -- (c) so du
    UPDATE tai_khoan SET so_du = so_du + 7 WHERE tk_id = l_an;
    kq('S1 so du bi sua tay', doi(NULL), 'c:' || l_an);
    kq('S2 bao dung so tien lech', l_gt_ghi - l_gt_dung, '7');
    kq('S3 tong so du khac 0', tong, '7');
    kq('S4 chi nhanh khac khong bi bao', doi(l_cn2), NULL);
    ROLLBACK;
    l_n := chen('RUT_TIEN', 5000, l_an, l_quy, NULL, NULL, 9);
    l_s := doi(NULL);
    kq('S5 so_du_sau ghi sai', l_s || ' ' || (l_gt_ghi - l_gt_dung), 'c:' || l_an || ' 9');
    ROLLBACK;

    -- (d) phong toa, (e) so du cuoi ngay, (f) tiet kiem, (g) tai khoan noi bo
    UPDATE tai_khoan SET trang_thai = 'PHONG_TOA' WHERE tk_id = l_an;
    kq('D1 trang thai PHONG_TOA ma khong co ban ghi', doi(NULL), 'd:' || l_an);
    ROLLBACK;
    INSERT INTO phong_toa (tk_id, ly_do, nd_id) VALUES (l_an, 'thu', l_gdv);
    kq('D2 co ban ghi ma trang thai khong doi', doi(NULL), 'd:' || l_an);
    ROLLBACK;
    DELETE FROM so_du_cuoi_ngay WHERE ngay = c_d2;
    INSERT INTO so_du_cuoi_ngay (tk_id, ngay, so_du_cuoi) VALUES (l_an_tk, c_d2, 10001645);
    l_s := doi(NULL);
    kq('E1 so du cuoi ngay sai 1 dong', l_s || ' ' || TO_CHAR(l_ngay, 'DD/MM') || ' ' || l_gt_dung || ' ' || l_gt_ghi,
       'e:' || l_an_tk || ' 02/12 10001644 10001645');
    ROLLBACK;
    DELETE FROM tiet_kiem WHERE tk_id = l_an_tk;
    kq('F1 so tiet kiem thieu ban ghi TIET_KIEM', doi(NULL), 'f:' || l_an_tk);
    ROLLBACK;
    INSERT INTO tiet_kiem (tk_id, bls_id, ngay_dao_han) SELECT l_an, MIN(bls_id), DATE '2027-01-01' FROM bieu_lai_suat;
    kq('F2 tai khoan thanh toan lai co ban ghi TIET_KIEM', doi(NULL), 'f:' || l_an);
    ROLLBACK;
    UPDATE tai_khoan SET cn_id = l_cn1 WHERE tk_id = l_phi;
    kq('G1 THU_PHI nam nham chi nhanh', doi(NULL), 'g:' || l_hs || ' g:' || l_cn1);
    ROLLBACK;

    kq('Z1 thu xong du lieu van CAN', doi(NULL) || tong, '0');
    kq('Z2 khong them dong nao', dong('giao_dich') - l_gd0 + dong('nhat_ky_kiem_toan') - l_nk0, '0');
    pkg_auth.xoa_phien;
    ROLLBACK;
    DBMS_OUTPUT.PUT_LINE('KET QUA: ' || l_dung || '/' || l_tong || ' dung');
END;
/
ROLLBACK;
SQL
