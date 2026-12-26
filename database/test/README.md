# Kiểm thử CSDL

Mọi script chạy trên Oracle thật, chỉ trên DT08DEV: tự dừng nếu kết nối vào CSDL khác. Chạy trên máy chủ Oracle, đọc mật khẩu từ `/opt/dt08-db/.env`.

| Script | Nội dung | Số kiểm tra |
|---|---|---|
| `kiem_tra_tinh_lai.sh` | Tính lãi tiết kiệm (UC19 giai đoạn 1, BR11) | 23 |
| `kiem_tra_chot_so.sh` | Chốt sổ cuối ngày (UC19, BR22) | 38 |
| `kiem_tra_doi_soat.sh` | Đối soát (UC15), có TC13, TC17, TC20 | 36 |
| `kich_ban_deadlock.sh` | Deadlock bằng hai phiên và cách sửa (mục 1.3, BR08), TC01 | 8 |
| `kiem_tra_tinh_huong_bien.sh` | TC02 đến TC20 ở mức CSDL và 10 ca vi phạm ràng buộc | 39 |

Tổng cộng 144 kiểm tra.

Hai script `kich_ban_deadlock.sh` và `kiem_tra_tinh_huong_bien.sh` cần dữ liệu lớn: chạy `../explain/nap_va_do.sh` trước.

## Deadlock: gõ tay trên hai cửa sổ SQL*Plus

Lệnh khóa: `SELECT so_du FROM tai_khoan WHERE so_tai_khoan = '<số tài khoản>' FOR UPDATE;`. Chỉ khóa rồi trả lại, không đổi dữ liệu.

**Làm sai, khóa ngược thứ tự:**

1. Cửa sổ 1 khóa `1002000001`.
2. Cửa sổ 2 khóa `1002000002`.
3. Cửa sổ 1 khóa `1002000002`: đứng chờ.
4. Cửa sổ 2 khóa `1002000001`: vài giây sau một cửa sổ báo ORA-00060.
5. `ROLLBACK;` ở cửa sổ bị lỗi, rồi ở cửa sổ kia.

**Làm đúng, cả hai khóa theo tk_id tăng dần (BR08):**

1. Cửa sổ 1 khóa `1002000001`.
2. Cửa sổ 2 khóa `1002000001`: đứng chờ, không lỗi.
3. Cửa sổ 1 khóa `1002000002`, rồi `ROLLBACK;`.
4. Cửa sổ 2 đi tiếp: khóa `1002000002`, rồi `ROLLBACK;`.

## Tình huống biên của báo cáo

| Mã | Script |
|---|---|
| TC01 | `kich_ban_deadlock.sh` |
| TC02–TC10, TC12, TC14–TC16, TC18, TC19 | `kiem_tra_tinh_huong_bien.sh` |
| TC11, TC13, TC17, TC20 | `kiem_tra_tinh_huong_bien.sh`, chi tiết hơn ở `kiem_tra_chot_so.sh` và `kiem_tra_doi_soat.sh` |

TC16 ở đây chỉ kiểm tra `phien_ban_token` tăng; việc từ chối token cũ do backend làm nên TV3 kiểm thử qua API.
