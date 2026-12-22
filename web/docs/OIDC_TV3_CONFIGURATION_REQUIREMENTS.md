# Cấu hình OIDC cần TV3 bàn giao

## Thông tin cần xác nhận

| Mục | Yêu cầu |
| --- | --- |
| Issuer | URL HTTPS chính xác, gồm đường dẫn và dấu gạch cuối nếu có. Phải trùng `iss` của access token, issuer trong discovery và chính sách chi nhánh. |
| Client | Client ID của ứng dụng Web công khai, Authorization Code + PKCE S256, không dùng client secret trong trình duyệt. |
| Audience | Audience của API Backend. Xác nhận scope hoặc cấu hình tại IdP để access token có `aud` này. |
| Khóa | Một trong JWKS URI, discovery URL hoặc file PEM public key. Ưu tiên JWKS để xoay khóa. Discovery phải trả đúng issuer và `jwks_uri`. |
| Token | Access token JWT ký RS256, header `typ` là `at+jwt` hoặc `application/at+jwt`, có `iss`, `aud`, `sub`, `exp`. Xác nhận thời hạn, độ lệch đồng hồ, xoay khóa và thu hồi. |
| Danh tính | `sub` ổn định và duy nhất trong issuer. Bàn giao ánh xạ đã duyệt sang vai trò và chi nhánh cho TV1/TV2. |
| Vai trò | Xác nhận claim và giá trị kiểm toán nếu IdP có phát. Chính sách máy chủ vẫn quyết định quyền báo cáo. Claim tùy chọn là tên trường cấp cao nhất, giá trị chuỗi hoặc phần tử trong mảng. |
| Redirect | Đăng ký chính xác `<WEB_ORIGIN>/read-only/callback` và các origin Web được phép. |
| Logout | Xác nhận hỗ trợ RP-initiated logout, đăng ký `<WEB_ORIGIN>/read-only/logout-callback` nếu bật. Xác nhận hành vi thu hồi phiên và giới hạn của token đã phát. |

## Biến cấu hình

Backend đặt `BANK_READ_ONLY_ISSUER`, `BANK_READ_ONLY_AUDIENCE` và đúng một trong `BANK_READ_ONLY_JWKS_URI`, `BANK_READ_ONLY_DISCOVERY_URI`, `BANK_READ_ONLY_PUBLIC_KEY_FILE`. URI phải dùng HTTPS, HTTP chỉ dành cho loopback khi kiểm thử cục bộ. File PEM, nếu dùng, phải là đường dẫn tuyệt đối đến khóa công khai RSA ít nhất 2048 bit.

Tùy chọn đặt đồng thời `BANK_READ_ONLY_ROLE_CLAIM` và `BANK_READ_ONLY_AUDITOR_ROLE_VALUE` để kiểm tra thêm claim vai trò. Nếu không đặt cả hai, vai trò đến từ chính sách đã duyệt phía máy chủ.

Web build với `VITE_DATA_SOURCE=api`, `VITE_READ_ONLY_OIDC=true`, `VITE_API_BASE_URL` trỏ tới `/api/v1` của Backend, `VITE_READ_ONLY_OIDC_AUTHORITY` bằng issuer, `VITE_READ_ONLY_OIDC_CLIENT_ID` và `VITE_READ_ONLY_OIDC_SCOPE` chứa `openid` cùng scope API do TV3 cấp. Nếu IdP yêu cầu tham số resource, đặt `VITE_READ_ONLY_OIDC_RESOURCE` bằng URL HTTPS do TV3 xác nhận. Chỉ bật `VITE_READ_ONLY_OIDC_END_SESSION=true` khi đã đăng ký logout. Biến Vite được đóng vào bản build.

Đặt `WEB_ALLOWED_ORIGINS` đúng origin đã duyệt. Backend chỉ bật `BANK_READ_ONLY_REPORTS_ENABLED=true` khi đã cấp chính sách hợp lệ theo [yêu cầu phạm vi](ORACLE_BRANCH_SCOPE_TV1_REQUIREMENTS.md). Giữ các cờ ghi và thực thi package ở `false`. Không đưa mật khẩu Oracle, khóa riêng, client secret hoặc token vào Git hay biến Vite.

OIDC hiện bảo vệ riêng `/api/v1/read-only/**`. Các API nghiệp vụ cũ vẫn dùng cơ chế JWT và phiên Oracle riêng. Chưa chuyển các API đó sang OIDC vì chưa có ánh xạ `ND_ID`, chính sách phiên và quyền Oracle được duyệt. Bộ kiểm thử dùng khóa và danh tính tạm thời trong môi trường thử, không cấp tài khoản thật.

## Kiểm thử sau bàn giao

Kiểm tra đăng nhập và callback PKCE, token hết hạn, sai issuer/audience/chữ ký, khóa xoay vòng, quyền bị từ chối và logout. Kiểm tra cả phiên tại IdP sau logout. API dùng JWT stateless, không có kiểm tra thu hồi tức thời tại IdP; TV3 cần chốt thời hạn token và phương án thu hồi nếu yêu cầu cao hơn.
