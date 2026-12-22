# Kết nối Web với Oracle local

Web gọi Spring Boot qua HTTP. Backend kết nối Oracle bằng JDBC. Trang đăng nhập hiển thị trạng thái lấy từ `/actuator/health` và cho phép kiểm tra lại.

Hai điểm API bổ sung cho Web gồm `GET /api/v1/auth/capabilities` để xác nhận chế độ nghiệp vụ sau đăng nhập và `GET /api/v1/accounts/{id}/transfer-fee` để lấy phí chuyển khoản của tài khoản trong phạm vi giao dịch viên.

## Chạy nghiệp vụ trên cơ sở dữ liệu phát triển

1. Bảo đảm schema và các migration của dự án đã được chủ cơ sở dữ liệu triển khai. Tài khoản ứng dụng là `DT08_APP`, với quyền theo changeset 37–38. Chỉ dùng cơ sở dữ liệu phát triển hoặc kiểm thử cho các thao tác ghi.
2. Sao chép `backend/.env.app.example` thành `backend/.env.app`. Điền `ORACLE_HOST`, `ORACLE_PORT`, `ORACLE_SERVICE`, `ORACLE_USERNAME=DT08_APP` và mật khẩu được cấp vào `ORACLE_PASSWORD`. File này được Git bỏ qua. Có thể cung cấp `JWT_HMAC_SECRET_B64` qua môi trường. Script tạo khóa tạm thời khi chưa cấu hình, vì vậy phiên đăng nhập sẽ hết hiệu lực khi khởi động lại.
3. Tạo gói Backend và cài thư viện Web nếu cần.

```powershell
cd backend
mvn.cmd package
cd ..\web
npm.cmd ci
cd ..
```

Gói chạy là `backend/target/bankcore-backend-0.1.0-SNAPSHOT-exec.jar`.

4. Chạy Backend trong cửa sổ PowerShell thứ nhất và Web trong cửa sổ thứ hai.

```powershell
.\infra\run-app-backend.ps1
```

```powershell
.\infra\run-app-web.ps1
```

Mở `http://127.0.0.1:5174`. Backend mặc định lắng nghe tại `127.0.0.1:8083`. Đăng nhập bằng tài khoản nghiệp vụ đã được cấp trong Oracle. Chế độ này cho phép API ghi trên cơ sở dữ liệu được cấu hình. Các thao tác có thể thay đổi dữ liệu thật.

Nếu đổi cổng Backend, truyền cùng cổng cho cả hai script bằng `-Port` và `-BackendPort` tương ứng.

## Kiểm tra kết nối chỉ đọc

Giữ cấu hình `DT08_READ` trong `backend/.env`, tạo gói Backend như trên rồi chạy từ thư mục `web`.

```powershell
npm.cmd run test:oracle:health
```

Lệnh mở các tiến trình local tạm thời, dùng Chrome đã cài đặt để kiểm tra trạng thái Web → Backend → Oracle, và tắt các tiến trình sau khi kiểm tra. Quyền gọi package và ghi bị tắt trong lượt kiểm tra này.

## Phạm vi và giới hạn

- Chế độ mặc định giữ nguyên `DT08_READ`. Báo cáo OIDC cần chính sách ánh xạ danh tính và phạm vi đã ký theo `backend/branch-scope/README.md`.
- Ở chế độ ứng dụng, báo cáo giới hạn theo chi nhánh của nhân viên và các chi nhánh cấp dưới. Nhật ký hiển thị bản ghi tài khoản và người dùng xác định được chi nhánh, cùng thay đổi danh mục loại tài khoản và biểu lãi suất dùng chung.
- Đối soát và chốt sổ/tính lãi còn phụ thuộc vào triển khai package `PKG_BAO_CAO` và `PKG_GIAO_DICH.tinh_lai` cùng kiểm thử nghiệp vụ trên Oracle. API đối soát hiện trả lỗi chưa triển khai.
- Các chức năng quản trị hệ thống về phiên, sự kiện truy cập và cấu hình vẫn cần API tương ứng. Kiểm tra kết nối chỉ đọc chưa xác nhận đăng nhập nghiệp vụ, phân quyền dòng hoặc giao dịch ghi trên `DT08_APP`.
