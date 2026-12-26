#!/bin/bash
# Kiem thu tinh huong bien va dong thoi TC02 den TC20, cung cac rang buoc cua bang.
# Chay tren may chu Oracle: bash kiem_tra_tinh_huong_bien.sh       (TC01 nam o kich_ban_deadlock.sh)
# Phan mot phien deu ROLLBACK. Phan hai phien phai COMMIT that nen moi lan chay de lai: 2 tai khoan thu cua khach
# "Khách Kiểm Thử", vai giao dich cua chung va mot giao dich nap 10.000 dong ngay 02/12. So sach van can.
# Ket qua chot so thu cua ngay 01/12 va 02/12 duoc xoa khi xong.
cd /opt/dt08-db || exit 1
set -a; source .env; set +a
chay() {
  docker exec -i -e NLS_LANG=AMERICAN_AMERICA.AL32UTF8 dt08-oracle sqlplus -s -l "dt08_owner/$DT08_DEV_OWNER_PASSWORD@//localhost:1521/DT08DEV"
}
LO=$(date +%s)
TAM=$(mktemp -d)
DUNG=0
SAI=0
kq() {
  if [ "$2" = "$3" ]; then DUNG=$((DUNG + 1)); printf '%-66s%s\n' "$1" ok
  else SAI=$((SAI + 1)); printf '%-66s%s\n' "$1" "SAI: ${2:-trong} (mong $3)"; fi
}
# Chay mot cau SELECT tra ve mot gia tri
hoi() {
  printf 'SET HEADING OFF\nSET FEEDBACK OFF\nSET PAGESIZE 0\nSET LINESIZE 300\n%s;\n' "$1" | chay | tr -d '\r' | sed 's/^[[:space:]]*//; s/[[:space:]]*$//' | grep -v '^$' | head -1
}

echo "=== PHAN 0: kiem tra va mo tai khoan thu"
sed "s/@@LO@@/$LO/g" <<'SQL' | chay > "$TAM/dau"
SET FEEDBACK OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 300
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
DECLARE
    l NUMBER;
    l_kh NUMBER;
    l_nd NUMBER;
    l_gdv NUMBER;
    l_ltk NUMBER;
    l_t NUMBER; l_t2 NUMBER;
    l_so1 VARCHAR2(20); l_so2 VARCHAR2(20);
BEGIN
    IF SYS_CONTEXT('USERENV', 'CON_NAME') <> 'DT08DEV' THEN
        RAISE_APPLICATION_ERROR(-20999, 'Khong o DT08DEV, dung lai');
    END IF;
    SELECT COUNT(*) INTO l FROM user_source WHERE name = 'PKG_BAO_CAO' AND type = 'PACKAGE BODY' AND text LIKE '%gd_tong AS (%';
    IF l = 0 THEN
        RAISE_APPLICATION_ERROR(-20999, 'PKG_BAO_CAO chua co doi_soat ban that');
    END IF;
    SELECT COUNT(*) INTO l FROM tai_khoan WHERE so_tai_khoan LIKE '10025%' AND trang_thai = 'PHONG_TOA';
    IF l = 0 THEN
        RAISE_APPLICATION_ERROR(-20999, 'Chua nap du lieu lon, chay explain/nap_va_do.sh truoc');
    END IF;
    SELECT COUNT(*) INTO l FROM lan_chot_so WHERE trang_thai = 'HOAN_TAT' OR ngay > DATE '2026-12-02';
    IF l > 0 THEN
        RAISE_APPLICATION_ERROR(-20999, 'Da co ngay chot so that, khong chay thu nua');
    END IF;

    SELECT nd_id INTO l_gdv FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';
    SELECT ltk_id INTO l_ltk FROM loai_tai_khoan WHERE ma_loai = 'THANH_TOAN';
    SELECT MAX(kh_id) INTO l_kh FROM khach_hang WHERE so_cccd = '999000000001';
    IF l_kh IS NULL THEN
        INSERT INTO khach_hang (ho_ten, ngay_sinh, so_cccd, so_dien_thoai, cn_id)
        SELECT 'Khách Kiểm Thử', DATE '2000-01-01', '999000000001', '0999000001', cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001';
        SELECT kh_id INTO l_kh FROM khach_hang WHERE so_cccd = '999000000001';
    END IF;
    SELECT MAX(nd_id) INTO l_nd FROM nguoi_dung WHERE ten_dang_nhap = 'khach.kiemthu';
    IF l_nd IS NULL THEN
        INSERT INTO nguoi_dung (ten_dang_nhap, mat_khau_hash, vt_id, kh_id)
        SELECT 'khach.kiemthu', mat_khau_hash, vt_id, l_kh FROM nguoi_dung WHERE ten_dang_nhap = 'an.nguyen';
    END IF;
    UPDATE nguoi_dung SET so_lan_sai = 0, khoa_den = NULL, trang_thai = 'HOAT_DONG' WHERE ten_dang_nhap = 'khach.kiemthu';
    pkg_auth.dat_phien(l_gdv);
    pkg_tai_khoan.mo_tai_khoan(l_kh, l_ltk, NULL, 2000000, 'V6-@@LO@@-T1', l_gdv, l_t, l_so1);
    pkg_tai_khoan.mo_tai_khoan(l_kh, l_ltk, NULL, 100000, 'V6-@@LO@@-T2', l_gdv, l_t2, l_so2);
    pkg_auth.xoa_phien;
    COMMIT;
    DBMS_OUTPUT.PUT_LINE('TK ' || l_t || ' ' || l_so1 || ' ' || l_t2 || ' ' || l_so2);
END;
/
SQL
read -r _ T SO_T T2 SO_T2 < <(tr -d '\r' < "$TAM/dau" | grep '^TK ')
if [ -z "$SO_T2" ]; then cat "$TAM/dau"; echo "DUNG LAI: gui dong loi o tren"; rm -rf "$TAM"; exit 1; fi
echo "Tai khoan thu: $SO_T va $SO_T2"

don_dep() {
  trap - EXIT
  wait
  chay <<'SQL'
SET FEEDBACK OFF
SET HEADING OFF
SET LINESIZE 200
DELETE FROM so_du_cuoi_ngay WHERE ngay <= DATE '2026-12-02';
DELETE FROM lan_chot_so WHERE ngay <= DATE '2026-12-02';
COMMIT;
SELECT 'Da don dep: LAN_CHOT_SO ' || (SELECT COUNT(*) FROM lan_chot_so) || ' dong, SO_DU_CUOI_NGAY ' || (SELECT COUNT(*) FROM so_du_cuoi_ngay) || ' dong' FROM dual;
SQL
  rm -rf "$TAM"
}
trap don_dep EXIT

echo "=== PHAN 1: tinh huong mot phien va rang buoc (deu ROLLBACK)"
sed -e "s/@@LO@@/$LO/g" -e "s/@@T@@/$T/g" -e "s/@@T2@@/$T2/g" -e "s/@@SO_T@@/$SO_T/g" -e "s/@@SO_T2@@/$SO_T2/g" <<'SQL' | chay | tr -d '\r' | grep -v '^[[:space:]]*$' | tee "$TAM/mot"
SET FEEDBACK OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 200
DECLARE
    c_t CONSTANT NUMBER := @@T@@;
    c_t2 CONSTANT NUMBER := @@T2@@;
    l_gdv NUMBER; l_qt NUMBER; l_kt NUMBER; l_nd NUMBER;
    l_kh NUMBER; l_ltk NUMBER; l_ltk_tk NUMBER; l_ltk_nb NUMBER; l_cn1 NUMBER; l_quy NUMBER; l_phi NUMBER;
    l_gd NUMBER; l_x NUMBER; l_y NUMBER; l_z NUMBER;
    l_so VARCHAR2(20); l_so2 VARCHAR2(20);
    l_a VARCHAR2(100); l_b VARCHAR2(100);
    l_token NUMBER;
    l_hash VARCHAR2(255);
    l_hom_nay DATE;
    l_dem PLS_INTEGER := 0;
    PROCEDURE kq(p_ten VARCHAR2, p_thuc VARCHAR2, p_mong VARCHAR2) IS
    BEGIN
        DBMS_OUTPUT.PUT_LINE(RPAD(p_ten, 66) || CASE WHEN p_thuc = p_mong THEN 'ok'
            ELSE 'SAI: ' || NVL(p_thuc, 'NULL') || ' (mong ' || p_mong || ')' END);
        ROLLBACK;
    END;
    FUNCTION nd(p_ten VARCHAR2) RETURN NUMBER IS
        l NUMBER;
    BEGIN
        SELECT nd_id INTO l FROM nguoi_dung WHERE ten_dang_nhap = p_ten;
        RETURN l;
    END;
    FUNCTION ma RETURN VARCHAR2 IS
    BEGIN
        l_dem := l_dem + 1;
        RETURN 'V6-@@LO@@-M' || l_dem;
    END;
    FUNCTION nap(p_tien NUMBER, p_ma VARCHAR2) RETURN VARCHAR2 IS
        l1 NUMBER;
        l2 NUMBER;
    BEGIN
        pkg_giao_dich.nap_tien(c_t, p_tien, 'thu', p_ma, l_gdv, l1, l2);
        RETURN TO_CHAR(l1);
    EXCEPTION WHEN OTHERS THEN RETURN TO_CHAR(SQLCODE);
    END;
    FUNCTION hoan(p_gd NUMBER) RETURN VARCHAR2 IS
        l1 NUMBER;
    BEGIN
        pkg_giao_dich.hoan_tac(p_gd, 'thu', ma, l_gdv, l1);
        RETURN 'ok';
    EXCEPTION WHEN OTHERS THEN RETURN TO_CHAR(SQLCODE);
    END;
    FUNCTION loi(p_sql VARCHAR2) RETURN VARCHAR2 IS
    BEGIN
        EXECUTE IMMEDIATE p_sql;
        RETURN 'khong bi chan';
    EXCEPTION WHEN OTHERS THEN RETURN TO_CHAR(SQLCODE);
    END;
BEGIN
    l_gdv := nd('binh.tran'); l_qt := nd('dung.pham'); l_kt := nd('cuong.le'); l_nd := nd('khach.kiemthu');
    SELECT kh_id INTO l_kh FROM khach_hang WHERE so_cccd = '999000000001';
    SELECT ltk_id INTO l_ltk FROM loai_tai_khoan WHERE ma_loai = 'THANH_TOAN';
    SELECT ltk_id INTO l_ltk_tk FROM loai_tai_khoan WHERE ma_loai = 'TIET_KIEM';
    SELECT ltk_id INTO l_ltk_nb FROM loai_tai_khoan WHERE ma_loai = 'NOI_BO';
    SELECT cn_id INTO l_cn1 FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001';
    SELECT tk_id INTO l_quy FROM tai_khoan WHERE so_tai_khoan = '9002000001';
    SELECT tk_id INTO l_phi FROM tai_khoan WHERE so_tai_khoan = '9001000002';
    SELECT TRUNC(CAST(SYSTIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh' AS DATE)) INTO l_hom_nay FROM dual;

    pkg_auth.dat_phien(l_gdv);
    l_a := nap(10000, 'V6-@@LO@@-TC4');
    l_b := nap(10000, 'V6-@@LO@@-TC4');
    kq('TC04 gui lai cung ma, cung noi dung: tra ket qua cu', CASE WHEN l_a = l_b AND TO_NUMBER(l_a) > 0 THEN 'giong' ELSE l_a || ' ' || l_b END, 'giong');
    l_a := nap(10000, 'V6-@@LO@@-TC4');
    kq('TC04 cung ma nhung khac so tien', nap(20000, 'V6-@@LO@@-TC4'), '-20015');

    SELECT COUNT(*) INTO l_x FROM tai_khoan WHERE kh_id = l_kh;
    pkg_tai_khoan.mo_tai_khoan(l_kh, l_ltk, NULL, NULL, 'V6-@@LO@@-TC5', l_gdv, l_y, l_so);
    pkg_tai_khoan.mo_tai_khoan(l_kh, l_ltk, NULL, NULL, 'V6-@@LO@@-TC5', l_gdv, l_z, l_so2);
    SELECT COUNT(*) - l_x INTO l_x FROM tai_khoan WHERE kh_id = l_kh;
    kq('TC05 gui yeu cau mo tai khoan hai lan: chi mo mot', l_x || CASE WHEN l_y = l_z AND l_so = l_so2 THEN ' giong' ELSE ' khac' END, '1 giong');

    pkg_giao_dich.chuyen_tien('@@SO_T@@', '@@SO_T2@@', 10000, 'thu', ma, l_gdv, l_gd, l_x);
    pkg_tai_khoan.dong_tai_khoan(c_t2, NULL, ma, l_gdv, l_x);
    kq('TC06 hoan tac khi tai khoan nhan da dong', hoan(l_gd), '-20017');

    l_a := nap(10000, ma);
    UPDATE tai_khoan SET so_du = -5000 WHERE tk_id = l_quy;
    kq('TC07 hoan tac nap tien khi quy khong du', hoan(TO_NUMBER(l_a)), '-20016');

    INSERT INTO tai_khoan (so_tai_khoan, kh_id, ltk_id, cn_id, ngay_mo)
    VALUES ('2002999999', l_kh, l_ltk_tk, l_cn1, TIMESTAMP '2026-12-01 08:00:00') RETURNING tk_id INTO l_x;
    INSERT INTO tiet_kiem (tk_id, bls_id, ngay_dao_han) SELECT l_x, MIN(bls_id), l_hom_nay FROM bieu_lai_suat;
    BEGIN
        pkg_tai_khoan.dong_tai_khoan(l_x, NULL, ma, l_gdv, l_y);
        l_a := 'khong bi chan';
    EXCEPTION WHEN OTHERS THEN l_a := TO_CHAR(SQLCODE);
    END;
    kq('TC08 tat toan khi ngay truoc dao han chua chot so', l_a, '-20021');

    SELECT phien_ban_token, mat_khau_hash INTO l_token, l_hash FROM nguoi_dung WHERE nd_id = l_nd;
    pkg_auth.dat_phien(l_nd);
    pkg_auth.doi_mat_khau(l_nd, l_hash, l_x);
    kq('TC16 doi mat khau: phien ban token tang 1', l_x - l_token, '1');
    pkg_auth.dat_phien(l_qt);
    pkg_auth.dat_trang_thai(l_nd, 'KHOA');
    SELECT phien_ban_token INTO l_x FROM nguoi_dung WHERE nd_id = l_nd;
    kq('TC16 khoa nguoi dung: phien ban token tang 1', l_x - l_token, '1');

    pkg_auth.dat_phien(l_gdv);
    kq('TC18 nap 1000,5 dong', nap(1000.5, ma), '-20007');
    BEGIN
        pkg_giao_dich.chuyen_tien('@@SO_T@@', '@@SO_T2@@', 1000.5, 'thu', ma, l_gdv, l_gd, l_x);
        l_a := 'khong bi chan';
    EXCEPTION WHEN OTHERS THEN l_a := TO_CHAR(SQLCODE);
    END;
    kq('TC18 chuyen 1000,5 dong', l_a, '-20007');
    BEGIN
        pkg_giao_dich.tinh_lai(DATE '2026-12-01', l_gdv, l_x, l_y);
        l_a := 'khong bi chan';
    EXCEPTION WHEN OTHERS THEN l_a := TO_CHAR(SQLCODE);
    END;
    kq('TC19 giao dich vien goi tinh_lai', l_a, '-20022');
    BEGIN
        pkg_giao_dich.cap_quy(l_cn1, 1000000, ma, l_gdv, l_x);
        l_a := 'khong bi chan';
    EXCEPTION WHEN OTHERS THEN l_a := TO_CHAR(SQLCODE);
    END;
    kq('TC19 giao dich vien goi cap_quy', l_a, '-20022');

    -- TC20: can No Co nhung ghi thang vao THU_PHI, khong co khach nhan
    UPDATE tai_khoan SET so_du = so_du - 5000 WHERE tk_id = c_t RETURNING so_du INTO l_x;
    UPDATE tai_khoan SET so_du = so_du + 5000 WHERE tk_id = l_phi RETURNING so_du INTO l_y;
    INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, nd_id, ngay_hach_toan)
    VALUES ('V6-@@LO@@-TC20', 'CHUYEN_TIEN', 5000, l_gdv, l_hom_nay) RETURNING gd_id INTO l_gd;
    INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
    SELECT l_gd, 1, c_t, 'NO', 5000, l_x FROM dual UNION ALL
    SELECT l_gd, 2, l_phi, 'CO', 5000, l_y FROM dual;
    pkg_auth.dat_phien(l_kt);
    DECLARE
        rc SYS_REFCURSOR;
        l_ma VARCHAR2(1); l_1 NUMBER; l_2 NUMBER; l_3 NUMBER; l_4 DATE; l_5 NUMBER; l_6 NUMBER; l_7 VARCHAR2(200);
    BEGIN
        l_a := '';
        pkg_bao_cao.doi_soat(NULL, rc);
        LOOP
            FETCH rc INTO l_ma, l_1, l_2, l_3, l_4, l_5, l_6, l_7;
            EXIT WHEN rc%NOTFOUND OR LENGTH(l_a) > 60;
            l_a := l_a || l_ma || l_1 || ' ';
        END LOOP;
        CLOSE rc;
    END;
    kq('TC20 giao dich sai cau truc bi doi soat phat hien', l_a, 'b' || l_gd || ' ');

    kq('RB01 so du khach am', loi('UPDATE tai_khoan SET so_du = -1 WHERE tk_id = ' || c_t), '-2290');
    kq('RB02 hai khach trung CCCD', loi('INSERT INTO khach_hang (ho_ten, ngay_sinh, so_cccd, cn_id) VALUES (''Thu'', DATE ''2000-01-01'', ''999000000001'', ' || l_cn1 || ')'), '-1');
    kq('RB03 khach thuoc chi nhanh khong ton tai', loi('INSERT INTO khach_hang (ho_ten, ngay_sinh, so_cccd, cn_id) VALUES (''Thu'', DATE ''2000-01-01'', ''999000000002'', 999999)'), '-2291');
    kq('RB04 sua but toan da ghi', loi('UPDATE but_toan SET so_tien = so_tien + 1 WHERE tk_id = ' || c_t), '-20024');
    kq('RB05 xoa but toan da ghi', loi('DELETE FROM but_toan WHERE tk_id = ' || c_t), '-20024');
    INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, nd_id, ngay_hach_toan)
    VALUES ('V6-@@LO@@-RB6', 'NAP_TIEN', 5000, l_gdv, l_hom_nay) RETURNING gd_id INTO l_gd;
    kq('RB06 giao dich chi co mot but toan', loi('INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau) VALUES (' || l_gd || ', 1, ' || c_t || ', ''CO'', 5000, 5000)'), '-20024');
    kq('RB07 chi nhanh co hai quy tien mat', loi('INSERT INTO tai_khoan (so_tai_khoan, muc_dich_noi_bo, ltk_id, cn_id) VALUES (''9002999999'', ''QUY_TIEN_MAT'', ' || l_ltk_nb || ', ' || l_cn1 || ')'), '-1');
    INSERT INTO phong_toa (tk_id, ly_do, nd_id) VALUES (c_t, 'thu', l_gdv);
    kq('RB08 hai phong toa dang mo tren mot tai khoan', loi('INSERT INTO phong_toa (tk_id, ly_do, nd_id) VALUES (' || c_t || ', ''thu'', ' || l_gdv || ')'), '-1');
    kq('RB09 dong tai khoan khi con so du', loi('UPDATE tai_khoan SET trang_thai = ''DONG'', ngay_dong = SYSTIMESTAMP WHERE tk_id = ' || c_t), '-2290');
    kq('RB10 khach hang mang vai tro quan tri', loi('UPDATE nguoi_dung SET vt_id = (SELECT vt_id FROM vai_tro WHERE ma_vai_tro = ''QUAN_TRI'') WHERE nd_id = ' || l_nd), '-20023');
    pkg_auth.xoa_phien;
END;
/
SQL
DUNG=$((DUNG + $(grep -c ' ok$' "$TAM/mot")))
SAI=$((SAI + $(grep -c 'SAI: ' "$TAM/mot")))

# Mot phien trong kich ban dong thoi: phien <ma> <so phien> <so phien kia> <file chua phan than>
phien() {
  { sed -e "s/@@TC@@/$1/g" -e "s/@@MINH@@/$2/g" -e "s/@@BAN@@/$3/g" -e "s/@@LO@@/$LO/g" -e "s/@@T@@/$T/g" -e "s/@@SO_T@@/$SO_T/g" -e "s/@@SO_T2@@/$SO_T2/g" <<'SQL'
SET FEEDBACK OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 200
DECLARE
    c_t CONSTANT NUMBER := @@T@@;
    c_d1 CONSTANT DATE := DATE '2026-12-01';
    c_d2 CONSTANT DATE := DATE '2026-12-02';
    l_co_minh VARCHAR2(128);
    l_co_ban VARCHAR2(128);
    l_gdv NUMBER;
    l_qt NUMBER;
    l_1 NUMBER; l_2 NUMBER; l_3 NUMBER; l_4 NUMBER;
    l_kq VARCHAR2(200);
    PROCEDURE ghi(p VARCHAR2) IS
    BEGIN
        DBMS_OUTPUT.PUT_LINE(TO_CHAR(SYSTIMESTAMP, 'HH24:MI:SS.FF2') || '  [@@TC@@ phien @@MINH@@] ' || p);
    END;
    PROCEDURE ket_qua(p VARCHAR2) IS
    BEGIN
        DBMS_OUTPUT.PUT_LINE('KQ ' || p);
    END;
    -- Doi phien kia den cung cho: moi phien giu mot khoa DBMS_LOCK cua rieng minh lam co
    PROCEDURE cho_ban IS
        l INTEGER;
        l_bo_qua INTEGER;
    BEGIN
        l := DBMS_LOCK.REQUEST(lockhandle => l_co_minh, lockmode => DBMS_LOCK.X_MODE, timeout => 30, release_on_commit => FALSE);
        FOR i IN 1 .. 300 LOOP
            l := DBMS_LOCK.REQUEST(lockhandle => l_co_ban, lockmode => DBMS_LOCK.X_MODE, timeout => 0, release_on_commit => FALSE);
            IF l = 1 THEN
                RETURN;
            END IF;
            l_bo_qua := DBMS_LOCK.RELEASE(lockhandle => l_co_ban);
            DBMS_SESSION.SLEEP(0.1);
        END LOOP;
        RAISE_APPLICATION_ERROR(-20998, 'Phien kia khong chay');
    END;
    -- Giu khoa dong cho den khi phien kia bi ngat
    PROCEDURE giu_den_khi_ban_chet IS
        l INTEGER;
    BEGIN
        l := DBMS_LOCK.REQUEST(lockhandle => l_co_ban, lockmode => DBMS_LOCK.X_MODE, timeout => 180, release_on_commit => FALSE);
        ghi(CASE WHEN l = 0 THEN 'phien kia da bi ngat' ELSE 'cho qua lau' END);
    END;
    FUNCTION rut(p_tien NUMBER) RETURN VARCHAR2 IS
    BEGIN
        pkg_giao_dich.rut_tien(c_t, p_tien, 'thu', 'V6-@@LO@@-@@TC@@-@@MINH@@', l_gdv, l_1, l_2);
        RETURN 'ok';
    EXCEPTION WHEN OTHERS THEN RETURN TO_CHAR(SQLCODE);
    END;
    FUNCTION chuyen(p_tien NUMBER, p_ma VARCHAR2) RETURN VARCHAR2 IS
    BEGIN
        pkg_giao_dich.chuyen_tien('@@SO_T@@', '@@SO_T2@@', p_tien, 'thu', p_ma, l_gdv, l_1, l_2);
        RETURN 'ok';
    EXCEPTION WHEN OTHERS THEN RETURN TO_CHAR(SQLCODE);
    END;
    FUNCTION nap(p_tien NUMBER, p_ma VARCHAR2) RETURN VARCHAR2 IS
    BEGIN
        pkg_giao_dich.nap_tien(c_t, p_tien, 'thu', p_ma, l_gdv, l_1, l_2);
        RETURN TO_CHAR(l_1);
    EXCEPTION WHEN OTHERS THEN RETURN TO_CHAR(SQLCODE);
    END;
    FUNCTION chot(p_ngay DATE) RETURN VARCHAR2 IS
    BEGIN
        pkg_auth.dat_phien(l_qt);
        pkg_bao_cao.chot_so_cuoi_ngay(p_ngay, l_qt, l_1, l_2);
        RETURN l_1 || ',' || l_2;
    EXCEPTION WHEN OTHERS THEN RETURN TO_CHAR(SQLCODE);
    END;
    FUNCTION dang_nhap(p_ket_qua VARCHAR2) RETURN NUMBER IS
        l NUMBER;
    BEGIN
        pkg_auth.ghi_nhan_dang_nhap('khach.kiemthu', p_ket_qua, '127.0.0.1', 'WEB', l);
        RETURN l;
    END;
BEGIN
    SELECT nd_id INTO l_gdv FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';
    SELECT nd_id INTO l_qt FROM nguoi_dung WHERE ten_dang_nhap = 'dung.pham';
    DBMS_LOCK.ALLOCATE_UNIQUE(lockname => 'THU_V6_@@TC@@_@@MINH@@', lockhandle => l_co_minh);
    DBMS_LOCK.ALLOCATE_UNIQUE(lockname => 'THU_V6_@@TC@@_@@BAN@@', lockhandle => l_co_ban);
    DBMS_APPLICATION_INFO.SET_MODULE('THU_@@TC@@_@@MINH@@', NULL);
    pkg_auth.dat_phien(l_gdv);
SQL
    sed "s/@@LO@@/$LO/g" "$4"
    # Xong viec van giu co them 0,5 giay: phien kia 0,1 giay moi nhin mot lan, thoat ngay thi no khong kip thay
    printf '    DBMS_SESSION.SLEEP(0.5);\nEND;\n/\n'
  } | chay | tr -d '\r'
}
# Hai phien chay cung luc, than phien 1 o $TAM/a, than phien 2 o $TAM/b
hai_phien() {
  phien "$1" 1 2 "$TAM/a" > "$TAM/$1.1" 2>&1 &
  phien "$1" 2 1 "$TAM/b" > "$TAM/$1.2" 2>&1
  wait
  in_dong "$1"
}
in_dong() { cat "$TAM/$1".? | grep -E '^[0-9]{2}:|ORA-|PLS-|SP2-' | sort; }
lay() { sed -n 's/^KQ //p' "$TAM/$1.$2" | head -1; }
# Ngat phien dang bi chan, giong may chu mat dien giua chung
ngat() {
  sed "s/@@MODULE@@/$1/g" <<'SQL' | docker exec -i dt08-oracle sqlplus -s / as sysdba | grep -v '^[[:space:]]*$'
SET FEEDBACK OFF
ALTER SESSION SET CONTAINER = DT08DEV;
SET SERVEROUTPUT ON SIZE UNLIMITED
BEGIN
    FOR i IN 1 .. 600 LOOP
        FOR r IN (SELECT sid, serial# AS so FROM v$session
                   WHERE module = '@@MODULE@@' AND event LIKE 'enq: TX%' AND blocking_session IS NOT NULL) LOOP
            BEGIN
                EXECUTE IMMEDIATE 'ALTER SYSTEM KILL SESSION ''' || r.sid || ',' || r.so || ''' IMMEDIATE';
            EXCEPTION
                WHEN OTHERS THEN
                    IF SQLCODE <> -31 THEN RAISE; END IF;
            END;
            DBMS_OUTPUT.PUT_LINE('Da ngat phien @@MODULE@@');
            RETURN;
        END LOOP;
        DBMS_SESSION.SLEEP(0.2);
    END LOOP;
    DBMS_OUTPUT.PUT_LINE('KHONG THAY phien @@MODULE@@ bi chan');
END;
/
SQL
}
trang_thai() { hoi "SELECT NVL(MAX(trang_thai || ' ' || giai_doan), 'khong co') FROM lan_chot_so WHERE ngay = DATE '$1'"; }
so_ban_ghi() { hoi "SELECT COUNT(*) FROM so_du_cuoi_ngay WHERE ngay = DATE '$1'"; }
so_tk() { hoi "SELECT COUNT(*) FROM tai_khoan WHERE ngay_mo < TIMESTAMP '$1 00:00:00' + INTERVAL '1' DAY AND (ngay_dong IS NULL OR ngay_dong >= TIMESTAMP '$1 00:00:00')"; }
doi_soat() {
  chay <<'SQL' | tr -d '\r' | sed -n 's/^DS //p'
SET FEEDBACK OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
    rc SYS_REFCURSOR;
    l_ma VARCHAR2(1); l_1 NUMBER; l_2 NUMBER; l_3 NUMBER; l_4 DATE; l_5 NUMBER; l_6 NUMBER; l_7 VARCHAR2(200);
    l_kt NUMBER;
    l_dem NUMBER := 0;
    PROCEDURE dem(p_cn NUMBER) IS
    BEGIN
        pkg_bao_cao.doi_soat(p_cn, rc);
        LOOP
            FETCH rc INTO l_ma, l_1, l_2, l_3, l_4, l_5, l_6, l_7;
            EXIT WHEN rc%NOTFOUND;
            l_dem := l_dem + 1;
        END LOOP;
        CLOSE rc;
    END;
BEGIN
    SELECT nd_id INTO l_kt FROM nguoi_dung WHERE ten_dang_nhap = 'cuong.le';
    pkg_auth.dat_phien(l_kt);
    dem(NULL);
    FOR r IN (SELECT cn_id FROM chi_nhanh) LOOP
        dem(r.cn_id);
    END LOOP;
    DBMS_OUTPUT.PUT_LINE('DS lech ' || l_dem || ', tong ' || pkg_bao_cao.tong_so_du_he_thong);
    pkg_auth.xoa_phien;
END;
/
SQL
}

echo "=== PHAN 2: hai phien cung luc"
echo "--- TC02 hai nguoi cung rut 1.200.000 tu tai khoan co 2.000.000"
cat > "$TAM/a" <<'SQL'
    l_kq := rut(1200000);
    ghi('rut 1.200.000: ' || l_kq || ', chua COMMIT');
    cho_ban;
    DBMS_SESSION.SLEEP(2);
    COMMIT;
    ghi('COMMIT');
    ket_qua(l_kq);
SQL
cat > "$TAM/b" <<'SQL'
    cho_ban;
    ghi('rut 1.200.000, phai cho phien 1');
    l_kq := rut(1200000);
    ghi('ket qua: ' || l_kq);
    ROLLBACK;
    ket_qua(l_kq);
SQL
hai_phien TC02
kq 'TC02 mot nguoi rut duoc, nguoi sau bao khong du tien' "$(lay TC02 1) $(lay TC02 2)" 'ok -20001'
kq 'TC02 so du con lai dung' "$(hoi "SELECT so_du FROM tai_khoan WHERE tk_id = $T")" 800000

echo "--- TC03 hai yeu cau trung ma den cung luc"
cat > "$TAM/a" <<'SQL'
    l_kq := nap(10000, 'V6-@@LO@@-TC3');
    ghi('nap 10.000: giao dich ' || l_kq || ', chua COMMIT');
    cho_ban;
    DBMS_SESSION.SLEEP(2);
    COMMIT;
    ghi('COMMIT');
    ket_qua(l_kq);
SQL
cat > "$TAM/b" <<'SQL'
    cho_ban;
    ghi('gui trung yeu cau, phai cho phien 1');
    l_kq := nap(10000, 'V6-@@LO@@-TC3');
    ghi('nhan ket qua: giao dich ' || l_kq);
    COMMIT;
    ket_qua(l_kq);
SQL
hai_phien TC03
a=$(lay TC03 1); b=$(lay TC03 2)
kq 'TC03 hai phan hoi giong nhau' "$([ -n "$a" ] && [ "${a:0:1}" != "-" ] && [ "$a" = "$b" ] && echo giong || echo "$a $b")" giong
kq 'TC03 chi co mot giao dich, so du cong mot lan' "$(hoi "SELECT (SELECT COUNT(*) FROM giao_dich WHERE ma_tham_chieu = 'V6-$LO-TC3') || ' ' || so_du FROM tai_khoan WHERE tk_id = $T")" '1 810000'

echo "--- TC14 da dung 401,2 trieu, hai nguoi cung chuyen them 400 trieu (han muc ngay 1 ty)"
cat > "$TAM/a" <<'SQL'
    l_kq := nap(1300000000, 'V6-@@LO@@-TC14-N');
    l_kq := chuyen(400000000, 'V6-@@LO@@-TC14-0');
    COMMIT;
    l_kq := chuyen(400000000, 'V6-@@LO@@-TC14-1');
    ghi('chuyen 400 trieu: ' || l_kq || ', chua COMMIT');
    cho_ban;
    DBMS_SESSION.SLEEP(2);
    COMMIT;
    ghi('COMMIT');
    ket_qua(l_kq);
SQL
cat > "$TAM/b" <<'SQL'
    cho_ban;
    ghi('chuyen 400 trieu, phai cho phien 1');
    l_kq := chuyen(400000000, 'V6-@@LO@@-TC14-2');
    ghi('ket qua: ' || l_kq);
    ROLLBACK;
    ket_qua(l_kq);
SQL
hai_phien TC14
kq 'TC14 yeu cau sau bi chan vi vuot han muc ngay' "$(lay TC14 1) $(lay TC14 2)" 'ok -20004'

echo "--- TC15 hai may cung thu sai mat khau, moi may 3 lan, lan nao cung ROLLBACK"
cat > "$TAM/a" <<'SQL'
    cho_ban;
    l_3 := 0;
    FOR i IN 1 .. 3 LOOP
        l_3 := l_3 + dang_nhap('SAI_MAT_KHAU');
        ROLLBACK;
    END LOOP;
    ghi('sai 3 lan, bi bao khoa ' || l_3 || ' lan');
    ket_qua(l_3);
SQL
cp "$TAM/a" "$TAM/b"
hai_phien TC15
a=$(lay TC15 1); b=$(lay TC15 2)
kq 'TC15 dem du 6 lan sai, khoa tu lan thu 5' "$(( ${a:-0} + ${b:-0} )) $(hoi "SELECT so_lan_sai || CASE WHEN khoa_den IS NOT NULL THEN ' khoa' END FROM nguoi_dung WHERE ten_dang_nhap = 'khach.kiemthu'")" '2 6 khoa'
cat > "$TAM/a" <<'SQL'
    l_3 := dang_nhap('THANH_CONG');
    ROLLBACK;
    ket_qua(l_3);
SQL
phien TC15b 1 2 "$TAM/a" > "$TAM/TC15b.1" 2>&1
kq 'TC15 dung mat khau khi dang khoa van bi tu choi' "$(lay TC15b 1)" 1

echo "--- TC09 hai quan tri vien cung chot so ngay 01/12"
N1=$(so_tk 2026-12-01)
N2=$(so_tk 2026-12-02)
cat > "$TAM/a" <<'SQL'
    cho_ban;
    ghi('bat dau chot so');
    l_kq := chot(c_d1);
    ghi('ket qua: ' || l_kq);
    ket_qua(l_kq);
SQL
cp "$TAM/a" "$TAM/b"
hai_phien TC09
a=$(lay TC09 1); b=$(lay TC09 2)
[ "$a" = "-20020" ] && { c=$a; a=$b; b=$c; }
kq 'TC09 mot nguoi chot duoc, nguoi kia bi chan' "$a $b" "$N1,0 -20020"
kq 'TC09 ngay 01/12 da chot, du ban ghi' "$(trang_thai 2026-12-01) $(so_ban_ghi 2026-12-01)" "HOAN_TAT CHOT_SO_DU $N1"

echo "--- TC10 ngat phien chot so ngay 02/12 giua giai doan 1"
LAI="SELECT COUNT(*) FROM giao_dich WHERE ma_tham_chieu LIKE 'LAI-20261202-%'"
L0=$(hoi "$LAI")
cat > "$TAM/a" <<'SQL'
    SELECT cn_id INTO l_1 FROM chi_nhanh WHERE ma_chi_nhanh = 'CN002' FOR UPDATE;
    cho_ban;
    giu_den_khi_ban_chet;
    ROLLBACK;
SQL
cat > "$TAM/b" <<'SQL'
    cho_ban;
    ket_qua(chot(c_d2));
SQL
phien TC10a 1 2 "$TAM/a" > "$TAM/TC10a.1" 2>&1 &
phien TC10a 2 1 "$TAM/b" > "$TAM/TC10a.2" 2>&1 &
ngat THU_TC10a_2
wait
kq 'TC10 chet o giai doan 1: chua chot so du nao' "$(trang_thai 2026-12-02) $(so_ban_ghi 2026-12-02)" 'DANG_CHAY TINH_LAI 0'
echo "--- TC10 chay lai, roi ngat tiep giua giai doan 2"
cat > "$TAM/a" <<'SQL'
    SELECT MAX(tk_id) INTO l_1 FROM tai_khoan WHERE ngay_mo < TIMESTAMP '2026-12-03 00:00:00';
    SELECT tk_id INTO l_1 FROM tai_khoan WHERE tk_id = l_1 FOR UPDATE;
    cho_ban;
    giu_den_khi_ban_chet;
    ROLLBACK;
SQL
cat > "$TAM/b" <<'SQL'
    cho_ban;
    FOR i IN 1 .. 60 LOOP
        l_kq := chot(c_d2);
        EXIT WHEN l_kq <> '-20020';
        DBMS_SESSION.SLEEP(0.5);
    END LOOP;
    ket_qua(l_kq);
SQL
phien TC10b 1 2 "$TAM/a" > "$TAM/TC10b.1" 2>&1 &
phien TC10b 2 1 "$TAM/b" > "$TAM/TC10b.2" 2>&1 &
ngat THU_TC10b_2
wait
kq 'TC10 chet o giai doan 2: con dung 1 tai khoan chua chot' "$(trang_thai 2026-12-02) $(so_ban_ghi 2026-12-02)" "DANG_CHAY CHOT_SO_DU $((N2 - 1))"
cat > "$TAM/a" <<'SQL'
    FOR i IN 1 .. 60 LOOP
        l_kq := chot(c_d2);
        EXIT WHEN l_kq <> '-20020';
        DBMS_SESSION.SLEEP(0.5);
    END LOOP;
    ket_qua(l_kq);
SQL
phien TC10c 1 2 "$TAM/a" > "$TAM/TC10c.1" 2>&1
kq 'TC10 chay lai: chi lam 1 tai khoan con thieu, HOAN_TAT' "$(lay TC10c 1) $(trang_thai 2026-12-02) $(so_ban_ghi 2026-12-02)" "1,0 HOAN_TAT CHOT_SO_DU $N2"
kq 'TC10 khong ghi lai trung' "$(hoi "$LAI")" "$L0"
kq 'TC11 so du cuoi ngay cua moi tai khoan khop so cai' "$(doi_soat)" 'lech 0, tong 0'

echo "--- TC12 giao dich ngay 02/12 con do trong luc chot so ngay 02/12"
chay <<'SQL'
SET FEEDBACK OFF
DELETE FROM so_du_cuoi_ngay WHERE ngay = DATE '2026-12-02';
DELETE FROM lan_chot_so WHERE ngay = DATE '2026-12-02';
COMMIT;
SQL
# Tai khoan dang phong toa van nhan tien duoc (BR06) va khong co giao dich nao khac nen sao ke khong bi dao thu tu
X=$(hoi "SELECT MIN(tk_id) FROM tai_khoan WHERE so_tai_khoan LIKE '10025%' AND trang_thai = 'PHONG_TOA' AND ngay_mo < TIMESTAMP '2026-12-02 00:00:00'")
sed "s/@@X@@/$X/g" > "$TAM/a" <<'SQL'
    SELECT tk_id INTO l_3 FROM tai_khoan WHERE so_tai_khoan = '9002000001' FOR UPDATE;
    UPDATE tai_khoan SET so_du = so_du - 10000 WHERE tk_id = l_3 RETURNING so_du INTO l_1;
    UPDATE tai_khoan SET so_du = so_du + 10000 WHERE tk_id = @@X@@ RETURNING so_du INTO l_2;
    INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nd_id, thoi_gian, ngay_hach_toan)
    VALUES ('V6-@@LO@@-TC12', 'NAP_TIEN', 10000, 'Thu giao dich qua nua dem', l_gdv, TIMESTAMP '2026-12-02 23:59:58', c_d2)
    RETURNING gd_id INTO l_4;
    INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
    SELECT l_4, 1, l_3, 'NO', 10000, l_1 FROM dual UNION ALL
    SELECT l_4, 2, @@X@@, 'CO', 10000, l_2 FROM dual;
    ghi('da ghi giao dich ngay 02/12, chua COMMIT');
    cho_ban;
    DBMS_SESSION.SLEEP(8);
    COMMIT;
    ghi('COMMIT');
    ket_qua('ok');
SQL
cat > "$TAM/b" <<'SQL'
    cho_ban;
    ghi('bat dau chot so ngay 02/12');
    l_kq := chot(c_d2);
    ghi('chot xong: ' || l_kq);
    ket_qua(l_kq);
SQL
hai_phien TC12
kq 'TC12 chot so doi giao dich do xong roi moi tinh' "$(lay TC12 2) $(hoi "SELECT CASE WHEN sd.so_du_cuoi = tk.so_du AND tk.so_du >= 10000 THEN 'khop' ELSE sd.so_du_cuoi || '/' || tk.so_du END FROM so_du_cuoi_ngay sd JOIN tai_khoan tk ON tk.tk_id = sd.tk_id WHERE sd.tk_id = $X AND sd.ngay = DATE '2026-12-02'")" "$N2,0 khop"
kq 'TC13, TC17 doi soat ca he thong va tung chi nhanh deu can' "$(doi_soat)" 'lech 0, tong 0'
TONG=39
echo "KET QUA: $DUNG/$TONG dung$([ "$SAI" -gt 0 ] && echo ", $SAI sai")"
