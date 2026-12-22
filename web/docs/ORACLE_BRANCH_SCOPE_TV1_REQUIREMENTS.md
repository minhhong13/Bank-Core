# Phạm vi chi nhánh Oracle cần TV1 xác nhận

## Nguồn và giới hạn

- Nguồn báo cáo hiện tại là `DT08_OWNER.V_TONG_HOP_NGAY` với `NGAY_HACH_TOAN`, `LOAI_GD`, `TRANG_THAI`, `CN_ID`, `SO_GIAO_DICH`, `TONG_SO_TIEN`.
- `CN_ID` của view xác định chi nhánh theo quy tắc quỹ/chi nhánh giao dịch trong định nghĩa view. Giao dịch hệ thống có thể có `CN_ID` NULL và không được trả trong truy vấn theo phạm vi. TV1 cần xác nhận quy tắc này phù hợp với quyền kiểm toán.
- Backend dùng `DT08_READ`, kiểm tra principal và service trên connection, và ràng buộc `CN_ID IN` bằng danh sách được cấp phía máy chủ. Tham số chi nhánh từ Web chỉ thu hẹp phạm vi.
- `ND_ID` là mã người dùng Oracle, `CN_ID` là mã chi nhánh. Luồng chỉ đọc dùng `sub` từ token đã xác minh và ánh xạ theo issuer, không suy ra `ND_ID` từ `sub`, không đặt Oracle context. `CTX_NGAN_HANG` có thể NULL. Luồng cũ dùng `CurrentReadActor` và `OracleSessionExecutor` phụ thuộc PKG_AUTH; bị chặn với DT08_READ.
- Nếu mở luồng phụ thuộc phiên sau này, TV1 cần cung cấp ánh xạ danh tính đã xác minh sang `ND_ID`, trạng thái, phiên bản phiên và chi nhánh. Việc đặt và xóa context phải trên cùng connection theo vòng đời `dat_phien` và `xoa_phien`, loại connection nếu dọn lỗi. Chưa bật luồng này cho DT08_READ.

## TV1 cần xác nhận

1. Duyệt quyền của từng danh tính OIDC `issuer + sub`, vai trò kiểm toán, danh sách `CN_ID` và báo cáo được phép. Xác nhận nguồn chính thức, người duy trì, thời hạn rà soát và quy trình thu hồi khi nhân sự đổi chi nhánh.
2. Xác nhận lọc tường minh trên view tương đương phạm vi cho phép, kể cả giao dịch tiền mặt, giao dịch hệ thống, `CN_ID` NULL và giao dịch hoàn tác.
3. Báo cáo theo ngày giữ các nhóm và giá trị từ view. Báo cáo theo chi nhánh hiện cộng tất cả nhóm, gồm giao dịch đã hoàn tác và giao dịch hoàn tác. Chỉ duyệt báo cáo này nếu cách cộng đó đúng; nếu khác phải sửa quy tắc và kiểm thử trước.
4. Với khách hàng, tài khoản, sao kê hoặc nghiệp vụ khác, xác nhận nguồn, trường dữ liệu, quyền sở hữu, phạm vi và yêu cầu context riêng trước khi mở API. Không dùng quyền SELECT của principal làm quyền của người dùng Web.

## Chính sách máy chủ

Quy trình nhập yêu cầu bản mapping JSON có chữ ký từ khóa phê duyệt được cấu hình độc lập. Mẫu, schema, biến môi trường và lệnh nhập nằm trong [hướng dẫn quyền theo chi nhánh](../backend/branch-scope/README.md). Bản JSON không có chữ ký không được kích hoạt.

Nếu cấp `transactions-by-branch`, cần thêm `branchAggregationDecision` bằng `SUM_ALL_VIEW_GROUPS_INCLUDING_REVERSALS` sau khi TV1 xác nhận quy tắc tương ứng. Báo cáo ngày dùng `transactions-by-day`. Mỗi danh tính phải có ít nhất một chi nhánh. Không dùng file fixture hoặc chỉ điền tham chiếu phê duyệt để thay cho phê duyệt thực tế.

Backend kiểm tra bundle đã ký ở mỗi lần kiểm tra quyền. Khi thay khóa phê duyệt cần khởi động lại Backend. Kiểm tra truy cập hợp lệ, sai chi nhánh, sai vai trò, phiên hết hạn, dữ liệu rỗng và đối chiếu số dòng trong đúng phạm vi. Không mở API khi chưa có chính sách hoặc nguồn danh tính hợp lệ.

## Kiểm tra báo cáo

Hai API báo cáo `transactions-by-day` và `transactions-by-branch` chỉ dùng nguồn `V_TONG_HOP_NGAY` trong phạm vi chi nhánh đã cấp. Các API nghiệp vụ khác cần đánh giá quyền và ngữ cảnh riêng trước khi mở cho chế độ chỉ đọc.

Phản hồi thành công có `source: ORACLE_REAL`, `status: QUERY_SUCCEEDED`, `queriedAt` và `durationMs`. `queriedAt` là thời điểm hoàn tất truy vấn. `tongSoTien` được truyền dưới dạng chuỗi thập phân để giữ độ chính xác.
