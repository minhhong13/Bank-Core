#!/bin/bash
# Tai hien deadlock bang hai phien roi cho thay cach sua (muc 1.3 bao cao, BR08, TC01).
# Chay tren may chu Oracle: bash kich_ban_deadlock.sh
# Kich ban 1 chi khoa dong roi ROLLBACK, khong doi du lieu.
# Kich ban 2 chuyen tien that: 50 lan A sang B va 50 lan B sang A, moi lan 10.000 dong, so du cuoi cung khong doi.
cd /opt/dt08-db || exit 1
set -a; source .env; set +a
chay() {
  docker exec -i -e NLS_LANG=AMERICAN_AMERICA.AL32UTF8 dt08-oracle sqlplus -s -l "dt08_owner/$DT08_DEV_OWNER_PASSWORD@//localhost:1521/DT08DEV"
}
LO=$(date +%s)
TAM=$(mktemp -d)
trap 'rm -rf "$TAM"' EXIT

echo "=== PHAN 0: kiem tra"
chay <<'SQL'
SET FEEDBACK OFF
SET HEADING OFF
SET LINESIZE 200
WHENEVER SQLERROR EXIT FAILURE
DECLARE
    l NUMBER;
BEGIN
    IF SYS_CONTEXT('USERENV', 'CON_NAME') <> 'DT08DEV' THEN
        RAISE_APPLICATION_ERROR(-20999, 'Khong o DT08DEV, dung lai');
    END IF;
    SELECT COUNT(*) INTO l FROM tai_khoan WHERE so_tai_khoan LIKE '10025%' AND trang_thai = 'HOAT_DONG';
    IF l < 2 THEN
        RAISE_APPLICATION_ERROR(-20999, 'Chua nap du lieu lon, chay explain/nap_va_do.sh truoc');
    END IF;
END;
/
SELECT 'Tai khoan ' || CASE ROWNUM WHEN 1 THEN 'A' ELSE 'B' END || ': ' || so_tai_khoan || ', tk_id ' || tk_id || ', so du ' || so_du
  FROM (SELECT tk_id, so_tai_khoan, so_du FROM tai_khoan WHERE so_tai_khoan LIKE '10025%' AND trang_thai = 'HOAT_DONG' ORDER BY tk_id)
 WHERE ROWNUM <= 2;
SQL
if [ $? -ne 0 ]; then echo "DUNG LAI: gui dong loi o tren"; exit 1; fi

# Phien 1 chuyen A sang B, phien 2 chuyen B sang A
phien() {
  sed -e "s/@@MINH@@/$1/g" -e "s/@@BAN@@/$2/g" -e "s/@@LO@@/$LO/g" <<'SQL' | chay
SET FEEDBACK OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 200
DECLARE
    TYPE t_so IS TABLE OF NUMBER INDEX BY PLS_INTEGER;
    TYPE t_chu IS TABLE OF VARCHAR2(128) INDEX BY PLS_INTEGER;
    c_minh CONSTANT PLS_INTEGER := @@MINH@@;
    c_ban CONSTANT PLS_INTEGER := @@BAN@@;
    e_deadlock EXCEPTION;
    PRAGMA EXCEPTION_INIT(e_deadlock, -60);
    l_tk t_so;
    l_so_tk t_chu;
    l_co_minh t_chu;
    l_co_ban t_chu;
    l_gdv NUMBER;
    l_gd NUMBER;
    l_so_du NUMBER;
    l_xong PLS_INTEGER := 0;
    l_loi PLS_INTEGER := 0;
    PROCEDURE ghi(p VARCHAR2) IS
    BEGIN
        DBMS_OUTPUT.PUT_LINE(TO_CHAR(SYSTIMESTAMP, 'HH24:MI:SS.FF2') || '  [Phien ' || c_minh || '] ' || p);
    END;
    FUNCTION ten(p PLS_INTEGER) RETURN VARCHAR2 IS
    BEGIN
        RETURN CASE p WHEN 1 THEN 'A' ELSE 'B' END;
    END;
    -- Hai phien doi nhau o tung buoc bang khoa DBMS_LOCK, de lan nao cung ra dung kich ban
    PROCEDURE cho_ban(p_buoc PLS_INTEGER) IS
        l INTEGER;
        l_bo_qua INTEGER;
    BEGIN
        l := DBMS_LOCK.REQUEST(lockhandle => l_co_minh(p_buoc), lockmode => DBMS_LOCK.X_MODE, timeout => 30, release_on_commit => FALSE);
        FOR i IN 1 .. 300 LOOP
            l := DBMS_LOCK.REQUEST(lockhandle => l_co_ban(p_buoc), lockmode => DBMS_LOCK.X_MODE, timeout => 0, release_on_commit => FALSE);
            IF l = 1 THEN
                RETURN;
            END IF;
            l_bo_qua := DBMS_LOCK.RELEASE(lockhandle => l_co_ban(p_buoc));
            DBMS_SESSION.SLEEP(0.1);
        END LOOP;
        RAISE_APPLICATION_ERROR(-20998, 'Phien kia khong chay');
    END;
    PROCEDURE khoa(p_tk_id NUMBER) IS
        l NUMBER;
    BEGIN
        SELECT tk_id INTO l FROM tai_khoan WHERE tk_id = p_tk_id FOR UPDATE;
    END;
BEGIN
    FOR r IN (SELECT ROWNUM AS stt, tk_id, so_tai_khoan
                FROM (SELECT tk_id, so_tai_khoan FROM tai_khoan
                       WHERE so_tai_khoan LIKE '10025%' AND trang_thai = 'HOAT_DONG' ORDER BY tk_id)
               WHERE ROWNUM <= 2) LOOP
        l_tk(r.stt) := r.tk_id;
        l_so_tk(r.stt) := r.so_tai_khoan;
    END LOOP;
    SELECT nd_id INTO l_gdv FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';
    FOR i IN 1 .. 2 LOOP
        DBMS_LOCK.ALLOCATE_UNIQUE(lockname => 'THU_V5_' || c_minh || '_' || i, lockhandle => l_co_minh(i));
        DBMS_LOCK.ALLOCATE_UNIQUE(lockname => 'THU_V5_' || c_ban || '_' || i, lockhandle => l_co_ban(i));
    END LOOP;

    -- Kich ban 1, cach lam SAI: khoa tai khoan nguon truoc, tai khoan nhan sau
    khoa(l_tk(c_minh));
    ghi('KB1 chuyen ' || ten(c_minh) || ' sang ' || ten(c_ban) || ': da khoa ' || ten(c_minh));
    cho_ban(1);
    ghi('KB1 xin khoa ' || ten(c_ban) || ', nhung phien kia dang giu');
    BEGIN
        khoa(l_tk(c_ban));
        ghi('KB1 khoa duoc ' || ten(c_ban) || ', di tiep binh thuong');
        ROLLBACK;
    EXCEPTION
        WHEN e_deadlock THEN
            ghi('KB1 LOI ' || SUBSTR(SQLERRM, 1, 60));
            ROLLBACK;
            ghi('KB1 da ROLLBACK, doi 1 giay roi thu lai tu dau (BR08)');
            DBMS_SESSION.SLEEP(1);
            khoa(l_tk(c_minh));
            khoa(l_tk(c_ban));
            ghi('KB1 thu lai thanh cong');
            ROLLBACK;
    END;

    -- Kich ban 2, cach lam DUNG: package luon khoa theo tk_id tang dan
    pkg_auth.dat_phien(l_gdv);
    cho_ban(2);
    ghi('KB2 bat dau 50 lan chuyen ' || ten(c_minh) || ' sang ' || ten(c_ban) || ' bang PKG_GIAO_DICH.chuyen_tien');
    FOR i IN 1 .. 50 LOOP
        BEGIN
            pkg_giao_dich.chuyen_tien(l_so_tk(c_minh), l_so_tk(c_ban), 10000, 'Thu hai phien chuyen cheo',
                                      'V5-@@LO@@-' || c_minh || '-' || i, l_gdv, l_gd, l_so_du);
            DBMS_SESSION.SLEEP(0.02);
            COMMIT;
            l_xong := l_xong + 1;
        EXCEPTION
            WHEN e_deadlock THEN
                ROLLBACK;
                l_loi := l_loi + 1;
        END;
    END LOOP;
    ghi('KB2 xong ' || l_xong || ' lan, bi deadlock ' || l_loi || ' lan');
    pkg_auth.xoa_phien;
END;
/
SQL
}

echo "=== PHAN 1: hai phien chay cung luc, cho khoang 20 giay"
phien 1 2 > "$TAM/1" 2>&1 &
phien 2 1 > "$TAM/2" 2>&1
wait
cat "$TAM/1" "$TAM/2" | grep -v '^[[:space:]]*$' | sort

echo "=== PHAN 2: kiem tra"
dem() { cat "$TAM/1" "$TAM/2" | grep -c "$1"; }
sed -e "s/@@LOI@@/$(dem 'KB1 LOI ORA-00060')/" -e "s/@@TIEP@@/$(dem 'KB1 khoa duoc')/" -e "s/@@LAI@@/$(dem 'KB1 thu lai thanh cong')/" \
    -e "s/@@SACH@@/$(dem 'KB2 xong 50 lan, bi deadlock 0 lan')/" -e "s/@@LO@@/$LO/g" <<'SQL' | chay
SET FEEDBACK OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 200
DECLARE
    l_dung PLS_INTEGER := 0;
    l_tong PLS_INTEGER := 0;
    l NUMBER;
    l_kt NUMBER;
    l_so_dong PLS_INTEGER := 0;
    rc SYS_REFCURSOR;
    l_ma VARCHAR2(1); l_gd NUMBER; l_tk NUMBER; l_cn NUMBER; l_ngay DATE; l_gt_dung NUMBER; l_gt_ghi NUMBER; l_mo_ta VARCHAR2(200);
    PROCEDURE kq(p_ten VARCHAR2, p_thuc VARCHAR2, p_mong VARCHAR2) IS
    BEGIN
        l_tong := l_tong + 1;
        IF p_thuc = p_mong THEN
            l_dung := l_dung + 1;
            DBMS_OUTPUT.PUT_LINE(RPAD(p_ten, 62) || 'ok');
        ELSE
            DBMS_OUTPUT.PUT_LINE(RPAD(p_ten, 62) || 'SAI: ' || NVL(p_thuc, 'NULL') || ' (mong ' || p_mong || ')');
        END IF;
    END;
BEGIN
    kq('D1 khoa nguoc thu tu: dung mot phien bi ORA-00060', '@@LOI@@', '1');
    kq('D2 phien con lai di tiep binh thuong', '@@TIEP@@', '1');
    kq('D3 phien bi loi ROLLBACK roi thu lai thi xong', '@@LAI@@', '1');
    kq('T1 qua package: hai phien deu xong 50 lan, 0 deadlock (TC01)', '@@SACH@@', '2');
    SELECT COUNT(*) INTO l FROM giao_dich WHERE ma_tham_chieu LIKE 'V5-@@LO@@-%';
    kq('T2 du 100 giao dich trong so', l, '100');
    SELECT NVL(SUM(ABS(x)), 0) INTO l
      FROM (SELECT SUM(CASE bt.loai_but_toan WHEN 'CO' THEN bt.so_tien ELSE -bt.so_tien END) AS x
              FROM giao_dich gd JOIN but_toan bt ON bt.gd_id = gd.gd_id
             WHERE gd.ma_tham_chieu LIKE 'V5-@@LO@@-%' GROUP BY bt.tk_id);
    kq('T3 so du A va B khong doi sau 100 lan', l, '0');
    SELECT nd_id INTO l_kt FROM nguoi_dung WHERE ten_dang_nhap = 'cuong.le';
    pkg_auth.dat_phien(l_kt);
    pkg_bao_cao.doi_soat(NULL, rc);
    LOOP
        FETCH rc INTO l_ma, l_gd, l_tk, l_cn, l_ngay, l_gt_dung, l_gt_ghi, l_mo_ta;
        EXIT WHEN rc%NOTFOUND;
        l_so_dong := l_so_dong + 1;
    END LOOP;
    CLOSE rc;
    kq('T4 doi soat toan he thong khong lech dong nao', l_so_dong, '0');
    kq('T5 tong so du he thong', pkg_bao_cao.tong_so_du_he_thong, '0');
    pkg_auth.xoa_phien;
    DBMS_OUTPUT.PUT_LINE('KET QUA: ' || l_dung || '/' || l_tong || ' dung');
END;
/
SQL
