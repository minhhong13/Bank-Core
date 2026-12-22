# Vận hành quyền đọc theo chi nhánh

Mapping chỉ có hiệu lực khi cơ quan phê duyệt ký và Backend xác minh được chữ ký. Công cụ không tạo danh tính, cấp quyền Oracle, tạo khóa phê duyệt hoặc ký thay người có thẩm quyền. Quyền JWT và phạm vi chi nhánh vẫn được kiểm tra tại Backend. Trường **employeeId** là mã đối chiếu do bên phê duyệt cung cấp, không tự suy ra ND_ID hay đặt Oracle context.

## Chuẩn bị

1. Chủ chính sách xác nhận nguồn dữ liệu, issuer và sub ổn định, mã nhân viên, từng CN_ID, báo cáo và thời hạn. Quyền cho báo cáo áp dụng cho tất cả chi nhánh trong cùng bản ghi. Không cấp nếu các quyền khác nhau theo chi nhánh mà chưa có cách biểu diễn phù hợp.
2. Cơ quan phê duyệt quản lý khóa RSA tối thiểu 2048 bit và cung cấp khóa công khai dạng PEM BEGIN PUBLIC KEY cùng dấu SHA-256 của DER SubjectPublicKeyInfo qua kênh tin cậy độc lập. Không dùng khóa ký JWT thay cho khóa phê duyệt. Giới hạn quyền sửa khóa, dấu khóa và cấu hình môi trường cho quản trị viên.
3. Build công cụ từ thư mục backend bằng mvn package. Mẫu trống nằm trong templates/ và schema tại mapping.schema.json. Giữ bản điền thật, chữ ký, bundle và nhật ký ngoài repository, trong thư mục có quyền truy cập hạn chế. Không đưa chúng vào Git.

## Chuẩn bị bản nháp

Tạo bản sao CSV hoặc JSON ở thư mục bảo mật. CSV dùng UTF-8, một dòng cho mỗi tổ hợp issuer, sub và CN_ID. Các mã báo cáo trong một ô ngăn bằng dấu gạch đứng. Các dòng của cùng một subject phải cùng mã nhân viên, vai trò và tập báo cáo. Chỉ hỗ trợ vai trò KIEM_TOAN_VIEN và mã transactions-by-day, transactions-by-branch theo API hiện tại. Không được trùng subject/chi nhánh, mã nhân viên giữa các subject hoặc mã báo cáo. CSV chỉ tạo bản nháp chưa được duyệt.

Từ thư mục gốc, thay các biến bằng đường dẫn tuyệt đối và issuer chính thức trong phiên PowerShell bảo mật.

~~~powershell
.\backend\tools\branch-scope.ps1 prepare-csv --input $CsvPath --output $DraftPath --issuer $Issuer
~~~

Công cụ từ chối ghi đè bản nháp có sẵn. Có thể điền JSON theo mẫu trực tiếp. Chủ chính sách kiểm tra toàn bộ phạm vi, bổ sung approvalReference, approvedBy, validFrom, expiresAt theo UTC ISO-8601 và contextDecision bằng EXPLICIT_BRANCH_SCOPE_FOR_V_TONG_HOP_NGAY sau khi đã phê duyệt quy tắc. Nếu cấp transactions-by-branch, cần thêm branchAggregationDecision bằng SUM_ALL_VIEW_GROUPS_INCLUDING_REVERSALS sau khi quy tắc cộng các nhóm được duyệt. Khi không cần, bỏ trường tùy chọn này.

Người có thẩm quyền ký đúng các byte UTF-8 của tệp JSON cuối cùng bằng khóa phê duyệt, thuật toán RSA PKCS#1 v1.5 với SHA-256 (SHA256withRSA). Chuyển chữ ký dạng nhị phân tách rời cho người vận hành. Mọi thay đổi định dạng tệp sau khi ký đều làm chữ ký mất hiệu lực. Công cụ không có lệnh ký.

## Xác minh và kích hoạt

### Bản chụp toàn bộ chi nhánh đã duyệt

Khi cơ quan phê duyệt xác nhận cùng một phạm vi cho tất cả các subject được liệt kê, có thể dùng mẫu `templates/mapping.full.template.json` và schema `mapping.full.schema.json` (phiên bản 2). Điền danh sách CN_ID thực tế vào `approvedBranchIds`, các mã báo cáo được duyệt vào `approvedReports` và từng `sub`, `employeeId`, `role` vào `subjects`. `ALL_APPROVED_BRANCHES` chỉ áp dụng cho danh sách đã ký, không tự cấp chi nhánh mới hoặc quyền cho mọi người dùng. Chỉ hỗ trợ vai trò KIEM_TOAN_VIEN và hai mã báo cáo đã triển khai. Nếu phạm vi mỗi người khác nhau, dùng phiên bản 1.

Phiên bản 2 yêu cầu tối đa 10.000 chi nhánh và tối đa 100.000 tổ hợp subject/chi nhánh. Khi có báo cáo theo chi nhánh, bên duyệt phải xác nhận cả quy tắc cộng các nhóm, gồm giao dịch đảo. Bản ký không chứa danh tính hoặc mã mặc định. Công cụ validate và activate xử lý cả hai phiên bản theo cùng quy trình xác minh. Không tự ký. Chi nhánh mới cần bản chụp mới được ký.

Đặt các biến môi trường từ cấu hình được quản lý trước khi chạy công cụ và Backend.

| Biến | Giá trị |
| --- | --- |
| BANK_READ_ONLY_ISSUER | Issuer chính xác của access token được chấp nhận |
| BANK_READ_ONLY_APPROVAL_PUBLIC_KEY_FILE | Đường dẫn tuyệt đối đến khóa công khai của bên phê duyệt |
| BANK_READ_ONLY_APPROVAL_KEY_SHA256 | 64 ký tự hex của SHA-256 trên DER SubjectPublicKeyInfo, đã đối chiếu qua kênh độc lập |
| BANK_READ_ONLY_POLICY_FILE | Đường dẫn tuyệt đối đến bundle đang hoạt động, chỉ quản trị viên nhập được quyền ghi |

Có thể dùng lệnh fingerprint --key $PublicKeyPath để tính dấu khóa công khai. Kết quả phải khớp dấu do bên phê duyệt cung cấp độc lập trước khi cấu hình. Không coi việc tự tính dấu khóa nhận qua kênh không tin cậy là xác minh khóa.

~~~powershell
.\backend\tools\branch-scope.ps1 fingerprint --key $PublicKeyPath
.\backend\tools\branch-scope.ps1 validate --mapping $ApprovedJsonPath --signature $SignaturePath
.\backend\tools\branch-scope.ps1 activate --mapping $ApprovedJsonPath --signature $SignaturePath --output $env:BANK_READ_ONLY_POLICY_FILE --audit $AuditPath
~~~

Lệnh validate chỉ kiểm tra chữ ký, issuer, thời hạn, cấu trúc và dữ liệu trùng. Activate lặp lại kiểm tra, chuẩn bị bản khôi phục, ghi nhật ký chuẩn bị, thay bundle bằng thao tác nguyên tử và ghi kết quả. Tệp nhật ký JSONL ghi thời gian, tài khoản hệ điều hành, mã phê duyệt và hash trước/sau. Nếu ghi nhật ký chuẩn bị thất bại, bundle không được thay. Nếu ghi kết quả sau khi thay thất bại, công cụ khôi phục bundle trước đó hoặc gỡ bundle vừa tạo khi chưa có bản trước. Nếu khôi phục thất bại, công cụ trả mã 3, giữ bản khôi phục khi có và yêu cầu quản trị viên cô lập bundle để đối soát. Sự cố hệ thống có thể để lại PREPARED thiếu ACTIVATED. Khi đó đối chiếu hash và xử lý trước khi tiếp tục.

Thư mục đầu ra và nhật ký phải tồn tại trước và có quyền truy cập phù hợp. Chỉ công cụ vận hành được ghi bundle; Backend chỉ cần quyền đọc. Chuyển nhật ký đến hệ thống lưu trữ độc lập chống sửa để phục vụ kiểm toán. Thay tệp và ghi nhật ký là hai thao tác riêng, nên cần quy trình đối soát sau sự cố.

Backend xác minh lại bundle, chữ ký và thời hạn cho mỗi lần kiểm tra quyền. Bundle mới hợp lệ có hiệu lực ở yêu cầu tiếp theo. Thiếu tệp, sai chữ ký, sai issuer, hết hạn hoặc dữ liệu không hợp lệ đều bị từ chối 403. Khi chưa cấu hình bundle, quyền đọc cũng bị từ chối. Việc thay khóa hoặc dấu khóa yêu cầu khởi động lại Backend. Tệp chính sách JSON không có chữ ký từ phiên bản trước không còn được chấp nhận.

Khi thu hồi một phần quyền, bên phê duyệt ký bản thay thế đã loại quyền, sau đó người vận hành kích hoạt và đối chiếu nhật ký. Khi cần ngắt toàn bộ ngay, quản trị viên có thể vô hiệu hóa cấu hình bundle và khởi động lại Backend theo quy trình vận hành có ghi nhận, hoặc cô lập tệp hoạt động bằng quy trình quản trị đã duyệt. Chữ ký của bản cũ còn trong thời hạn vẫn hợp lệ về mật mã. Cần kiểm soát chặt quyền nhập, lưu hồ sơ phiên bản bên ngoài và đặt thời hạn ngắn phù hợp để ngăn phát lại bản đã thu hồi.

Kiểm tra /api/v1/read-only/session với access token thật của người đã được cấp. Thử báo cáo trong phạm vi, chi nhánh ngoài phạm vi, báo cáo chưa cấp và người chưa có mapping. Quyền JWT hợp lệ vẫn bắt buộc. Không ghi token vào nhật ký hoặc báo cáo. Khi đổi hay thu hồi quyền, kiểm tra lại các yêu cầu đã bắt đầu trước thời điểm thay bundle theo quy trình vận hành.

## Báo cáo có quyết định nguồn riêng

Phiên bản 3 dùng `templates/mapping.scoped-reports.template.json` và `mapping.scoped-reports.schema.json`. Chỉ bên có thẩm quyền điền và ký bản cuối. Bản này dùng cùng quy trình xác minh, kích hoạt, thu hồi và nhật ký ở trên. Bản 1 và 2 tiếp tục chỉ cấp hai báo cáo tổng hợp ban đầu. Bản 3 yêu cầu từng mã báo cáo mới được cấp có đúng quyết định tương ứng trong `reportDecisions`. Thêm mã vào danh sách quyền không tự mở nguồn dữ liệu.

| Mã | Quyết định cần phê duyệt |
| --- | --- |
| customers, customers-by-branch | CUSTOMER_MANAGING_BRANCH |
| transactions | TRANSACTION_RECORDED_BRANCH |
| transactions-by-type, transactions-by-status | TRANSACTION_RECORDED_BRANCH_GROSS_INCLUDING_REVERSALS_NO_CURRENCY_CONVERSION |
| account-statement | STATEMENT_CURRENT_ACCOUNT_BRANCH_INCLUDING_INTERNAL |
| end-of-day-balances | EOD_STORED_SNAPSHOT_CURRENT_ACCOUNT_BRANCH_INCLUDING_INTERNAL |

Quyết định giao dịch theo loại/trạng thái cộng số tiền gốc của mọi dòng, gồm giao dịch đảo và không quy đổi tiền tệ. Nếu dữ liệu có nhiều loại tiền, không diễn giải tổng này là số tiền đã quy đổi. Cần bên duyệt xác nhận cách tổng hợp trước khi cấp.

Sao kê và số dư cuối ngày lọc theo chi nhánh hiện tại của tài khoản, có thể gồm tài khoản nội bộ. Số dư lấy từ bản chụp đã lưu; trạng thái và chi nhánh hiển thị là thông tin hiện tại. Bên duyệt phải xác nhận các quy tắc này và phạm vi tài khoản nội bộ. Sao kê yêu cầu mã tài khoản và kiểm tra phạm vi trước khi đọc.

Hai báo cáo khách hàng không áp dụng quy tắc tài khoản. Các báo cáo `accounts`, `balances-by-status-currency`, `accounts-by-type` chưa thể cấp qua mapping này. View tài khoản yêu cầu ngữ cảnh Oracle; cần TV1 cung cấp nguồn đọc được giới hạn an toàn hoặc cơ chế ngữ cảnh được duyệt.

## Kiểm thử

Chạy mvn test trong backend. Các test sử dụng khóa và danh tính tạm thời, không cấp quyền thật hoặc truy vấn Oracle. Kết quả kiểm thử chữ ký và phân quyền không xác nhận ánh xạ hoặc dữ liệu Oracle thật.
