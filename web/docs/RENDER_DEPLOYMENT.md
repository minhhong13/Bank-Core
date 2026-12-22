# Triển khai Cloudflare Pages và Render

## Điều kiện kết nối

Server Oracle của TV1 phải hoạt động và cho phép thiết bị Render tham gia mạng Tailscale. Quản trị viên cần giới hạn quyền của thiết bị vào đúng server và cổng Oracle. Chỉ sử dụng cơ sở dữ liệu phát triển được phép dùng cho bản chia sẻ.

`Dockerfile.render` khởi động Tailscale ở chế độ userspace và cung cấp SOCKS5 tại `127.0.0.1:1055`. Backend chỉ sử dụng proxy khi có `ORACLE_SOCKS_HOST`. Khóa xác thực Tailscale phải được cấp qua kho bí mật của Render. Khóa tái sử dụng cho thiết bị ephemeral cần được xoay vòng trước khi hết hạn.

## Backend trên Render

Tạo Web Service từ nhánh GitHub chứa dự án. Chọn Docker, root directory `backend`, Dockerfile path `./Dockerfile.render` và health check `/actuator/health`.

Đặt các biến sau trong Environment. Các giá trị bí mật được nhập trực tiếp tại Render.

| Biến | Giá trị |
| --- | --- |
| `SERVER_ADDRESS` | `0.0.0.0` |
| `SERVER_PORT` | `10000` |
| `ORACLE_HOST` | IP Tailscale của server Oracle |
| `ORACLE_PORT` | `1521` hoặc cổng được TV1 cấp |
| `ORACLE_SERVICE` | Service được TV1 cấp |
| `ORACLE_USERNAME` | `DT08_APP` cho chế độ nghiệp vụ |
| `ORACLE_PASSWORD` | Mật khẩu được cấp |
| `ORACLE_SOCKS_HOST` | `127.0.0.1` |
| `TS_AUTHKEY` | Khóa Tailscale được cấp riêng |
| `JWT_HMAC_SECRET_B64` | Khóa ngẫu nhiên tối thiểu 32 byte, mã hóa Base64 |
| `BANK_ORACLE_ACCESS_MODE` | `app` |
| `BANK_READ_API_MODE` | `oracle` |
| `BANK_ORACLE_PACKAGE_EXECUTE_ENABLED` | `true` khi TV1 đã duyệt |
| `BANK_ORACLE_AUTH_LOG_ENABLED` | `true` khi TV1 duyệt ghi lịch sử đăng nhập |
| `BANK_ORACLE_WRITE_ENABLED` | `true` khi TV1 đã duyệt |
| `WEB_ALLOWED_ORIGINS` | Origin HTTPS chính xác của Cloudflare Pages |

Không kích hoạt Spring profile `app` trên Render. Profile này đọc file `.env.app` cục bộ, còn Render cung cấp cấu hình qua môi trường.

## Web trên Cloudflare Pages

Kết nối repository, chọn nhánh triển khai, root directory `web`, build command `npm run build` và output directory `dist`.

Đặt `VITE_DATA_SOURCE=api`, `VITE_API_BASE_URL=https://<backend>.onrender.com/api/v1` và `VITE_ORACLE_OPERATIONS_ENABLED=true` khi quyền nghiệp vụ đã được duyệt. Đặt origin Pages tương ứng trong `WEB_ALLOWED_ORIGINS` của Render và triển khai lại.

Kiểm tra `/actuator/health` trên Render, sau đó đăng nhập web bằng tài khoản thử nghiệm được cấp. Chưa xác minh triển khai cloud cho đến khi kết nối Tailscale và Oracle hoạt động.
