# Bảng mã lỗi DT08

Nguồn chung cho cả nhóm. Package báo lỗi nghiệp vụ bằng `RAISE_APPLICATION_ERROR` với mã trong bảng này. Backend có **một lớp duy nhất** đổi mã Oracle sang `code` và HTTP; mã không có trong bảng thì trả 500 và không lộ thông báo gốc của Oracle. Web và Android xử lý theo `code`, không theo câu chữ.

**Ai giữ cột nào:** TV1 giữ mã Oracle và ý nghĩa, TV3 giữ `code` và HTTP, TV2 chốt câu thông báo hiển thị. Sửa file này phải qua pull request có đủ cả ba người duyệt.

**Quy tắc:** mã mới chỉ thêm vào cuối. Mã cũ không đổi số, không đổi tên.

| Mã Oracle | code (API) | HTTP | Ý nghĩa: khi nào báo | Thông báo hiển thị |
|---|---|---|---|---|
| -20001 | INSUFFICIENT_FUNDS | 422 | Không đủ số dư, hoặc số dư sau giao dịch thấp hơn mức tối thiểu của loại tài khoản (BR02) | Số dư không đủ để thực hiện giao dịch |
| -20002 | ACCOUNT_FROZEN | 422 | Ghi nợ tài khoản đang bị phong tỏa (BR06) | Tài khoản đang bị phong tỏa |
| -20003 | ACCOUNT_CLOSED | 422 | Giao dịch trên tài khoản đã đóng (BR06) | Tài khoản đã đóng |
| -20004 | LIMIT_EXCEEDED | 422 | Vượt hạn mức mỗi giao dịch hoặc hạn mức trong ngày (BR07) | Vượt hạn mức giao dịch |
| -20005 | ACCOUNT_NOT_FOUND | 404 | Không có tài khoản với mã đã cho | Không tìm thấy tài khoản |
| -20006 | SAME_ACCOUNT | 400 | Tài khoản nguồn trùng tài khoản đích | Tài khoản nhận trùng tài khoản nguồn |
| -20007 | INVALID_AMOUNT | 400 | Số tiền không phải số nguyên lớn hơn 0 (BR07) | Số tiền không hợp lệ |
| -20008 | TERM_NOT_REACHED | 422 | Tất toán tiết kiệm trước ngày đáo hạn (BR10) | Tài khoản tiết kiệm chưa đến hạn |
| -20009 | CUSTOMER_INACTIVE | 422 | Khách hàng đang bị khóa | Khách hàng đang bị khóa |
| -20010 | BELOW_MINIMUM | 422 | Tiền gửi ban đầu thấp hơn số dư tối thiểu của loại tài khoản (BR19) | Tiền gửi ban đầu thấp hơn mức tối thiểu |
| -20011 | ALREADY_REVERSED | 409 | Giao dịch đã được hoàn tác (BR05) | Giao dịch đã được hoàn tác |
| -20012 | EOD_ALREADY_RUN | 409 | Ngày đã được chốt sổ xong | Ngày này đã được chốt sổ |
| -20013 | ACCOUNT_TYPE_NOT_ALLOWED | 422 | Loại tài khoản không cho phép nghiệp vụ này: tiết kiệm (BR10, BR18) hoặc nội bộ (BR18) | Loại tài khoản không cho phép thao tác này |
| -20014 | ACCOUNT_NOT_FROZEN | 422 | Mở phong tỏa cho tài khoản không bị phong tỏa | Tài khoản không bị phong tỏa |
| -20015 | REFERENCE_CONFLICT | 409 | Mã tham chiếu đã dùng cho yêu cầu khác loại, khác người hoặc khác nội dung (BR04) | Yêu cầu trùng mã với một yêu cầu khác |
| -20016 | CASH_INSUFFICIENT | 422 | Tồn quỹ tiền mặt của chi nhánh không đủ (BR20) | Quỹ tiền mặt của chi nhánh không đủ |
| -20017 | REVERSAL_NOT_ALLOWED | 422 | Không hoàn tác được: loại giao dịch không cho phép, hoặc tài khoản cần ghi nợ đã đóng, bị phong tỏa, không đủ số dư (BR05) | Không thể hoàn tác giao dịch này |
| -20018 | INVALID_TERM | 400 | Kỳ hạn không có trong biểu lãi suất | Kỳ hạn không hợp lệ |
| -20019 | TRANSACTION_NOT_FOUND | 404 | Không có giao dịch | Không tìm thấy giao dịch |
| -20020 | EOD_NOT_ALLOWED | 409 | Ngày chưa kết thúc, ngày trước chưa chốt, hoặc phiên khác đang giữ khóa chốt sổ (BR22) | Chưa thể chốt sổ ngày này |
| -20021 | INTEREST_PENDING | 409 | Chưa chốt lãi đến ngày trước đáo hạn nên chưa tất toán được (BR11) | Chưa ghi đủ lãi, chưa tất toán được |
| -20022 | PERMISSION_DENIED | 403 | Vai trò trong ngữ cảnh phiên không được gọi thủ tục này (BR27) | Bạn không có quyền thực hiện thao tác này |
| ORA-00060 | DEADLOCK_RETRY | 409 | Oracle phát hiện deadlock. Backend thử lại với cùng mã tham chiếu, quá số lần thì báo lỗi (BR08) | Hệ thống bận, vui lòng thử lại |
| (backend) | AUTH_FAILED | 401 | Sai tên đăng nhập hoặc mật khẩu, hoặc token sai, hết hạn, sai phien_ban_token (BR26) | Sai tên đăng nhập hoặc mật khẩu |
| (backend) | ACCOUNT_LOCKED | 423 | Đăng nhập đang bị tạm khóa do sai nhiều lần (BR12) | Tài khoản đăng nhập đang bị tạm khóa |
| (backend) | FORBIDDEN | 403 | Token hợp lệ nhưng vai trò không được dùng endpoint này | Bạn không có quyền truy cập |
| (backend) | INVALID_REQUEST | 400 | Dữ liệu vào sai định dạng: thiếu trường, sai kiểu, `Idempotency-Key` không phải UUID | Dữ liệu gửi lên không hợp lệ |

## Mã dành riêng cho lỗi toàn vẹn nội bộ

Khoảng **-20100 đến -20199** dành cho trigger khi chặn dữ liệu sai, ví dụ bút toán bị sửa hay giao dịch lệch Nợ – Có. Lỗi này chỉ xảy ra khi có lỗi lập trình hoặc ai đó ghi thẳng vào bảng, không phải lỗi của người dùng, nên backend trả 500 như mọi mã không có trong bảng trên. Từng mã cụ thể được thêm vào đây cùng lúc với trigger (mốc M3).

## Lỗi Oracle backend nên chặn trước

Backend kiểm tra dữ liệu vào để các lỗi sau không bao giờ xảy ra; nếu vẫn xảy ra thì trả 500:

- **ORA-12899** (giá trị quá dài): cột chữ tính độ dài theo **byte**, chữ có dấu chiếm 2–3 byte. Xem `database-conventions.md`.
- **ORA-00001** (trùng khóa) khi tạo khách hàng hoặc người dùng: kiểm tra trùng CCCD, tên đăng nhập trước và trả `INVALID_REQUEST`.
