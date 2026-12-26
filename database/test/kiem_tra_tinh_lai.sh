#!/bin/bash
# Kiem tra PKG_GIAO_DICH.tinh_lai (UC19 giai doan 1, BR11). Package phai duoc cai truoc bang Liquibase.
# Chay tren may chu Oracle: bash kiem_tra_tinh_lai.sh
# tinh_lai tu COMMIT nen lai that cua ngay 01/12 va 02/12/2026 se nam lai trong DT08DEV (toi da 3 giao dich).
# Chay lai script bao nhieu lan cung khong ghi lai trung.
cd /opt/dt08-db || exit 1
set -a; source .env; set +a
echo "=== PHAN 1: bien dich tren DT08DEV"
docker exec -i -e NLS_LANG=AMERICAN_AMERICA.AL32UTF8 dt08-oracle sqlplus -s -l "dt08_owner/$DT08_DEV_OWNER_PASSWORD@//localhost:1521/DT08DEV" <<'SQL'
SET FEEDBACK OFF
SET HEADING OFF
SET LINESIZE 200
SELECT object_name || ' ' || object_type || ' ' || status FROM user_objects WHERE object_name = 'PKG_GIAO_DICH' ORDER BY object_type;
SELECT 'loi: ' || name || ' dong ' || line || ': ' || SUBSTR(text, 1, 150) FROM user_errors WHERE ROWNUM <= 15 ORDER BY name, sequence;
SELECT 'so loi bien dich: ' || COUNT(*) FROM user_errors;
SELECT 'chu Viet trong package: ' || CASE WHEN COUNT(*) > 0 THEN 'dung' ELSE 'HONG' END
  FROM user_source WHERE name = 'PKG_GIAO_DICH' AND type = 'PACKAGE BODY' AND text LIKE UNISTR('%L\00E3i ti\1EBFt ki\1EC7m ng\00E0y%');
SELECT 'ban tinh_lai: ' || CASE WHEN COUNT(*) > 0 THEN 'moi' ELSE 'CU, chua cap nhat' END
  FROM user_source WHERE name = 'PKG_GIAO_DICH' AND type = 'PACKAGE BODY' AND text LIKE '%PROCEDURE ghi_lai(%';
SQL
echo "=== PHAN 2: thu nghiep vu"
docker exec -i -e NLS_LANG=AMERICAN_AMERICA.AL32UTF8 dt08-oracle sqlplus -s -l "dt08_owner/$DT08_DEV_OWNER_PASSWORD@//localhost:1521/DT08DEV" <<'SQL'
SET EXITCOMMIT OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
SET FEEDBACK OFF
SET LINESIZE 200
DECLARE
    c_d1 CONSTANT DATE := DATE '2026-12-01';
    c_d2 CONSTANT DATE := DATE '2026-12-02';
    l_qt NUMBER; l_gdv NUMBER; l_an NUMBER; l_hoa NUMBER; l_chi_lai NUMBER;
    l_x NUMBER; l_dem0 NUMBER; l_dem1 NUMBER; l_con NUMBER; l_s VARCHAR2(4000);
    l_hom_nay DATE;
    l_dung PLS_INTEGER := 0;
    l_tong PLS_INTEGER := 0;
    l_moi BOOLEAN := FALSE;
    PROCEDURE kq(p_ten VARCHAR2, p_thuc VARCHAR2, p_mong VARCHAR2) IS
    BEGIN
        l_tong := l_tong + 1;
        IF p_thuc = p_mong OR (p_thuc IS NULL AND p_mong IS NULL) THEN
            l_dung := l_dung + 1;
            DBMS_OUTPUT.PUT_LINE(RPAD(p_ten, 60) || 'ok');
        ELSE
            DBMS_OUTPUT.PUT_LINE(RPAD(p_ten, 60) || 'SAI: ' || NVL(p_thuc, 'NULL') || ' (mong ' || NVL(p_mong, 'NULL') || ')');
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
    FUNCTION so_gd RETURN NUMBER IS
        l NUMBER;
    BEGIN
        SELECT COUNT(*) INTO l FROM giao_dich;
        RETURN l;
    END;
    FUNCTION du_dieu_kien(p_ngay DATE) RETURN NUMBER IS
        l NUMBER;
    BEGIN
        SELECT COUNT(*) INTO l FROM tiet_kiem s JOIN tai_khoan t ON t.tk_id = s.tk_id
         WHERE TRUNC(CAST(t.ngay_mo AS DATE)) <= p_ngay AND s.ngay_dao_han > p_ngay;
        RETURN l;
    END;
    FUNCTION da_co(p_ngay DATE) RETURN NUMBER IS
        l NUMBER;
        l_dau VARCHAR2(20) := 'LAI-' || TO_CHAR(p_ngay, 'YYYYMMDD') || '-';
    BEGIN
        SELECT COUNT(*) INTO l FROM giao_dich WHERE ma_tham_chieu LIKE l_dau || '%';
        RETURN l;
    END;
    FUNCTION chi_tiet(p_ngay DATE, p_tk NUMBER) RETURN VARCHAR2 IS
        l VARCHAR2(4000);
        l_ma VARCHAR2(40) := 'LAI-' || TO_CHAR(p_ngay, 'YYYYMMDD') || '-' || p_tk;
    BEGIN
        SELECT gd.loai_gd || ' ' || gd.so_tien || ' ' || TO_CHAR(gd.ngay_hach_toan, 'DD/MM') || ' cn=' || NVL(TO_CHAR(gd.cn_id), 'NULL')
               || ' nd=' || CASE WHEN gd.nd_id = l_qt THEN 'quan tri' ELSE 'khac' END
               || ' | ' || (SELECT LISTAGG(bt.dong || bt.loai_but_toan || CASE bt.tk_id WHEN l_chi_lai THEN 'CHI_LAI' WHEN p_tk THEN 'TK' ELSE '?' END
                                           || bt.so_tien, ' ') WITHIN GROUP (ORDER BY bt.dong) FROM but_toan bt WHERE bt.gd_id = gd.gd_id)
          INTO l FROM giao_dich gd WHERE gd.ma_tham_chieu = l_ma;
        RETURN l;
    EXCEPTION WHEN NO_DATA_FOUND THEN RETURN 'khong co giao dich';
    END;
    FUNCTION goi(p_ngay DATE, p_nd NUMBER) RETURN VARCHAR2 IS
        l1 NUMBER;
        l2 NUMBER;
    BEGIN
        pkg_giao_dich.tinh_lai(p_ngay, p_nd, l1, l2);
        RETURN l1 || ',' || l2;
    EXCEPTION WHEN OTHERS THEN RETURN TO_CHAR(SQLCODE);
    END;
BEGIN
    IF SYS_CONTEXT('USERENV', 'CON_NAME') <> 'DT08DEV' THEN
        RAISE_APPLICATION_ERROR(-20999, 'Khong o DT08DEV, dung lai');
    END IF;
    SELECT COUNT(*) INTO l_x FROM user_source
     WHERE name = 'PKG_GIAO_DICH' AND type = 'PACKAGE BODY' AND text LIKE '%PROCEDURE ghi_lai(%';
    IF l_x = 0 THEN
        RAISE_APPLICATION_ERROR(-20999, 'Package tren DT08DEV con la ban cu, phan 0 chua cai duoc');
    END IF;
    l_qt := nd('dung.pham'); l_gdv := nd('binh.tran');
    l_an := tk('2002000001'); l_hoa := tk('2002000002'); l_chi_lai := tk('9001000003');
    SELECT TRUNC(CAST(SYSTIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh' AS DATE)) INTO l_hom_nay FROM dual;
    l_dem0 := so_gd;

    -- Quyen
    kq('Q1 chua dat phien', goi(c_d1, l_qt), '-20022');
    pkg_auth.dat_phien(l_gdv);
    kq('Q2 giao dich vien goi (TC19)', goi(c_d1, l_gdv), '-20022');
    pkg_auth.dat_phien(l_qt);
    kq('Q3 p_nguoi_id khac nguoi cua phien', goi(c_d1, l_gdv), '-20022');

    -- Ngay khong co lai
    kq('N1 hom nay chua ket thuc', goi(l_hom_nay, l_qt), '0,0');
    kq('N2 ngay trong tuong lai', goi(l_hom_nay + 5, l_qt), '0,0');
    kq('N3 truoc khi mo so tiet kiem nao', goi(DATE '2026-11-30', l_qt), '0,0');
    kq('N4 ngay NULL', goi(NULL, l_qt), '0,0');
    kq('N5 cac lan tren khong ghi giao dich nao', so_gd, l_dem0);

    -- Ngay 01/12: chi so cua An (mo 01/12)
    l_con := du_dieu_kien(c_d1) - da_co(c_d1);
    kq('L1 tinh lai ngay 01/12', goi(c_d1, l_qt), l_con || ',0');
    kq('L2 lai cua An 10 trieu, 3%/nam', chi_tiet(c_d1, l_an), 'TINH_LAI 822 01/12 cn=NULL nd=quan tri | 1NOCHI_LAI822 2COTK822');
    kq('L3 Hoa mo ngay 02/12 nen chua co lai ngay 01/12', chi_tiet(c_d1, l_hoa), 'khong co giao dich');
    l_dem1 := so_gd;
    kq('L4 chay lai ngay 01/12', goi(c_d1, l_qt), '0,0');
    kq('L5 ngay co gio phut van la ngay do', goi(c_d1 + 0.5, l_qt), '0,0');
    kq('L6 chay lai khong them giao dich', so_gd, l_dem1);

    -- Ngay 02/12: gay loi o so dau tien (chuyen CHI_LAI sang chi nhanh khac, chua luu). So do loi thi ROLLBACK, thay doi
    -- nay cung mat theo, so sau van duoc ghi lai. Chi thu duoc o lan chay script dau tien.
    l_con := du_dieu_kien(c_d2) - da_co(c_d2);
    IF l_con >= 2 THEN
        l_moi := TRUE;
        UPDATE tai_khoan SET cn_id = (SELECT cn_id FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001') WHERE tk_id = l_chi_lai;
        kq('E1 mot so loi, cac so khac van xong', goi(c_d2, l_qt), (l_con - 1) || ',1');
        ROLLBACK;
        kq('E2 so bi loi chua co lai', chi_tiet(c_d2, l_an), 'khong co giao dich');
        kq('E3 chay lai chi lam so con thieu', goi(c_d2, l_qt), '1,0');
    ELSE
        kq('E  (da thu loi o lan truoc) chay lai ngay 02/12', goi(c_d2, l_qt), l_con || ',0');
    END IF;
    kq('L7 lai ngay 02/12 cua An van 822, lai khong sinh lai', chi_tiet(c_d2, l_an), 'TINH_LAI 822 02/12 cn=NULL nd=quan tri | 1NOCHI_LAI822 2COTK822');
    kq('L8 lai cua Hoa 20 trieu, 5,5%/nam', chi_tiet(c_d2, l_hoa), 'TINH_LAI 3014 02/12 cn=NULL nd=quan tri | 1NOCHI_LAI3014 2COTK3014');
    SELECT cn.ma_chi_nhanh INTO l_s FROM tai_khoan t JOIN chi_nhanh cn ON cn.cn_id = t.cn_id WHERE t.tk_id = l_chi_lai;
    kq('E4 CHI_LAI van o hoi so', l_s, 'HSO01');

    -- So cai
    SELECT SUM(so_du) INTO l_x FROM tai_khoan;
    kq('S1 tong so du he thong', l_x, '0');
    SELECT COUNT(*) INTO l_x FROM tai_khoan t
     WHERE t.so_du <> (SELECT NVL(SUM(CASE b.loai_but_toan WHEN 'CO' THEN b.so_tien ELSE -b.so_tien END), 0)
                         FROM but_toan b WHERE b.tk_id = t.tk_id);
    kq('S2 so tai khoan lech so cai', l_x, '0');
    SELECT COUNT(*) INTO l_x FROM tai_khoan t
     WHERE EXISTS (SELECT 1 FROM but_toan b WHERE b.tk_id = t.tk_id)
       AND t.so_du <> (SELECT MAX(b.so_du_sau) KEEP (DENSE_RANK LAST ORDER BY b.gd_id, b.dong) FROM but_toan b WHERE b.tk_id = t.tk_id);
    kq('S3 so du bang so_du_sau cua but toan cuoi', l_x, '0');
    pkg_auth.xoa_phien;
    ROLLBACK;
    SELECT COUNT(*) INTO l_x FROM giao_dich WHERE loai_gd = 'TINH_LAI';
    DBMS_OUTPUT.PUT_LINE('So giao dich TINH_LAI dang co: ' || l_x);
    DBMS_OUTPUT.PUT_LINE('KET QUA: ' || l_dung || '/' || l_tong || ' dung' || CASE WHEN NOT l_moi THEN ' (lan chay lai)' END);
END;
/
ROLLBACK;
SQL
