# Keycloak local cho Bank-Core

Yêu cầu Docker Desktop, PowerShell 7, Java, Maven, Node.js và Chrome cho kiểm thử trình duyệt. Các cổng chỉ lắng nghe trên loopback. Cấu hình này dành cho phát triển local.

## Chạy

Từ thư mục gốc dự án, mở ba cửa sổ PowerShell 7.

1. Chạy `./infra/keycloak/start.ps1` để khởi động Keycloak và tạo tài khoản phát triển riêng. Tài khoản được lưu trong `infra/keycloak/local/users.json`, chỉ mở trên máy của bạn. Thư mục này được Git bỏ qua.
2. Chạy `./infra/keycloak/run-backend.ps1` sau khi build Backend bằng `mvn package` trong `backend/`. Backend dùng cấu hình Oracle hiện có và chỉ bật luồng đọc. Không có chính sách đã duyệt thì mọi truy cập dữ liệu bị từ chối.
3. Chạy `./infra/keycloak/run-web.ps1`. Mở http://127.0.0.1:5173/ và chọn đăng nhập báo cáo. Dùng tài khoản phát triển từ tệp local ở bước 1.

Backend, Web và hai công cụ kiểm thử mặc định đọc cổng từ `local-stack.json`, hiện là **8082**. Cổng này dùng cấu hình OIDC chỉ đọc của `run-backend.ps1`. Web kiểm tra HTTP 401 cùng mã `AUTH_FAILED` từ `/api/v1/read-only/identity` và trạng thái liveness trước khi khởi động. HTTP 503 cần kiểm tra cấu hình của tiến trình đang nghe cổng. Không dừng tiến trình không rõ nguồn gốc.

Nếu cần cổng khác, truyền cùng cổng cho `run-backend.ps1 -Port <cổng>` và `run-web.ps1 -BackendPort <cổng>`, đặt `BANKCORE_LOCAL_BACKEND_PORT` cho công cụ kiểm thử rồi khởi động lại Vite. Cấu hình cổng không tự cấp phạm vi đọc.

Lần đầu, cài thư viện Web bằng `npm ci` trong `web/`. Để kiểm tra đăng nhập, JWT, từ chối phạm vi và đăng xuất với các tài khoản local, chạy `node infra/keycloak/verify-local.mjs` khi cả ba dịch vụ đang chạy.

Chạy `node infra/keycloak/verify-login-redirect.mjs` để kiểm tra thêm chuyển hướng, tải lại, đăng xuất, callback sai trạng thái và token bị sửa. Kiểm thử hết hạn phiên sử dụng đồng hồ trình duyệt mô phỏng. Khi dùng cổng Backend khác, đặt `BANKCORE_LOCAL_BACKEND_PORT` như hướng dẫn trên.

## Cấp phạm vi đọc sau khi được phê duyệt

Thực hiện quy trình ký và nhập tại [hướng dẫn quyền theo chi nhánh](../../backend/branch-scope/README.md). Chỉ dùng bundle đã xác minh chữ ký ngoài Git. Khởi động bằng `./infra/keycloak/run-backend.ps1 -ApprovedPolicyFile $BundlePath -ApprovalPublicKeyFile $PublicKeyPath -ApprovalKeySha256 $VerifiedFingerprint`. Tệp JSON chính sách cũ không có chữ ký sẽ bị từ chối.

Sau khi có chính sách hợp lệ, chạy `node infra/keycloak/verify-local.mjs --approved-e2e` để kiểm tra báo cáo với bản ghi Oracle thật. Nếu view không có bản ghi trong phạm vi được cấp, kiểm thử này chưa đủ bằng chứng E2E.

## Dữ liệu local

Bootstrap và thông tin tài khoản nằm trong `infra/keycloak/local/`, được bỏ qua bởi Git. Hãy giới hạn quyền đọc thư mục này trên máy. Quản trị viên Docker có thể xem biến môi trường của container. Script không đổi mật khẩu tài khoản đã tồn tại. Khi realm đã tồn tại, Keycloak không nhập đè realm từ tệp mẫu.

Để dừng Keycloak mà giữ dữ liệu, chạy `docker compose --env-file infra/keycloak/local/bootstrap.env -f infra/keycloak/compose.yaml stop`. Dừng Web và Backend bằng Ctrl+C trong từng cửa sổ.

JWT truy cập đã phát hành có thể còn hợp lệ đến khi hết hạn sau khi đăng xuất. Realm local đặt thời hạn ngắn; thu hồi tức thì cần cơ chế kiểm tra thu hồi phía Backend được thiết kế riêng.
