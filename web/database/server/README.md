# Máy chủ Oracle DT08 trên laptop cũ (TV1)

Cấu hình: RAM 6 GB, SSD SATA 128 GB, Ubuntu, đặt ở nhà, kết nối WiFi.
Các bạn ở nơi khác kết nối qua **Tailscale**. Không mở cổng nào trên router.

## 1. Cài Ubuntu Server

- Cài **Ubuntu Server 24.04 LTS**, không cài giao diện đồ họa: tiết kiệm khoảng 1 GB RAM cho Oracle.
- Trong lúc cài: bật OpenSSH server, cấu hình WiFi ngay ở bước mạng.
- Nếu đặt được laptop gần router, **cắm dây LAN**: ổn định hơn WiFi rất nhiều. WiFi chỉ để dự phòng.

## 2. Giữ máy luôn chạy

```bash
# Gập máy không ngủ
sudo sed -i 's/^#\?HandleLidSwitch=.*/HandleLidSwitch=ignore/' /etc/systemd/logind.conf
sudo sed -i 's/^#\?HandleLidSwitchExternalPower=.*/HandleLidSwitchExternalPower=ignore/' /etc/systemd/logind.conf
sudo systemctl restart systemd-logind
sudo systemctl mask sleep.target suspend.target hibernate.target hybrid-sleep.target

# Múi giờ, đồng bộ giờ, cập nhật bảo mật tự động
sudo timedatectl set-timezone Asia/Ho_Chi_Minh
sudo timedatectl set-ntp true
sudo apt update && sudo apt install -y unattended-upgrades smartmontools iw
sudo smartctl -H /dev/sda          # ổ SSD phải báo PASSED
```

Đặt BIOS chế độ tự bật lại khi có điện (thường tên "AC Power Recovery" / "Power On AC") nếu máy có. Pin cũ bị phồng thì tháo ra.

## 3. WiFi không rớt

Ubuntu Server cấu hình WiFi bằng netplan. Thêm cấu hình tắt chế độ tiết kiệm điện của card WiFi (thủ phạm hay gây rớt kết nối):

```bash
ip link                        # xem tên card WiFi, ví dụ wlp2s0
sudo tee /etc/systemd/system/wifi-powersave-off.service >/dev/null <<'EOF'
[Unit]
Description=Tat tiet kiem dien WiFi
After=network-online.target
[Service]
Type=oneshot
ExecStart=/usr/sbin/iw dev wlp2s0 set power_save off
[Install]
WantedBy=multi-user.target
EOF
sudo systemctl enable --now wifi-powersave-off.service
```

(Thay `wlp2s0` bằng tên card của máy.)

## 4. Swap 4 GB

Với 6 GB RAM, swap giúp máy không bị treo khi Oracle, Docker và cập nhật hệ thống cùng chạy.

```bash
sudo fallocate -l 4G /swapfile && sudo chmod 600 /swapfile
sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
echo 'vm.swappiness=10' | sudo tee /etc/sysctl.d/99-swappiness.conf && sudo sysctl --system
```

## 5. SSH chỉ bằng khóa

Trên máy cá nhân: `ssh-copy-id <user>@<ip-laptop>`. Thử đăng nhập được rồi mới tắt mật khẩu:

```bash
sudo sed -i 's/^#\?PasswordAuthentication.*/PasswordAuthentication no/' /etc/ssh/sshd_config
sudo systemctl restart ssh
```

## 6. Tailscale – để các bạn kết nối từ xa

```bash
curl -fsSL https://tailscale.com/install.sh | sh
sudo tailscale up
tailscale ip -4                 # địa chỉ 100.x.y.z của laptop, ghi vào DB_BIND_IP trong .env
```

- Trong trang quản trị Tailscale: chọn laptop → **Disable key expiry**, để laptop không bị rớt khỏi mạng sau vài tháng.
- Cho TV2, TV3 vào: mời vào tailnet, hoặc dùng tính năng **Share** máy này cho tài khoản Tailscale của họ. Họ cài Tailscale trên máy mình là thấy laptop.
- Nhờ Tailscale, laptop đổi IP WiFi hay ra mạng khác vẫn giữ địa chỉ 100.x.y.z.

## 7. Docker

Cài Docker Engine và plugin compose theo hướng dẫn chính thức (kho apt của Docker), rồi:

```bash
sudo usermod -aG docker $USER   # đăng xuất, đăng nhập lại
# Docker chỉ khởi động sau Tailscale, vì cổng Oracle gắn vào địa chỉ Tailscale
sudo mkdir -p /etc/systemd/system/docker.service.d
printf '[Unit]\nAfter=tailscaled.service\nWants=tailscaled.service\n' | \
  sudo tee /etc/systemd/system/docker.service.d/after-tailscale.conf
sudo systemctl daemon-reload
```

## 8. Chạy Oracle

```bash
sudo mkdir -p /opt/dt08-db && sudo chown $USER /opt/dt08-db
# chép toàn bộ thư mục này vào /opt/dt08-db
cd /opt/dt08-db
cp .env.example .env && nano .env          # điền mật khẩu, DB_BIND_IP
chmod 600 .env
chmod +x init/01_users.sh backup.sh restore.sh
mkdir -p backups && sudo chown 54321:54321 backups   # 54321 = user oracle trong container
docker compose up -d
docker logs -f dt08-oracle                 # chờ "DATABASE IS READY TO USE!"
```

Kiểm tra: khởi động lại laptop một lần (`sudo reboot`) và xem Oracle có tự chạy lại không.

## 9. Sao lưu tự động

```bash
crontab -e
# thêm dòng:
30 2 * * * /opt/dt08-db/backup.sh >> /opt/dt08-db/backups/backup.log 2>&1
```

Nên cài `rclone` và điền `RCLONE_REMOTE` để bản sao lưu được chép lên Google Drive: SSD hỏng thì vẫn còn dữ liệu. Thử phục hồi một lần bằng `./restore.sh <file.dmp>`.

## 10. Thông tin gửi cho nhóm

| Dùng cho | Chuỗi kết nối | Tài khoản |
|---|---|---|
| Backend (TV3) | `100.x.y.z:1521/FREEPDB1` | `DT08_APP` |
| Viết truy vấn (TV2) | `100.x.y.z:1521/FREEPDB1` | `DT08_READ` |
| Liquibase bản dùng chung (TV1, chỉ từ nhánh main) | `100.x.y.z:1521/FREEPDB1` | `DT08_OWNER` |
| Thử nghiệm (TV1) | `100.x.y.z:1521/DT08DEV` | `DT08_OWNER`, `DT08_APP` |

- Bảng thuộc schema `DT08_OWNER`. Backend đặt `ALTER SESSION SET CURRENT_SCHEMA = DT08_OWNER` khi mở kết nối (ví dụ `connectionInitSql` của HikariCP), nên trong SQL không cần ghi tên schema.
- Quyền của `DT08_APP`, `DT08_READ` cấp qua 3 vai trò `R_DT08_*` trong changeset Liquibase (37, 38), chạy sau khi tạo bảng.
- Laptop mất điện hoặc mất mạng thì cả nhóm mất CSDL: TV2, TV3 vẫn làm được trên mock; ai cần CSDL ngay thì chạy bản Docker local.

## 11. Máy đã tạo CSDL trước khi script có quyền mới

`init/01_users.sh` chỉ chạy một lần, khi tạo CSDL. Script có thêm quyền cho `DT08_OWNER` sau đó thì cấp tay trên máy đang chạy, cho cả hai PDB. Lệnh dưới cấp lại toàn bộ quyền thêm của script, chạy lại nhiều lần cũng không sao:

```bash
docker exec -i dt08-oracle sqlplus -s / as sysdba <<'SQL'
ALTER SESSION SET CONTAINER = DT08DEV;
GRANT CREATE ANY CONTEXT, DROP ANY CONTEXT, CREATE ROLE TO dt08_owner;
GRANT EXECUTE ON sys.dbms_lock TO dt08_owner;
ALTER SESSION SET CONTAINER = FREEPDB1;
GRANT CREATE ANY CONTEXT, DROP ANY CONTEXT, CREATE ROLE TO dt08_owner;
GRANT EXECUTE ON sys.dbms_lock TO dt08_owner;
SQL
```

## Giới hạn cần biết

- Oracle Free: tối đa 2 CPU, 2 GB RAM, 12 GB dữ liệu người dùng – đủ cho 100.000 bút toán của đồ án.
- Số liệu EXPLAIN đo trên máy này: ghi kèm cấu hình (CPU, 6 GB RAM, SSD SATA) trong báo cáo.
