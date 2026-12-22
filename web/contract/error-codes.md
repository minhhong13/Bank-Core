# Bảng mã lỗi DT08

Nội dung theo bảng mã lỗi trong tài liệu chuẩn của nhóm. Cột Mã Oracle và ý nghĩa do TV1 giữ, cột code (API) và HTTP do TV3 giữ, cột Thông báo hiển thị do TV2 chốt câu chữ; web và Android dùng chung.

Mọi lỗi trả cùng một dạng; web và Android xử lý theo code, không theo message. Package chỉ báo lỗi bằng `RAISE_APPLICATION_ERROR` với mã có trong bảng này. Backend có một lớp duy nhất đổi ORA-200xx sang code và HTTP theo file này; lỗi không có trong bảng trả 500, không lộ thông báo gốc của Oracle.

Mã mới chỉ được thêm vào cuối; mã cũ không đổi số, không đổi tên.

| Mã Oracle | code (API) | HTTP | Ý nghĩa (TV1) | Thông báo hiển thị (TV2 chốt câu chữ) |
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
| -20023 | INVALID_REQUEST | 400 | Vai trò không khớp loại người dùng: người dùng gắn khách hàng phải có vai trò KHACH_HANG, người dùng gắn nhân viên phải có vai trò nhân viên (BR23). Trigger TRG_ND_VAI_TRO báo (UC17 bước 2b) | Vai trò không phù hợp với loại người dùng |
| -20024 | INTEGRITY_VIOLATION | 500 | Trigger chặn thao tác làm sai toàn vẹn dữ liệu: sửa, xóa bút toán (BR05); giao dịch không cân Nợ – Có (BR01); cây chi nhánh có chu trình; sửa ngày đáo hạn tiết kiệm (Bảng 3.4). Chỉ xảy ra khi code sai hoặc có người sửa tay dữ liệu | Lỗi hệ thống, vui lòng báo quản trị viên |
| ORA-00060 | DEADLOCK_RETRY | 409 | Oracle phát hiện deadlock. Backend thử lại với cùng mã tham chiếu, quá số lần thì báo lỗi (BR08) | Hệ thống bận, vui lòng thử lại |
| (backend) | AUTH_FAILED | 401 | Sai tên đăng nhập hoặc mật khẩu, hoặc token sai, hết hạn, sai phien_ban_token (BR26) | Sai tên đăng nhập hoặc mật khẩu |
| (backend) | ACCOUNT_LOCKED | 423 | Đăng nhập đang bị tạm khóa do sai nhiều lần (BR12) | Tài khoản đăng nhập đang bị tạm khóa |
| (backend) | FORBIDDEN | 403 | Token hợp lệ nhưng vai trò không được dùng endpoint này | Bạn không có quyền truy cập |
| (backend) | INVALID_REQUEST | 400 | Dữ liệu vào sai định dạng: thiếu trường, sai kiểu, `Idempotency-Key` không phải UUID | Dữ liệu gửi lên không hợp lệ |
| (backend) | SERVICE_UNAVAILABLE | 503 | Cấu hình hoặc nguồn Oracle/API cần thiết chưa sẵn sàng; không trả chi tiết kết nối | Dịch vụ chưa sẵn sàng |
| (backend) | INTERNAL_ERROR | 500 | Lỗi nội bộ chưa ánh xạ; không trả SQL, trigger, stack trace hoặc dữ liệu nội bộ | Lỗi hệ thống, vui lòng báo quản trị viên |
