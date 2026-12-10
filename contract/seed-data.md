# Dữ liệu seed DT08

TV1 ban hành. Đây là bộ dữ liệu cố định dùng chung cho CSDL thật, mock của backend và thân stub package. Cả ba người dùng đúng bộ này. Cần thêm hay đổi thì đề nghị TV1, không tự sửa.

- **CSDL:** nạp bằng changeset `20261210-21-du-lieu-khoi-tao` (mọi môi trường) và `20261210-22-du-lieu-demo` (`context:demo`). Hai changeset và file này khớp nhau từng con số. Muốn đổi dữ liệu thì viết changeset mới rồi cập nhật file này.
- **Ngày bắt đầu hoạt động:** 2026-12-01, ngày của các giao dịch CAP_QUY. Chốt sổ (UC19) chạy lần lượt từ ngày này (BR22).
- **Mật khẩu demo:** `Demo1234` cho cả 4 người dùng, lưu dạng bcrypt `$2a$10$`. Chỉ dùng cho môi trường học tập.
- **Định danh:** dùng số tài khoản, tên đăng nhập, số CCCD, mã chi nhánh. Cột id dự kiến là số Oracle sinh khi nạp vào CSDL mới; dùng để thử nhanh, không ghi cứng trong code.

## Chi nhánh

| cn_id dự kiến | Mã | Tên | Cấp trên | Địa chỉ |
|---|---|---|---|---|
| 1 | HSO01 | Hội sở chính | — (hội sở) | Hoàn Kiếm, Hà Nội |
| 2 | CN001 | Chi nhánh Cầu Giấy | HSO01 | Cầu Giấy, Hà Nội |
| 3 | CN002 | Chi nhánh Đống Đa | HSO01 | Đống Đa, Hà Nội |

## Người dùng

| nd_id dự kiến | Tên đăng nhập | Vai trò | Là | Chi nhánh | Phần |
|---|---|---|---|---|---|
| 1 | `dung.pham` | QUAN_TRI (Quản trị) | Nhân viên NV0001 – Phạm Thị Dung | HSO01 | khởi tạo |
| 2 | `binh.tran` | GIAO_DICH_VIEN (Giao dịch viên) | Nhân viên NV0002 – Trần Thị Bình | CN001 | demo |
| 3 | `cuong.le` | KIEM_TOAN_VIEN (Kiểm toán viên) | Nhân viên NV0003 – Lê Văn Cường | HSO01 | demo |
| 4 | `an.nguyen` | KHACH_HANG (Khách hàng) | Khách hàng Nguyễn Văn An | CN001 | demo |

Thứ tự nạp người dùng: `dung.pham` ở changeset khởi tạo, ba người còn lại ở changeset demo.

## Khách hàng

| kh_id dự kiến | Họ tên | CCCD | Ngày sinh | Điện thoại | Email | Chi nhánh quản lý |
|---|---|---|---|---|---|---|
| 1 | Nguyễn Văn An | 001099000123 | 1999-05-20 | 0900000001 | an@example.com | CN001 |
| 2 | Trần Thị Hoa | 001198000456 | 1998-08-15 | 0900000002 | hoa@example.com | CN001 |
| 3 | Lê Minh Khang | 001200000789 | 2000-01-10 | 0900000003 | khang@example.com | CN001 |
| 4 | Phạm Thu Trang | 001197001234 | 1997-11-02 | 0900000004 | trang@example.com | CN002 |
| 5 | Hoàng Đức Minh | 001095005678 | 1995-03-25 | 0900000005 | minh@example.com | CN002 |

## Tài khoản

Số dư là số dư sau các giao dịch mẫu bên dưới, chưa có lãi. Tài khoản nội bộ được âm theo quy ước Có cộng, Nợ trừ (BR17).

| tk_id dự kiến | Số tài khoản | Chủ / mục đích | Loại | Chi nhánh | Ngày mở | Số dư (₫) |
|---|---|---|---|---|---|---|
| 1 | 9001000001 | Quỹ tiền mặt | Nội bộ | HSO01 | 2026-12-01 07:00 | −2.000.000.000 |
| 2 | 9001000002 | Thu phí | Nội bộ | HSO01 | 2026-12-01 07:00 | 0 |
| 3 | 9001000003 | Chi lãi | Nội bộ | HSO01 | 2026-12-01 07:00 | 0 |
| 4 | 9001000004 | Nguồn vốn | Nội bộ | HSO01 | 2026-12-01 07:00 | 4.000.000.000 |
| 5 | 9002000001 | Quỹ tiền mặt | Nội bộ | CN001 | 2026-12-01 07:00 | −1.107.500.000 |
| 6 | 9003000001 | Quỹ tiền mặt | Nội bộ | CN002 | 2026-12-01 07:00 | −1.000.000.000 |
| 7 | 1002000001 | Nguyễn Văn An | Thanh toán | CN001 | 2026-12-01 08:30 | 18.000.000 |
| 8 | 1002000002 | Trần Thị Hoa | Thanh toán | CN001 | 2026-12-01 08:35 | 13.500.000 |
| 9 | 1002000003 | Lê Minh Khang | Thanh toán | CN001 | 2026-12-01 08:40 | 6.000.000 |
| 10 | 1003000001 | Phạm Thu Trang | Thanh toán | CN002 | 2026-12-01 08:45 | 32.000.000 |
| 11 | 1003000002 | Hoàng Đức Minh | Thanh toán | CN002 | 2026-12-01 08:50 | 8.000.000 |
| 12 | 2002000001 | Nguyễn Văn An | Tiết kiệm 1 tháng | CN001 | 2026-12-01 09:30 | 10.000.000 |
| 13 | 2002000002 | Trần Thị Hoa | Tiết kiệm 6 tháng | CN001 | 2026-12-02 10:00 | 20.000.000 |

Tiết kiệm (chốt lãi suất khi mở theo BR19, lãi đơn theo ngày theo BR11):

| Số tài khoản | Kỳ hạn | Lãi suất năm | Tiền gửi ban đầu | Ngày đáo hạn |
|---|---|---|---|---|
| 2002000001 | 1 tháng | 3.00 % | 10.000.000 | 2027-01-01 |
| 2002000002 | 6 tháng | 5.50 % | 20.000.000 | 2027-06-02 |

Tồn quỹ tiền mặt (= số dư tài khoản quỹ đổi dấu, BR20): HSO01 2.000.000.000 ₫, CN001 1.107.500.000 ₫, CN002 1.000.000.000 ₫.

Tổng số dư toàn hệ thống: **0** (BR17).

## Giao dịch mẫu

| gd_id dự kiến | Mã tham chiếu | Ngày hạch toán | Loại | Số tiền (₫) | Nợ | Có | Người thực hiện | Nơi |
|---|---|---|---|---|---|---|---|---|
| 1 | `CAPQUY-20261201-HSO01` | 2026-12-01 | CAP_QUY | 2.000.000.000 | 9001000001 | 9001000004 | dung.pham | hệ thống |
| 2 | `CAPQUY-20261201-CN001` | 2026-12-01 | CAP_QUY | 1.000.000.000 | 9002000001 | 9001000004 | dung.pham | hệ thống |
| 3 | `CAPQUY-20261201-CN002` | 2026-12-01 | CAP_QUY | 1.000.000.000 | 9003000001 | 9001000004 | dung.pham | hệ thống |
| 4 | `00000000-0000-4000-8000-000000000001` | 2026-12-01 | NAP_TIEN | 20.000.000 | 9002000001 | 1002000001 | binh.tran | CN001 |
| 5 | `00000000-0000-4000-8000-000000000002` | 2026-12-01 | NAP_TIEN | 15.000.000 | 9002000001 | 1002000002 | binh.tran | CN001 |
| 6 | `00000000-0000-4000-8000-000000000003` | 2026-12-01 | NAP_TIEN | 5.000.000 | 9002000001 | 1002000003 | binh.tran | CN001 |
| 7 | `00000000-0000-4000-8000-000000000004` | 2026-12-01 | NAP_TIEN | 30.000.000 | 9002000001 | 1003000001 | binh.tran | CN001 |
| 8 | `00000000-0000-4000-8000-000000000005` | 2026-12-01 | NAP_TIEN | 8.000.000 | 9002000001 | 1003000002 | binh.tran | CN001 |
| 9 | `00000000-0000-4000-8000-000000000006` | 2026-12-01 | NAP_TIEN | 10.000.000 | 9002000001 | 2002000001 | binh.tran | CN001 |
| 10 | `00000000-0000-4000-8000-000000000007` | 2026-12-02 | NAP_TIEN | 20.000.000 | 9002000001 | 2002000002 | binh.tran | CN001 |
| 11 | `00000000-0000-4000-8000-000000000008` | 2026-12-02 | CHUYEN_TIEN | 2.000.000 | 1002000001 | 1003000001 | an.nguyen | app |
| 12 | `00000000-0000-4000-8000-000000000009` | 2026-12-03 | CHUYEN_TIEN | 1.500.000 | 1002000002 | 1002000003 | binh.tran | CN001 |
| 13 | `00000000-0000-4000-8000-000000000010` | 2026-12-03 | RUT_TIEN | 500.000 | 1002000003 | 9002000001 | binh.tran | CN001 |

Mã tham chiếu `CAPQUY-...` dành cho giao dịch hệ thống (BR04). Giao dịch demo dùng UUID cố định `00000000-0000-4000-8000-0000000000NN`, nên client không được sinh trùng các mã này.

## Quy ước số tài khoản

10 chữ số: **1 chữ số loại** (1 thanh toán, 2 tiết kiệm, 9 nội bộ) + **3 chữ số cn_id** + **6 chữ số thứ tự** trong chi nhánh và loại đó. Ví dụ 1002000001 là tài khoản thanh toán đầu tiên của chi nhánh cn_id 2 (CN001). `PKG_TAI_KHOAN.mo_tai_khoan` sinh số theo đúng quy ước này.

## Giá trị đặc biệt cho stub (M1)

Thân stub trả dữ liệu cố định lấy từ file này, cộng hai giá trị để backend thử phần đổi mã lỗi trước khi có logic thật:

- Số tiền **999999999** → `-20001 INSUFFICIENT_FUNDS`.
- Tài khoản không tồn tại (tk_id **0**, số tài khoản **0000000000**) → `-20005 ACCOUNT_NOT_FOUND`.
