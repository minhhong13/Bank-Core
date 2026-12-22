# Vận hành phạm vi đọc đã được phê duyệt

Thực hiện ngoài repository bằng PowerShell 7. Chỉ người vận hành được ủy quyền mới được ghi bundle và nhật ký. Không đưa mapping, khóa riêng, token hoặc thông tin định danh thật vào Git. Backend chỉ cần quyền đọc bundle và khóa công khai.

## Chuẩn bị

1. Nhận JSON cuối cùng, chữ ký nhị phân tách rời, khóa công khai và dấu SHA-256 của khóa qua kênh tin cậy độc lập. Xác nhận issuer, subject, nhân viên, vai trò, danh sách chi nhánh, báo cáo, thời hạn và các quyết định nguồn. Xem [README](README.md) cho từng phiên bản schema.
2. Đặt các biến dưới đây từ cấu hình được quản lý trong phiên vận hành. Đường dẫn bundle, nhật ký, khóa và đầu vào phải ở ngoài repository. Thư mục đầu ra và nhật ký phải tồn tại với quyền phù hợp.

~~~powershell
# Các biến đường dẫn và dấu khóa lấy từ hồ sơ phê duyệt đã xác minh.
$env:BANK_READ_ONLY_ISSUER = $Issuer
$env:BANK_READ_ONLY_APPROVAL_PUBLIC_KEY_FILE = $PublicKeyPath
$env:BANK_READ_ONLY_APPROVAL_KEY_SHA256 = $VerifiedFingerprint
$env:BANK_READ_ONLY_POLICY_FILE = $BundlePath
~~~

## Xác minh và kích hoạt

Từ thư mục gốc, sau khi build Backend bằng `mvn package` trong `backend/`.

~~~powershell
.\backend\tools\branch-scope.ps1 fingerprint --key $PublicKeyPath
# Đối chiếu kết quả với dấu nhận qua kênh độc lập trước khi tiếp tục.
.\backend\tools\branch-scope.ps1 validate --mapping $ApprovedJsonPath --signature $SignaturePath
.\backend\tools\branch-scope.ps1 activate --mapping $ApprovedJsonPath --signature $SignaturePath --output $BundlePath --audit $AuditPath
~~~

`validate` kiểm tra chữ ký, issuer, thời hạn và cấu trúc mà không kích hoạt. `activate` xác minh lại và ghi nhật ký. Nếu trả mã 3 hoặc nhật ký có `PREPARED` mà thiếu kết quả cuối, cô lập bundle và đối soát với người quản trị. Không tự bỏ bước kiểm tra chữ ký.

Khởi động `./infra/keycloak/run-backend.ps1 -ApprovedPolicyFile $BundlePath -ApprovalPublicKeyFile $PublicKeyPath -ApprovalKeySha256 $VerifiedFingerprint`, rồi `./infra/keycloak/run-web.ps1`. Kiểm tra `/session` bằng phiên OIDC thật, báo cáo trong phạm vi, chi nhánh ngoài phạm vi và mã báo cáo chưa cấp. Trường hợp bị từ chối phải trả 403. Kiểm tra hàng Oracle trên Web và đối chiếu SELECT có cùng phạm vi trước khi nghiệm thu.

## Thu hồi và khôi phục

Nhận bản thay thế đã ký và còn hiệu lực, kiểm tra rồi kích hoạt qua cùng công cụ. Backend kiểm tra lại bundle mỗi yêu cầu. Khi cần ngắt toàn bộ, cô lập bundle theo quy trình vận hành hoặc vô hiệu cấu hình và khởi động lại Backend. Xác nhận các yêu cầu tiếp theo trả 403. Bản cũ còn chữ ký và thời hạn có thể được phát lại nếu kẻ khác có quyền ghi bundle, nên giới hạn quyền ghi, lưu lịch sử phiên bản bên ngoài và dùng thời hạn ngắn. Chỉ khôi phục bản còn được phê duyệt qua `validate` và `activate`.

## Chẩn đoán 403

Log trạng thái bundle chỉ ghi lúc chuyển trạng thái. Khi cần, bật DEBUG riêng cho `vn.bankcore.readonly.ReadOnlyReportPolicy` để thấy mã lý do từ chối cố định. Log không chứa subject, mã chi nhánh, token hoặc nội dung mapping. Kiểm tra trong hệ thống quản lý log được bảo vệ và tắt DEBUG sau khi xử lý. HTTP 403 vẫn giữ nguyên cho mọi trường hợp từ chối.
