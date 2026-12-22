🏦 BANK CORE

Đồ án môn Cơ sở dữ liệu – Nhóm 5

Dự án: Ngân hàng lõi thu nhỏ 

Thông tin đồ án

Nhóm: Nhóm 5

Môn học: Đồ án Cơ sở dữ liệu

Đề tài: Xây dựng hệ thống ngân hàng lõi thu nhỏ.

Stack ứng dụng

Oracle Database Free

Java (Spring JDBC)

PL/SQL

Liquibase

Trọng tâm CSDL

PL/SQL Packages

Giao dịch ACID

Bút toán kép 

Kiểm toán dữ liệu 

Chức năng chính

Quản lý khách hàng và tài khoản.

Nạp tiền, rút tiền và chuyển khoản.

Quản lý giao dịch và số dư.

Hạch toán kế toán.

Lưu vết và kiểm toán giao dịch.

## Web đã triển khai

- Truy cập [Bank Core Nhóm 5](https://bankcore-nhom5.pages.dev).
- Web gọi Backend ở chế độ API. Backend kết nối Oracle Database.

## Chạy Web với Oracle trên máy

Yêu cầu PowerShell 7, JDK 25, Maven, Node.js 22.12+ và Oracle đã chạy migrations. Dùng cơ sở dữ liệu phát triển được cấp quyền. Các thao tác trên Web API có thể ghi dữ liệu Oracle.

Từ thư mục gốc, cài và build

~~~powershell
Push-Location backend
mvn.cmd package
Pop-Location
Push-Location web
npm.cmd ci
Pop-Location
~~~

Sao chép mẫu cấu hình, điền thông tin Oracle phát triển vào file trên máy của bạn

~~~powershell
if (!(Test-Path backend/.env.app)) {
    Copy-Item backend/.env.app.example backend/.env.app
}
~~~

Điền `ORACLE_HOST`, `ORACLE_PORT`, `ORACLE_SERVICE` và mật khẩu `DT08_APP` được cấp. File `.env.app` được Git bỏ qua. Không đưa mật khẩu hoặc khóa JWT vào Git.

Mở hai cửa sổ PowerShell 7 từ thư mục gốc.

~~~powershell
./infra/run-app-backend.ps1
~~~

~~~powershell
./infra/run-app-web.ps1
~~~

Mở http://127.0.0.1:5174. Backend mặc định dùng cổng 8083. Nếu đổi cổng Backend, truyền cùng giá trị cho `-Port` và `-BackendPort` tương ứng. Script tạo khóa JWT tạm thời khi chưa cấu hình khóa, nên phiên đăng nhập sẽ hết hiệu lực khi khởi động lại.

Xem [hướng dẫn Backend và Oracle](backend/README.md) để kiểm tra kết nối và giới hạn chức năng.

## Chạy Web mô phỏng trên máy

~~~powershell
cd web
npm.cmd ci
npm.cmd run dev
~~~

Chế độ mặc định dùng dữ liệu mô phỏng trong trình duyệt. Mở địa chỉ Vite in ra trong cửa sổ lệnh.

## Kiểm thử

~~~powershell
Push-Location backend
mvn.cmd test
Pop-Location
Push-Location web
npm.cmd run typecheck
npm.cmd run build
npm.cmd run test:api
npm.cmd run test:reports
npm.cmd run test:e2e -- --workers=1
Pop-Location
~~~

Kiểm thử cần Oracle hoặc dịch vụ đăng nhập được cấu hình riêng theo hướng dẫn tương ứng.

## Tài liệu vận hành

- [Oracle và Liquibase](database/README.md)
- [Backend và Oracle](backend/README.md)
- [Keycloak local](infra/keycloak/README.md)
- [Phạm vi đọc theo chi nhánh](backend/branch-scope/README.md)
- [OpenAPI dự thảo](contract/openapi.yaml)
