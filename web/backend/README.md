# Bank-Core Backend

Spring Boot kết nối Oracle qua JDBC và HikariCP. Dùng JDK 25 và Maven.

## Chạy local

Từ thư mục gốc, build bằng `mvn.cmd -f backend/pom.xml package`. Sao chép `backend/.env.app.example` thành `backend/.env.app` và điền cấu hình Oracle phát triển của `DT08_APP`. Chạy `./infra/run-app-backend.ps1` trong PowerShell 7.

Backend mặc định lắng nghe tại http://127.0.0.1:8083. Kiểm tra `/actuator/health` để xem trạng thái Oracle. Script bật các API ghi cho môi trường được cấu hình, vì vậy chỉ dùng cơ sở dữ liệu được phép thao tác.

## Kiểm thử và cấu hình

Chạy `mvn.cmd test` trong thư mục `backend`. Các kiểm thử Oracle trực tiếp cần cấu hình và bật riêng. Cấu hình mặc định chỉ đọc từ biến môi trường hoặc `.env` tùy chọn, với quyền ghi và gọi package bị tắt.

Giữ thông tin kết nối và khóa JWT ngoài Git. Xem [hướng dẫn local](../docs/ORACLE_WEB_LOCAL.md) và [phạm vi đọc theo chi nhánh](branch-scope/README.md).
