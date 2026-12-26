#!/bin/bash
# Kiem tra PKG_BAO_CAO.chot_so_cuoi_ngay (UC19, BR22). Package phai duoc cai truoc bang Liquibase.
# Chay tren may chu Oracle: bash kiem_tra_chot_so.sh
# Thu chot so ngay 01, 02, 03/12/2026 roi xoa ket qua thu, nen chay lai bao nhieu lan cung duoc.
# Da chot so that toi ngay 03/12 tro di thi script tu dung, khong xoa gi.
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
    SELECT COUNT(*) INTO l FROM all_tab_privs
     WHERE table_name = 'DBMS_LOCK' AND privilege = 'EXECUTE' AND grantee IN (USER, 'PUBLIC');
    IF l = 0 THEN
        RAISE_APPLICATION_ERROR(-20999, 'DT08_OWNER chua co quyen DBMS_LOCK, xem muc 11 trong database/server/README.md');
    END IF;
    SELECT COUNT(*) INTO l FROM lan_chot_so
     WHERE ngay > DATE '2026-12-03' OR (ngay = DATE '2026-12-03' AND trang_thai = 'HOAN_TAT');
    IF l > 0 THEN
        RAISE_APPLICATION_ERROR(-20999, 'Da chot so that tu ngay 03/12 tro di, khong chay thu nua');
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
  FROM user_source WHERE name = 'PKG_BAO_CAO' AND type = 'PACKAGE BODY' AND text LIKE UNISTR('%ch\01B0a ch\1ECDn ng\00E0y ch\1ED1t s\1ED5%');
SQL

# Don ket qua thu, luon chay khi script ket thuc, ke ca khi bi ngat giua chung
don_dep() {
  trap - EXIT
  wait
  chay <<'SQL'
SET FEEDBACK OFF
SET HEADING OFF
SET LINESIZE 200
DELETE FROM so_du_cuoi_ngay WHERE ngay <= DATE '2026-12-03';
DELETE FROM lan_chot_so WHERE ngay <= DATE '2026-12-03';
COMMIT;
BEGIN
    FOR r IN (SELECT trigger_name FROM user_triggers
               WHERE trigger_name IN ('TRG_THU_V2_GD', 'TRG_THU_V2_SD', 'TRG_THU_V2_LCS')) LOOP
        EXECUTE IMMEDIATE 'DROP TRIGGER ' || r.trigger_name;
    END LOOP;
END;
/
SELECT 'Da don dep: LAN_CHOT_SO ' || (SELECT COUNT(*) FROM lan_chot_so) || ' dong, SO_DU_CUOI_NGAY '
       || (SELECT COUNT(*) FROM so_du_cuoi_ngay) || ' dong, trigger ' || (SELECT COUNT(*) FROM user_triggers)
       || ', giao dich ' || (SELECT COUNT(*) FROM giao_dich) FROM dual;
SQL
}
trap don_dep EXIT

echo "=== PHAN 2: thu nghiep vu"
# Ba trigger tam de gay loi co chu y, chi co tac dung trong phien thu (CLIENT_INFO), xong thi xoa
chay <<'SQL'
SET FEEDBACK OFF
DELETE FROM so_du_cuoi_ngay WHERE ngay <= DATE '2026-12-03';
DELETE FROM lan_chot_so WHERE ngay <= DATE '2026-12-03';
COMMIT;
CREATE OR REPLACE TRIGGER trg_thu_v2_gd BEFORE INSERT ON giao_dich FOR EACH ROW
BEGIN
    IF SYS_CONTEXT('USERENV', 'CLIENT_INFO') = 'LOI_LAI' AND :NEW.loai_gd = 'TINH_LAI' THEN
        RAISE_APPLICATION_ERROR(-20990, 'loi thu o giai doan 1');
    END IF;
END;
/
CREATE OR REPLACE TRIGGER trg_thu_v2_sd BEFORE INSERT ON so_du_cuoi_ngay FOR EACH ROW
BEGIN
    IF SYS_CONTEXT('USERENV', 'CLIENT_INFO') = 'LOI_TK' || :NEW.tk_id THEN
        RAISE_APPLICATION_ERROR(-20990, 'loi thu o giai doan 2');
    END IF;
END;
/
CREATE OR REPLACE TRIGGER trg_thu_v2_lcs BEFORE UPDATE ON lan_chot_so FOR EACH ROW
BEGIN
    IF SYS_CONTEXT('USERENV', 'CLIENT_INFO') = 'LOI_LA' AND :NEW.giai_doan = 'CHOT_SO_DU' THEN
        RAISE_APPLICATION_ERROR(-20991, 'loi thu ngoai du kien');
    END IF;
END;
/
SQL
# Phien thu hai giu khoa EOD 15 giay (TC09)
chay >/dev/null 2>&1 <<'SQL' &
DECLARE
    l_khoa VARCHAR2(128);
    l INTEGER;
BEGIN
    DBMS_LOCK.ALLOCATE_UNIQUE(lockname => 'EOD', lockhandle => l_khoa);
    l := DBMS_LOCK.REQUEST(lockhandle => l_khoa, lockmode => DBMS_LOCK.X_MODE, timeout => 10, release_on_commit => FALSE);
    DBMS_SESSION.SLEEP(15);
    l := DBMS_LOCK.RELEASE(lockhandle => l_khoa);
END;
/
SQL
chay <<'SQL'
SET EXITCOMMIT OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
SET FEEDBACK OFF
SET LINESIZE 200
DECLARE
    c_d1 CONSTANT DATE := DATE '2026-12-01';
    c_d2 CONSTANT DATE := DATE '2026-12-02';
    c_d3 CONSTANT DATE := DATE '2026-12-03';
    l_qt NUMBER; l_gdv NUMBER; l_an NUMBER; l_hoa NUMBER; l_chi_lai NUMBER;
    l_n1 NUMBER; l_n2 NUMBER; l_gd0 NUMBER; l_con NUMBER;
    l_hom_nay DATE;
    l_khoa VARCHAR2(128);
    l_r INTEGER;
    l_ban BOOLEAN := FALSE;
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
    FUNCTION goi(p_ngay DATE, p_nd NUMBER) RETURN VARCHAR2 IS
        l1 NUMBER;
        l2 NUMBER;
    BEGIN
        pkg_bao_cao.chot_so_cuoi_ngay(p_ngay, p_nd, l1, l2);
        RETURN l1 || ',' || l2;
    EXCEPTION WHEN OTHERS THEN RETURN TO_CHAR(SQLCODE);
    END;
    -- Trang thai mot ngay trong LAN_CHOT_SO, kem cac tk_id bi loi
    FUNCTION tt(p_ngay DATE) RETURN VARCHAR2 IS
        l VARCHAR2(4000);
        l_loi VARCHAR2(4000);
    BEGIN
        SELECT trang_thai || ' ' || giai_doan || CASE WHEN ket_thuc IS NULL THEN ' chua xong' END
               || CASE WHEN nd_id <> l_qt THEN ' sai nguoi chay' END
               || CASE WHEN chi_tiet_loi IS NOT NULL THEN ' loi:' END
          INTO l FROM lan_chot_so WHERE ngay = p_ngay;
        SELECT LISTAGG(NVL(TO_CHAR(j.tk_id), 'chung'), ' ') WITHIN GROUP (ORDER BY j.tk_id) INTO l_loi
          FROM lan_chot_so s,
               JSON_TABLE(s.chi_tiet_loi, '$[*]' COLUMNS (tk_id NUMBER PATH '$.tk_id')) j
         WHERE s.ngay = p_ngay;
        RETURN l || l_loi;
    EXCEPTION WHEN NO_DATA_FOUND THEN RETURN 'khong co dong nao';
    END;
    FUNCTION so_tk_ton_tai(p_ngay DATE) RETURN NUMBER IS
        l NUMBER;
    BEGIN
        SELECT COUNT(*) INTO l FROM tai_khoan
         WHERE ngay_mo < CAST(p_ngay + 1 AS TIMESTAMP) AND (ngay_dong IS NULL OR ngay_dong >= CAST(p_ngay AS TIMESTAMP));
        RETURN l;
    END;
    FUNCTION so_ban_ghi(p_ngay DATE) RETURN NUMBER IS
        l NUMBER;
    BEGIN
        SELECT COUNT(*) INTO l FROM so_du_cuoi_ngay WHERE ngay = p_ngay;
        RETURN l;
    END;
    -- So ban ghi lech so cai, va tong so du cuoi ngay cua ca he thong
    FUNCTION lech(p_ngay DATE) RETURN VARCHAR2 IS
        l_lech NUMBER;
        l_cong NUMBER;
    BEGIN
        SELECT COUNT(CASE WHEN sd.so_du_cuoi <> NVL(sc.co, 0) - NVL(sc.no, 0) THEN 1 END), SUM(sd.so_du_cuoi)
          INTO l_lech, l_cong
          FROM so_du_cuoi_ngay sd
          LEFT JOIN (SELECT b.tk_id, SUM(DECODE(b.loai_but_toan, 'CO', b.so_tien)) AS co,
                            SUM(DECODE(b.loai_but_toan, 'NO', b.so_tien)) AS no
                       FROM but_toan b JOIN giao_dich g ON g.gd_id = b.gd_id
                      WHERE g.ngay_hach_toan < p_ngay + 1
                      GROUP BY b.tk_id) sc ON sc.tk_id = sd.tk_id
         WHERE sd.ngay = p_ngay;
        RETURN l_lech || ' lech, tong ' || l_cong;
    END;
    FUNCTION cuoi(p_tk NUMBER, p_ngay DATE) RETURN NUMBER IS
        l NUMBER;
    BEGIN
        SELECT so_du_cuoi INTO l FROM so_du_cuoi_ngay WHERE tk_id = p_tk AND ngay = p_ngay;
        RETURN l;
    EXCEPTION WHEN NO_DATA_FOUND THEN RETURN NULL;
    END;
    FUNCTION so_gd RETURN NUMBER IS
        l NUMBER;
    BEGIN
        SELECT COUNT(*) INTO l FROM giao_dich;
        RETURN l;
    END;
    -- Xin thu khoa EOD: 0 la khong ai giu, 1 la phien khac giu, 4 la chinh phien nay con giu
    FUNCTION thu_khoa(p_cho NUMBER) RETURN NUMBER IS
        l INTEGER;
        l_nha INTEGER;
    BEGIN
        l := DBMS_LOCK.REQUEST(lockhandle => l_khoa, lockmode => DBMS_LOCK.X_MODE, timeout => p_cho, release_on_commit => FALSE);
        IF l = 0 THEN
            l_nha := DBMS_LOCK.RELEASE(lockhandle => l_khoa);
        END IF;
        RETURN l;
    END;
BEGIN
    l_qt := nd('dung.pham'); l_gdv := nd('binh.tran');
    l_an := tk('2002000001'); l_hoa := tk('2002000002'); l_chi_lai := tk('9001000003');
    SELECT TRUNC(CAST(SYSTIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh' AS DATE)) INTO l_hom_nay FROM dual;
    l_n1 := so_tk_ton_tai(c_d1); l_n2 := so_tk_ton_tai(c_d2); l_gd0 := so_gd;
    DBMS_LOCK.ALLOCATE_UNIQUE(lockname => 'EOD', lockhandle => l_khoa);

    -- Quyen (BR27)
    kq('Q1 chua dat phien', goi(c_d1, l_qt), '-20022');
    pkg_auth.dat_phien(l_gdv);
    kq('Q2 giao dich vien goi', goi(c_d1, l_gdv), '-20022');
    pkg_auth.dat_phien(l_qt);
    kq('Q3 p_nguoi_id khac nguoi cua phien', goi(c_d1, l_gdv), '-20022');

    -- Phien khac dang giu khoa EOD (2a, TC09)
    FOR i IN 1 .. 12 LOOP
        l_ban := thu_khoa(0) = 1;
        EXIT WHEN l_ban;
        DBMS_SESSION.SLEEP(1);
    END LOOP;
    kq('K1 phien thu hai dang giu khoa', CASE WHEN l_ban THEN 'co' ELSE 'khong' END, 'co');
    IF l_ban THEN
        kq('K2 hai nguoi cung chot so: nguoi sau bi chan', goi(c_d1, l_qt), '-20020');
    END IF;
    l_r := thu_khoa(60);
    kq('K3 phien kia xong thi khoa duoc nha', l_r, '0');

    -- Dieu kien ngay (3b)
    kq('D1 ngay NULL', goi(NULL, l_qt), '-20020');
    kq('D2 hom nay chua ket thuc', goi(l_hom_nay, l_qt), '-20020');
    kq('D3 truoc ngay bat dau hoat dong', goi(c_d1 - 1, l_qt), '-20020');
    kq('D4 ngay 02/12 khi 01/12 chua chot', goi(c_d2, l_qt), '-20020');
    kq('D5 cac lan bi chan khong ghi LAN_CHOT_SO', tt(c_d1) || ', ' || tt(c_d2), 'khong co dong nao, khong co dong nao');
    kq('D6 bi chan roi van nha khoa', thu_khoa(0), '0');

    -- Loi ngoai du kien giua chung: bao lai loi, ghi CO_LOI, nha khoa
    DBMS_APPLICATION_INFO.SET_CLIENT_INFO('LOI_LA');
    kq('X1 loi ngoai du kien duoc bao len', goi(c_d1, l_qt), '-20991');
    kq('X2 ngay do thanh CO_LOI', tt(c_d1), 'CO_LOI TINH_LAI loi:chung');
    kq('X3 van nha khoa', thu_khoa(0), '0');

    -- Giai doan 2 co mot tai khoan loi, sau do chay lai (3c)
    DBMS_APPLICATION_INFO.SET_CLIENT_INFO('LOI_TK' || l_an);
    kq('C1 mot tai khoan loi, cac tai khoan khac van xong', goi(c_d1, l_qt), (l_n1 - 1) || ',1');
    kq('C2 ghi CO_LOI va dung tai khoan loi', tt(c_d1), 'CO_LOI CHOT_SO_DU loi:' || l_an);
    kq('C3 01/12 con loi thi chua duoc chot 02/12', goi(c_d2, l_qt), '-20020');
    DBMS_APPLICATION_INFO.SET_CLIENT_INFO(NULL);
    kq('C4 chay lai chi lam tai khoan con thieu', goi(c_d1, l_qt), '1,0');
    kq('C5 ngay 01/12 HOAN_TAT, het loi', tt(c_d1), 'HOAN_TAT CHOT_SO_DU');
    kq('C6 chot lai ngay da xong', goi(c_d1, l_qt), '-20012');
    kq('C7 ngay co gio phut van la ngay do', goi(c_d1 + 0.5, l_qt), '-20012');
    kq('C8 du moi tai khoan mot ban ghi', so_ban_ghi(c_d1), l_n1);
    kq('C9 khop so cai, tong bang 0 (TC11)', lech(c_d1), '0 lech, tong 0');
    kq('C10 so tiet kiem An cuoi 01/12', cuoi(l_an, c_d1), '10000822');
    kq('C11 CHI_LAI cuoi 01/12 da tinh ca lai vua ghi', cuoi(l_chi_lai, c_d1), '-822');

    -- Ngay 02/12, roi gia lap may chet giua giai doan 2 (3c, TC10)
    kq('T1 chot ngay 02/12', goi(c_d2, l_qt), l_n2 || ',0');
    UPDATE lan_chot_so SET trang_thai = 'DANG_CHAY', ket_thuc = NULL WHERE ngay = c_d2;
    DELETE FROM so_du_cuoi_ngay WHERE ngay = c_d2 AND tk_id IN (l_an, l_hoa, l_chi_lai);
    COMMIT;
    kq('T2 chay lai sau khi chet, chi lam 3 tai khoan thieu', goi(c_d2, l_qt), '3,0');
    kq('T3 ngay 02/12 HOAN_TAT', tt(c_d2), 'HOAN_TAT CHOT_SO_DU');
    kq('T4 du ban ghi', so_ban_ghi(c_d2), l_n2);
    kq('T5 khop so cai, tong bang 0', lech(c_d2), '0 lech, tong 0');
    kq('T6 An, Hoa, CHI_LAI cuoi 02/12', cuoi(l_an, c_d2) || ' ' || cuoi(l_hoa, c_d2) || ' ' || cuoi(l_chi_lai, c_d2),
       '10001644 20003014 -4658');

    -- Giai doan 1 loi thi dung, chua chot so du (buoc 5). Lai ngay 03/12 khong duoc ghi.
    SELECT COUNT(*) INTO l_con FROM tiet_kiem s JOIN tai_khoan t ON t.tk_id = s.tk_id
     WHERE t.ngay_mo < CAST(c_d3 + 1 AS TIMESTAMP) AND s.ngay_dao_han > c_d3
       AND NOT EXISTS (SELECT 1 FROM giao_dich g WHERE g.ma_tham_chieu = 'LAI-20261203-' || t.tk_id);
    IF l_con > 0 THEN
        DBMS_APPLICATION_INFO.SET_CLIENT_INFO('LOI_LAI');
        kq('G1 loi tinh lai ngay 03/12', goi(c_d3, l_qt), '0,' || l_con);
        kq('G2 dung o giai doan 1', SUBSTR(tt(c_d3), 1, 20), 'CO_LOI TINH_LAI loi:');
        kq('G3 chua chot so du tai khoan nao', so_ban_ghi(c_d3), '0');
        DBMS_APPLICATION_INFO.SET_CLIENT_INFO(NULL);
    END IF;

    kq('S1 khong them giao dich nao', so_gd, l_gd0);
    SELECT SUM(so_du) INTO l_con FROM tai_khoan;
    kq('S2 tong so du he thong', l_con, '0');
    kq('S3 khoa EOD da nha', thu_khoa(0), '0');
    pkg_auth.xoa_phien;
    ROLLBACK;
    DBMS_OUTPUT.PUT_LINE('KET QUA: ' || l_dung || '/' || l_tong || ' dung');
END;
/
ROLLBACK;
SQL
