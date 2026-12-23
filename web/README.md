# Bank-Core Web

Frontend React, TypeScript và Vite. Yêu cầu Node.js 22.12+.

## Website triển khai

[Bank Core Nhóm 5](https://bankcore-nhom5.pages.dev)

## Chạy local

~~~powershell
cd web
npm.cmd ci
npm.cmd run dev
~~~

Mặc định Web dùng dữ liệu mô phỏng trong trình duyệt. Để kết nối Backend và Oracle phát triển, chạy `./infra/run-app-backend.ps1` rồi `./infra/run-app-web.ps1` từ thư mục gốc sau khi build Backend và cấu hình `backend/.env.app`. Xem [hướng dẫn đầy đủ](../docs/ORACLE_WEB_LOCAL.md).

## Kiểm thử

~~~powershell
npm.cmd run typecheck
npm.cmd run build
npm.cmd run test:api
npm.cmd run test:reports
npm.cmd run test:e2e -- --workers=1
~~~

Chế độ API không tự chuyển sang dữ liệu mô phỏng khi Backend lỗi. Không đặt mật khẩu Oracle hoặc khóa JWT trong biến Vite.
