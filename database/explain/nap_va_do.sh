#!/bin/bash
# Nap du lieu lon vao DT08DEV, do toc do truy van truoc va sau khi co chi muc (Bang 3.6).
# Chay tren may chu Oracle: bash nap_va_do.sh
# Nap them: 3.000 khach hang, 5.600 tai khoan, 200.000 giao dich, 400.000 but toan, 400.000 dong nhat ky.
# Du lieu nam lai trong DT08DEV. Chay lai script thi khong nap trung, chi do lai. Bi ngat giua chung thi chay lai se nap tiep.
cd /opt/dt08-db || exit 1
set -a; source .env; set +a
chay() {
  docker exec -i -e NLS_LANG=AMERICAN_AMERICA.AL32UTF8 dt08-oracle sqlplus -s -l "dt08_owner/$DT08_DEV_OWNER_PASSWORD@//localhost:1521/DT08DEV"
}

echo "=== PHAN 0: kiem tra"
trong=$(docker exec dt08-oracle df -Pm /opt/oracle/oradata | awk 'NR==2 {print $4}')
echo "O dia con trong: ${trong} MB"
if [ "${trong:-0}" -lt 3000 ]; then echo "DUNG LAI: can it nhat 3000 MB trong"; exit 1; fi
chay <<'SQL'
SET FEEDBACK OFF
WHENEVER SQLERROR EXIT FAILURE
DECLARE
    l NUMBER;
    l_nap NUMBER;
BEGIN
    IF SYS_CONTEXT('USERENV', 'CON_NAME') <> 'DT08DEV' THEN
        RAISE_APPLICATION_ERROR(-20999, 'Khong o DT08DEV, dung lai');
    END IF;
    SELECT COUNT(*) INTO l FROM lan_chot_so;
    SELECT COUNT(*) INTO l_nap FROM giao_dich WHERE ma_tham_chieu LIKE 'DL-%';
    IF l > 0 AND l_nap < 200000 THEN
        RAISE_APPLICATION_ERROR(-20999, 'Da co ngay chot so, nap them giao dich cu se lam lech so da chot');
    END IF;
END;
/
SQL
if [ $? -ne 0 ]; then echo "DUNG LAI: chua nap gi, gui dong loi o tren"; exit 1; fi
# Cho DT08_OWNER xem ke hoach thuc thi va so khoi da doc, chi trong DT08DEV
docker exec -i dt08-oracle sqlplus -s / as sysdba <<'SQL'
SET FEEDBACK OFF
WHENEVER SQLERROR EXIT FAILURE
ALTER SESSION SET CONTAINER = DT08DEV;
GRANT SELECT_CATALOG_ROLE TO dt08_owner;
SQL
if [ $? -ne 0 ]; then echo "DUNG LAI: khong cap duoc quyen xem ke hoach"; exit 1; fi

# Luon bat lai trigger va xoa bang tam, ke ca khi bi ngat giua chung
don_dep() {
  trap - EXIT
  chay <<'SQL'
SET FEEDBACK OFF
SET HEADING OFF
SET LINESIZE 200
ALTER TRIGGER trg_kiem_toan_tai_khoan ENABLE;
BEGIN
    FOR r IN (SELECT table_name FROM user_tables WHERE table_name IN ('TAM_TK', 'TAM_GD', 'TAM_KET_QUA')) LOOP
        EXECUTE IMMEDIATE 'DROP TABLE ' || r.table_name || ' PURGE';
    END LOOP;
END;
/
SELECT 'Da don dep: ' || (SELECT COUNT(*) FROM user_tables WHERE table_name NOT LIKE 'DATABASECHANGELOG%') || ' bang, trigger dang bat '
       || (SELECT COUNT(*) FROM user_triggers WHERE status = 'ENABLED') || '/' || (SELECT COUNT(*) FROM user_triggers) FROM dual;
SQL
}
trap don_dep EXIT

echo "=== PHAN 1: nap du lieu (cho vai phut, man hinh dung im la binh thuong)"
chay <<'SQL'
SET FEEDBACK OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
SET SQLBLANKLINES ON
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
BEGIN
    FOR r IN (SELECT table_name FROM user_tables WHERE table_name IN ('TAM_TK', 'TAM_GD', 'TAM_KET_QUA')) LOOP
        EXECUTE IMMEDIATE 'DROP TABLE ' || r.table_name || ' PURGE';
    END LOOP;
END;
/
-- Moi khach 1 den 3 tai khoan thanh toan. 20% da dong, 5% phong toa, con lai hoat dong (cot hd danh so tai khoan hoat dong).
CREATE TABLE tam_tk AS
SELECT y.*, CASE WHEN y.trang_thai = 'HOAT_DONG' THEN ROW_NUMBER() OVER (PARTITION BY y.trang_thai ORDER BY y.stt) END AS hd
  FROM (SELECT x.stt, x.kh_n, x.ma_cn,
               CASE x.ma_cn WHEN 'CN001' THEN '1002' ELSE '1003' END || TO_CHAR(500000 + x.stt) AS so_tai_khoan,
               CASE WHEN MOD(ORA_HASH(x.stt, 4294967295, 7), 20) < 4 THEN 'DONG'
                    WHEN MOD(ORA_HASH(x.stt, 4294967295, 7), 20) = 4 THEN 'PHONG_TOA'
                    ELSE 'HOAT_DONG' END AS trang_thai
          FROM (SELECT ROW_NUMBER() OVER (ORDER BY kh.n, l.j) AS stt, kh.n AS kh_n,
                       CASE MOD(kh.n, 2) WHEN 1 THEN 'CN001' ELSE 'CN002' END AS ma_cn
                  FROM (SELECT LEVEL AS n FROM dual CONNECT BY LEVEL <= 3000) kh
                  JOIN (SELECT LEVEL AS j FROM dual CONNECT BY LEVEL <= 3) l
                    ON l.j = 1 OR (l.j = 2 AND MOD(kh.n, 3) <> 0) OR (l.j = 3 AND MOD(kh.n, 5) = 0)) x) y;
-- Ke hoach 200.000 giao dich. Tu 01/12 den 05/12: moi tai khoan hoat dong nop 50 den 149 trieu.
-- Tu 06/12 den 25/12: 30% nop, 20% rut, 50% chuyen tien, moi lan 10.000 den 500.000 dong.
CREATE TABLE tam_gd AS
WITH m AS (
    SELECT MAX(hd) AS m FROM tam_tk
),
so AS (
    SELECT (a.i - 1) * 500 + b.i AS n
      FROM (SELECT LEVEL AS i FROM dual CONNECT BY LEVEL <= 400) a
     CROSS JOIN (SELECT LEVEL AS i FROM dual CONNECT BY LEVEL <= 500) b
),
x AS (
    SELECT so.n, m.m,
           CASE WHEN so.n <= m.m THEN 'NAP_TIEN'
                WHEN MOD(ORA_HASH(so.n, 4294967295, 3), 10) < 3 THEN 'NAP_TIEN'
                WHEN MOD(ORA_HASH(so.n, 4294967295, 3), 10) < 5 THEN 'RUT_TIEN'
                ELSE 'CHUYEN_TIEN' END AS loai,
           CASE WHEN so.n <= m.m THEN so.n ELSE 1 + MOD(ORA_HASH(so.n, 4294967295, 1), m.m) END AS a,
           MOD(ORA_HASH(so.n, 4294967295, 2), m.m - 1) AS lech,
           CASE WHEN so.n <= m.m THEN (50 + MOD(ORA_HASH(so.n, 4294967295, 4), 100)) * 1000000
                ELSE (1 + MOD(ORA_HASH(so.n, 4294967295, 4), 50)) * 10000 END AS so_tien,
           CASE WHEN so.n <= m.m THEN (so.n - 1) * 5 / m.m ELSE 5 + (so.n - m.m - 1) * 20 / (200000 - m.m) END AS vi_tri
      FROM so
     CROSS JOIN m
)
SELECT x.n, 'DL-' || LPAD(x.n, 7, '0') AS ma, x.loai, x.so_tien, ta.ma_cn,
       DATE '2026-12-01' + TRUNC(x.vi_tri) AS ngay,
       28800 + TRUNC((x.vi_tri - TRUNC(x.vi_tri)) * 32400) AS giay,
       CASE x.loai WHEN 'NAP_TIEN' THEN CASE ta.ma_cn WHEN 'CN001' THEN '9002000001' ELSE '9003000001' END
                   ELSE ta.so_tai_khoan END AS tk_no,
       CASE x.loai WHEN 'NAP_TIEN' THEN ta.so_tai_khoan
                   WHEN 'RUT_TIEN' THEN CASE ta.ma_cn WHEN 'CN001' THEN '9002000001' ELSE '9003000001' END
                   ELSE tb.so_tai_khoan END AS tk_co
  FROM x
  JOIN tam_tk ta ON ta.hd = x.a
  JOIN tam_tk tb ON tb.hd = 1 + MOD(x.a + x.lech, x.m);
CREATE UNIQUE INDEX tam_gd_ma ON tam_gd (ma);
BEGIN
    DBMS_STATS.GATHER_TABLE_STATS(USER, 'TAM_TK');
    DBMS_STATS.GATHER_TABLE_STATS(USER, 'TAM_GD');
END;
/
-- Tat rieng trigger nhat ky cua TAI_KHOAN: nhat ky duoc ghi thang, mot dong moi but toan, dung thoi diem giao dich.
-- Trigger kiem tra No bang Co (TRG_GD_CAN_BANG) van bat trong suot qua trinh nap.
ALTER TRIGGER trg_kiem_toan_tai_khoan DISABLE;
DECLARE
    l_dem NUMBER;
    l_gdv NUMBER;
    l_so_ngay PLS_INTEGER := 0;
BEGIN
    SELECT nd_id INTO l_gdv FROM nguoi_dung WHERE ten_dang_nhap = 'binh.tran';
    SELECT COUNT(*) INTO l_dem FROM khach_hang WHERE so_cccd LIKE '888%';
    IF l_dem = 0 THEN
        INSERT INTO khach_hang (ho_ten, ngay_sinh, so_cccd, so_dien_thoai, dia_chi, cn_id, ngay_tao)
        SELECT ho.ten || ' ' || CASE k.gioi WHEN 0 THEN nam.ten ELSE nu.ten END,
               DATE '1965-01-01' + MOD(ORA_HASH(k.n, 4294967295, 11), 14600),
               '888' || LPAD(k.n, 9, '0'), '09' || LPAD(10000000 + k.n, 8, '0'), qu.ten || ', Hà Nội', cn.cn_id,
               TIMESTAMP '2026-12-01 07:30:00'
          FROM (SELECT LEVEL AS n, MOD(TRUNC(LEVEL / 2), 2) AS gioi FROM dual CONNECT BY LEVEL <= 3000) k
          JOIN JSON_TABLE('["Nguyễn","Trần","Lê","Phạm","Hoàng","Vũ","Đặng","Bùi","Đỗ","Ngô"]', '$[*]'
                          COLUMNS (stt FOR ORDINALITY, ten VARCHAR2(60) PATH '$')) ho
            ON ho.stt = 1 + MOD(ORA_HASH(k.n, 4294967295, 12), 10)
          JOIN JSON_TABLE('["Văn An","Văn Bình","Minh Đức","Quang Huy","Đức Long","Văn Nam","Minh Quân","Anh Tuấn","Văn Thắng","Quốc Việt","Hữu Phúc","Thành Đạt"]', '$[*]'
                          COLUMNS (stt FOR ORDINALITY, ten VARCHAR2(60) PATH '$')) nam
            ON nam.stt = 1 + MOD(ORA_HASH(k.n, 4294967295, 13), 12)
          JOIN JSON_TABLE('["Thị Hoa","Thu Trang","Thị Lan","Ngọc Mai","Thanh Hương","Thị Yến","Khánh Linh","Phương Thảo","Thị Hồng","Thùy Dung","Bích Ngọc","Thị Nga"]', '$[*]'
                          COLUMNS (stt FOR ORDINALITY, ten VARCHAR2(60) PATH '$')) nu
            ON nu.stt = 1 + MOD(ORA_HASH(k.n, 4294967295, 14), 12)
          JOIN JSON_TABLE('["Cầu Giấy","Đống Đa","Ba Đình","Hai Bà Trưng","Thanh Xuân","Hoàng Mai","Long Biên","Hà Đông"]', '$[*]'
                          COLUMNS (stt FOR ORDINALITY, ten VARCHAR2(60) PATH '$')) qu
            ON qu.stt = 1 + MOD(ORA_HASH(k.n, 4294967295, 15), 8)
          JOIN chi_nhanh cn ON cn.ma_chi_nhanh = CASE MOD(k.n, 2) WHEN 1 THEN 'CN001' ELSE 'CN002' END
         ORDER BY k.n;
        INSERT INTO tai_khoan (so_tai_khoan, kh_id, ltk_id, cn_id, trang_thai, ngay_mo, ngay_dong)
        SELECT t.so_tai_khoan, kh.kh_id, ltk.ltk_id, kh.cn_id, t.trang_thai,
               CAST(NVL(g.ngay, DATE '2026-12-01') AS TIMESTAMP) + NUMTODSINTERVAL(27900, 'SECOND'),
               CASE WHEN t.trang_thai = 'DONG' THEN TIMESTAMP '2026-12-05 16:00:00' END
          FROM tam_tk t
          JOIN khach_hang kh ON kh.so_cccd = '888' || LPAD(t.kh_n, 9, '0')
          JOIN loai_tai_khoan ltk ON ltk.ma_loai = 'THANH_TOAN'
          LEFT JOIN tam_gd g ON g.n = t.hd
         ORDER BY t.stt;
        INSERT INTO phong_toa (tk_id, ly_do, nd_id, bat_dau)
        SELECT tk.tk_id, 'Khách báo lộ thông tin đăng nhập', l_gdv, TIMESTAMP '2026-12-05 10:00:00'
          FROM tam_tk t
          JOIN tai_khoan tk ON tk.so_tai_khoan = t.so_tai_khoan
         WHERE t.trang_thai = 'PHONG_TOA';
        COMMIT;
    END IF;

    -- Moi ngay mot lan COMMIT, xong ngay nao thi so sach ngay do da can
    FOR r IN (SELECT ngay FROM tam_gd g WHERE NOT EXISTS (SELECT 1 FROM giao_dich d WHERE d.ma_tham_chieu = g.ma)
               GROUP BY ngay ORDER BY ngay) LOOP
        INSERT INTO giao_dich (ma_tham_chieu, loai_gd, so_tien, mo_ta, nd_id, thoi_gian, ngay_hach_toan, cn_id)
        SELECT g.ma, g.loai, g.so_tien,
               CASE g.loai WHEN 'NAP_TIEN' THEN 'Nộp tiền mặt tại quầy' WHEN 'RUT_TIEN' THEN 'Rút tiền mặt tại quầy'
                    ELSE CASE MOD(g.n, 5) WHEN 0 THEN 'Trả tiền hàng' WHEN 1 THEN 'Tiền nhà tháng 12'
                              WHEN 2 THEN 'Chuyển tiền cho gia đình' WHEN 3 THEN 'Thanh toán hóa đơn'
                              ELSE 'Góp tiền liên hoan' END END,
               NVL(nd.nd_id, l_gdv), CAST(g.ngay AS TIMESTAMP) + NUMTODSINTERVAL(g.giay, 'SECOND'), g.ngay, cn.cn_id
          FROM tam_gd g
          JOIN chi_nhanh cn ON cn.ma_chi_nhanh = g.ma_cn
          LEFT JOIN nguoi_dung nd ON nd.ten_dang_nhap = CASE g.ma_cn WHEN 'CN001' THEN 'binh.tran' ELSE 'lan.nguyen' END
         WHERE g.ngay = r.ngay
         ORDER BY g.n;
        INSERT INTO but_toan (gd_id, dong, tk_id, loai_but_toan, so_tien, so_du_sau)
        SELECT z.gd_id, z.dong, z.tk_id, z.loai, z.so_tien,
               z.so_du + SUM(CASE z.loai WHEN 'CO' THEN z.so_tien ELSE -z.so_tien END)
                         OVER (PARTITION BY z.tk_id ORDER BY z.gd_id, z.dong)
          FROM (SELECT d.gd_id, v.dong, tk.tk_id, CASE v.dong WHEN 1 THEN 'NO' ELSE 'CO' END AS loai, g.so_tien, tk.so_du
                  FROM tam_gd g
                  JOIN giao_dich d ON d.ma_tham_chieu = g.ma
                 CROSS JOIN (SELECT 1 AS dong FROM dual UNION ALL SELECT 2 FROM dual) v
                  JOIN tai_khoan tk ON tk.so_tai_khoan = CASE v.dong WHEN 1 THEN g.tk_no ELSE g.tk_co END
                 WHERE g.ngay = r.ngay) z
         ORDER BY z.gd_id, z.dong;
        MERGE INTO tai_khoan t
        USING (SELECT bt.tk_id, SUM(CASE bt.loai_but_toan WHEN 'CO' THEN bt.so_tien ELSE -bt.so_tien END) AS bien_dong
                 FROM tam_gd g
                 JOIN giao_dich d ON d.ma_tham_chieu = g.ma
                 JOIN but_toan bt ON bt.gd_id = d.gd_id
                WHERE g.ngay = r.ngay
                GROUP BY bt.tk_id) s
           ON (t.tk_id = s.tk_id)
         WHEN MATCHED THEN UPDATE SET t.so_du = t.so_du + s.bien_dong;
        INSERT INTO nhat_ky_kiem_toan (ten_bang, khoa_ban_ghi, hanh_dong, gia_tri_cu, gia_tri_moi, nguoi_thuc_hien, thoi_gian)
        SELECT 'TAI_KHOAN', TO_CHAR(bt.tk_id), 'UPDATE',
               '{"so_du":' || TO_CHAR(bt.so_du_sau - CASE bt.loai_but_toan WHEN 'CO' THEN bt.so_tien ELSE -bt.so_tien END) || '}',
               '{"so_du":' || TO_CHAR(bt.so_du_sau) || '}', nd.ten_dang_nhap, d.thoi_gian
          FROM tam_gd g
          JOIN giao_dich d ON d.ma_tham_chieu = g.ma
          JOIN but_toan bt ON bt.gd_id = d.gd_id
          JOIN nguoi_dung nd ON nd.nd_id = d.nd_id
         WHERE g.ngay = r.ngay
         ORDER BY bt.gd_id, bt.dong;
        COMMIT;
        l_so_ngay := l_so_ngay + 1;
    END LOOP;
    DBMS_OUTPUT.PUT_LINE('Da nap them ' || l_so_ngay || ' ngay giao dich');
END;
/
ALTER TRIGGER trg_kiem_toan_tai_khoan ENABLE;
SQL
if [ $? -ne 0 ]; then echo "DUNG LAI: nap chua xong, gui dong loi o tren"; exit 1; fi

echo "=== PHAN 2: do truoc va sau khi co chi muc"
do_luong() {
  sed "s/@@LUC@@/$1/g" <<'SQL' | chay
SET FEEDBACK OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
ALTER SESSION SET statistics_level = ALL;
BEGIN
    DBMS_STATS.GATHER_SCHEMA_STATS(USER);
END;
/
DECLARE
    l_tk NUMBER;
    l_kh NUMBER;
    l_cn NUMBER;
    -- Chay 5 lan, lay so lieu lan cuoi: du lieu da nam trong bo nho nen so truoc va sau so sanh duoc
    PROCEDURE do_cau(p_ma VARCHAR2, p_sql VARCHAR2) IS
        l_dau VARCHAR2(100) := 'SELECT /* DO ' || p_ma || ' @@LUC@@ */ ';
        l_c INTEGER;
        l_bo_qua NUMBER;
        l_dong NUMBER;
        l_id VARCHAR2(13);
        l_con NUMBER;
        l_khoi NUMBER;
        l_ms NUMBER;
        l_buoc VARCHAR2(4000);
    BEGIN
        FOR i IN 1 .. 5 LOOP
            l_c := DBMS_SQL.OPEN_CURSOR;
            DBMS_SQL.PARSE(l_c, l_dau || p_sql, DBMS_SQL.NATIVE);
            l_bo_qua := DBMS_SQL.EXECUTE(l_c);
            l_dong := 0;
            WHILE DBMS_SQL.FETCH_ROWS(l_c) > 0 LOOP
                l_dong := l_dong + 1;
            END LOOP;
            DBMS_SQL.CLOSE_CURSOR(l_c);
        END LOOP;
        SELECT sql_id, child_number INTO l_id, l_con
          FROM v$sql
         WHERE sql_text LIKE l_dau || '%'
         ORDER BY last_active_time DESC, child_number DESC
         FETCH FIRST 1 ROW ONLY;
        SELECT MAX(last_cr_buffer_gets), MAX(last_elapsed_time) / 1000 INTO l_khoi, l_ms
          FROM v$sql_plan_statistics_all
         WHERE sql_id = l_id AND child_number = l_con;
        SELECT LISTAGG(operation || ' ' || options || ' ' || object_name, ' + ') WITHIN GROUP (ORDER BY id) INTO l_buoc
          FROM v$sql_plan
         WHERE sql_id = l_id AND child_number = l_con
           AND operation IN ('TABLE ACCESS', 'INDEX');
        DELETE FROM tam_ket_qua WHERE ma = p_ma AND luc = '@@LUC@@';
        INSERT INTO tam_ket_qua (ma, luc, khoi, ms, so_dong, buoc, sql_id, child_number)
        VALUES (p_ma, '@@LUC@@', l_khoi, l_ms, l_dong, l_buoc, l_id, l_con);
    END;
BEGIN
    -- Tai khoan co nhieu but toan nhat, khach co 3 tai khoan, chi nhanh Cau Giay
    SELECT tk_id INTO l_tk
      FROM (SELECT bt.tk_id FROM but_toan bt JOIN tai_khoan tk ON tk.tk_id = bt.tk_id
             WHERE tk.kh_id IS NOT NULL GROUP BY bt.tk_id ORDER BY COUNT(*) DESC, bt.tk_id)
     WHERE ROWNUM = 1;
    SELECT kh_id INTO l_kh
      FROM (SELECT kh_id FROM tai_khoan WHERE kh_id IS NOT NULL GROUP BY kh_id HAVING COUNT(*) = 3 ORDER BY kh_id DESC)
     WHERE ROWNUM = 1;
    SELECT cn_id INTO l_cn FROM chi_nhanh WHERE ma_chi_nhanh = 'CN001';
    do_cau('Q1', '* FROM v_sao_ke WHERE tk_id = ' || l_tk || ' AND ngay_hach_toan BETWEEN DATE ''2026-12-10'' AND DATE ''2026-12-25'''
        || ' ORDER BY ngay_hach_toan DESC, gd_id DESC, dong DESC FETCH FIRST 20 ROWS ONLY');
    do_cau('Q2', 'so_tai_khoan, trang_thai, so_du FROM tai_khoan WHERE kh_id = ' || l_kh || ' ORDER BY trang_thai, so_tai_khoan');
    do_cau('Q3', '* FROM (SELECT tk_id, so_tai_khoan, so_du FROM tai_khoan WHERE CASE WHEN trang_thai = ''HOAT_DONG'' THEN cn_id END = '
        || l_cn || ' ORDER BY so_tai_khoan) WHERE ROWNUM <= 20');
    do_cau('Q4', '* FROM v_tong_hop_ngay WHERE ngay_hach_toan = DATE ''2026-12-15''');
    do_cau('Q5', 'NVL(SUM(gd.so_tien), 0) FROM giao_dich gd WHERE gd.ngay_hach_toan = DATE ''2026-12-15'''
        || ' AND gd.loai_gd IN (''CHUYEN_TIEN'', ''RUT_TIEN'') AND gd.trang_thai = ''THANH_CONG'''
        || ' AND EXISTS (SELECT 1 FROM but_toan bt WHERE bt.gd_id = gd.gd_id AND bt.tk_id = ' || l_tk || ' AND bt.loai_but_toan = ''NO'')');
    do_cau('Q6', '* FROM (SELECT nk_id, khoa_ban_ghi, hanh_dong, nguoi_thuc_hien, thoi_gian FROM nhat_ky_kiem_toan'
        || ' WHERE ten_bang = ''TAI_KHOAN'' AND thoi_gian >= TIMESTAMP ''2026-12-15 09:00:00'' AND thoi_gian < TIMESTAMP ''2026-12-15 10:00:00'''
        || ' ORDER BY thoi_gian DESC) WHERE ROWNUM <= 20');
    COMMIT;
END;
/
SET HEADING OFF
SET PAGESIZE 0
SET LINESIZE 180
SET TRIMOUT ON
SELECT p.plan_table_output
  FROM (SELECT ma, sql_id, child_number FROM tam_ket_qua WHERE luc = '@@LUC@@') q,
       TABLE(DBMS_XPLAN.DISPLAY_CURSOR(q.sql_id, q.child_number, 'ALLSTATS LAST -PREDICATE -NOTE')) p;
SQL
}
chay <<'SQL'
SET FEEDBACK OFF
BEGIN
    FOR r IN (SELECT index_name FROM user_indexes
               WHERE index_name IN ('IDX_BUT_TOAN_TK_ID_GD_ID', 'IDX_TAI_KHOAN_KH_ID_TRANG_THAI_SO_TAI_KHOAN_SO_DU',
                                    'IDX_TAI_KHOAN_CN_ID_HOAT_DONG', 'IDX_GIAO_DICH_NGAY_HACH_TOAN_LOAI_GD',
                                    'IDX_NHAT_KY_KIEM_TOAN_TEN_BANG_THOI_GIAN')) LOOP
        EXECUTE IMMEDIATE 'DROP INDEX ' || r.index_name;
    END LOOP;
END;
/
CREATE TABLE tam_ket_qua (ma VARCHAR2(5), luc VARCHAR2(10), khoi NUMBER, ms NUMBER, so_dong NUMBER, buoc VARCHAR2(4000),
                          sql_id VARCHAR2(13), child_number NUMBER);
SQL
echo "--- Ke hoach TRUOC khi co chi muc"
do_luong truoc
echo "--- Tao 5 chi muc"
chay <<'SQL'
SET FEEDBACK ON
CREATE INDEX IF NOT EXISTS idx_but_toan_tk_id_gd_id ON but_toan (tk_id, gd_id);
CREATE INDEX IF NOT EXISTS idx_tai_khoan_kh_id_trang_thai_so_tai_khoan_so_du ON tai_khoan (kh_id, trang_thai, so_tai_khoan, so_du);
CREATE INDEX IF NOT EXISTS idx_tai_khoan_cn_id_hoat_dong ON tai_khoan (CASE WHEN trang_thai = 'HOAT_DONG' THEN cn_id END, so_tai_khoan);
CREATE INDEX IF NOT EXISTS idx_giao_dich_ngay_hach_toan_loai_gd ON giao_dich (ngay_hach_toan, loai_gd);
CREATE INDEX IF NOT EXISTS idx_nhat_ky_kiem_toan_ten_bang_thoi_gian ON nhat_ky_kiem_toan (ten_bang, thoi_gian);
SQL
echo "--- Ke hoach SAU khi co chi muc"
do_luong sau

echo "=== PHAN 3: ket qua"
grep -m1 'model name' /proc/cpuinfo; free -h | sed -n 2p
chay <<'SQL'
SET FEEDBACK OFF
SET HEADING OFF
SET PAGESIZE 0
SET LINESIZE 200
SET SERVEROUTPUT ON SIZE UNLIMITED
SELECT RPAD('Khach hang ' || (SELECT COUNT(*) FROM khach_hang), 24) || RPAD('Tai khoan ' || (SELECT COUNT(*) FROM tai_khoan), 24)
       || RPAD('Giao dich ' || (SELECT COUNT(*) FROM giao_dich), 24) || RPAD('But toan ' || (SELECT COUNT(*) FROM but_toan), 24)
       || 'Nhat ky ' || (SELECT COUNT(*) FROM nhat_ky_kiem_toan) FROM dual;
SELECT RPAD('Truy van', 38) || LPAD('Khoi doc truoc', 15) || LPAD('sau', 8) || LPAD('ms truoc', 12) || LPAD('sau', 9) || LPAD('So dong', 10) FROM dual;
SELECT RPAD(t.ma || ' ' || CASE t.ma WHEN 'Q1' THEN 'Sao ke mot tai khoan' WHEN 'Q2' THEN 'Tai khoan cua mot khach'
                 WHEN 'Q3' THEN 'Tai khoan hoat dong o chi nhanh' WHEN 'Q4' THEN 'Bao cao mot ngay'
                 WHEN 'Q5' THEN 'Han muc da dung trong ngay' ELSE 'Tra nhat ky trong mot gio' END, 38)
       || LPAD(t.khoi, 15) || LPAD(s.khoi, 8) || LPAD(TO_CHAR(t.ms, 'FM99990.00'), 12) || LPAD(TO_CHAR(s.ms, 'FM99990.00'), 9)
       || LPAD(t.so_dong || CASE WHEN t.so_dong <> s.so_dong THEN ' <> ' || s.so_dong END, 10)
  FROM tam_ket_qua t JOIN tam_ket_qua s ON s.ma = t.ma AND s.luc = 'sau'
 WHERE t.luc = 'truoc'
 ORDER BY t.ma;
SELECT ma || ' sau: ' || SUBSTR(buoc, 1, 185) FROM tam_ket_qua WHERE luc = 'sau' ORDER BY ma;
DECLARE
    rc SYS_REFCURSOR;
    l_ma VARCHAR2(1); l_gd NUMBER; l_tk NUMBER; l_cn NUMBER; l_ngay DATE; l_dung NUMBER; l_ghi NUMBER; l_mo_ta VARCHAR2(200);
    l_kt NUMBER;
    l_n NUMBER := 0;
    l_co NUMBER;
    l_tong NUMBER;
    l_bd NUMBER := DBMS_UTILITY.GET_TIME;
BEGIN
    SELECT COUNT(*) INTO l_co FROM user_source WHERE name = 'PKG_BAO_CAO' AND type = 'PACKAGE BODY' AND text LIKE '%gd_tong AS (%';
    IF l_co = 0 THEN
        DBMS_OUTPUT.PUT_LINE('Doi soat: chua co doi_soat, can PKG_BAO_CAO ban that');
        RETURN;
    END IF;
    SELECT nd_id INTO l_kt FROM nguoi_dung WHERE ten_dang_nhap = 'cuong.le';
    pkg_auth.dat_phien(l_kt);
    pkg_bao_cao.doi_soat(NULL, rc);
    LOOP
        FETCH rc INTO l_ma, l_gd, l_tk, l_cn, l_ngay, l_dung, l_ghi, l_mo_ta;
        EXIT WHEN rc%NOTFOUND;
        l_n := l_n + 1;
        IF l_n <= 5 THEN
            DBMS_OUTPUT.PUT_LINE('   ' || l_ma || ' gd=' || l_gd || ' tk=' || l_tk || ' | ' || l_mo_ta);
        END IF;
    END LOOP;
    CLOSE rc;
    l_tong := pkg_bao_cao.tong_so_du_he_thong;
    DBMS_OUTPUT.PUT_LINE('Doi soat toan bo du lieu: ' || CASE WHEN l_n = 0 THEN 'CAN' ELSE 'LECH ' || l_n || ' dong' END
        || ', tong so du ' || l_tong || ', mat ' || TO_CHAR((DBMS_UTILITY.GET_TIME - l_bd) / 100, 'FM9990.0') || ' giay');
    pkg_auth.xoa_phien;
END;
/
SQL
# Chi muc ham cho tai khoan dang hoat dong chi tao de do, khong nam trong changelog (ly do o README.md)
chay <<'SQL'
SET FEEDBACK OFF
BEGIN
    FOR r IN (SELECT index_name FROM user_indexes WHERE index_name = 'IDX_TAI_KHOAN_CN_ID_HOAT_DONG') LOOP
        EXECUTE IMMEDIATE 'DROP INDEX ' || r.index_name;
    END LOOP;
END;
/
SQL
