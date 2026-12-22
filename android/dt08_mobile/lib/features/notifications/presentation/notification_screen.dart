import 'package:flutter/material.dart';
import '../../../../core/theme/app_theme.dart';

class NotificationScreen extends StatefulWidget {
  const NotificationScreen({super.key});

  @override
  State<NotificationScreen> createState() => _NotificationScreenState();
}

class _NotificationScreenState extends State<NotificationScreen> {
  final List<_DemoNotification> _items = [
    _DemoNotification(Icons.account_balance_wallet_rounded, Colors.green, 'Thông báo tài khoản', 'Đây là thông báo minh họa về biến động số dư.', '08/12/2026 • 09:30'),
    _DemoNotification(Icons.send_rounded, Colors.orange, 'Thông báo chuyển tiền', 'Đây là nội dung minh họa cho thông báo chuyển tiền.', '07/12/2026 • 15:20'),
    _DemoNotification(Icons.campaign_rounded, Colors.blue, 'Thông tin ưu đãi', 'Khám phá các chương trình ưu đãi mô phỏng dành cho khách hàng.', '06/12/2026 • 08:00'),
    _DemoNotification(Icons.security_rounded, Colors.purple, 'Nhắc nhở bảo mật', 'Hãy bảo vệ thông tin đăng nhập và không chia sẻ mật khẩu.', '05/12/2026 • 10:00'),
  ];

  int get _unread => _items.where((e) => !e.read).length;

  void _open(int i) {
    final item = _items[i];
    setState(() => item.read = true);

    showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(item.title),
        content: Text('${item.message}\n\n${item.time}\n\nThông báo mẫu dùng để minh họa giao diện.'),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx),
            child: const Text('Đóng'),
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    backgroundColor: AppTheme.background,
    appBar: AppBar(
      title: const Text('Thông báo'),
      backgroundColor: AppTheme.background,
      foregroundColor: AppTheme.textPrimary,
      elevation: 0,
      actions: [
        if (_unread > 0)
          TextButton(
            onPressed: () => setState(() {
              for (final e in _items) {
                e.read = true;
              }
            }),
            child: const Text('Đọc tất cả'),
          ),
      ],
    ),
    body: Column(
      children: [
        Container(
          width: double.infinity,
          margin: const EdgeInsets.fromLTRB(16, 8, 16, 12),
          padding: const EdgeInsets.all(12),
          decoration: BoxDecoration(
            color: Colors.blue.withValues(alpha: 0.08),
            borderRadius: BorderRadius.circular(12),
          ),
          child: Text(
            'DỮ LIỆU MÔ PHỎNG • $_unread thông báo chưa đọc',
            style: const TextStyle(
              color: Color(0xFF2F80ED),
              fontSize: 12,
              fontWeight: FontWeight.w600,
            ),
          ),
        ),
        Expanded(
          child: ListView.separated(
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 20),
            itemCount: _items.length,
            separatorBuilder: (_, _) => const SizedBox(height: 10),
            itemBuilder: (context, i) {
              final e = _items[i];

              return Material(
                color: e.read ? Colors.white : const Color(0xFFEAF2FF),
                borderRadius: BorderRadius.circular(14),
                child: InkWell(
                  borderRadius: BorderRadius.circular(14),
                  onTap: () => _open(i),
                  child: Padding(
                    padding: const EdgeInsets.all(14),
                    child: Row(
                      children: [
                        CircleAvatar(
                          backgroundColor: e.color.withValues(alpha: 0.12),
                          child: Icon(e.icon, color: e.color),
                        ),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                e.title,
                                style: TextStyle(
                                  fontWeight: e.read ? FontWeight.w500 : FontWeight.bold,
                                  color: AppTheme.textPrimary,
                                ),
                              ),
                              const SizedBox(height: 5),
                              Text(
                                e.message,
                                maxLines: 2,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                  color: Colors.black54,
                                  fontSize: 12,
                                ),
                              ),
                              const SizedBox(height: 6),
                              Text(
                                e.time,
                                style: const TextStyle(
                                  color: Colors.grey,
                                  fontSize: 10,
                                ),
                              ),
                            ],
                          ),
                        ),
                        if (!e.read)
                          const Padding(
                            padding: EdgeInsets.only(left: 8),
                            child: CircleAvatar(
                              radius: 5,
                              backgroundColor: Color(0xFF2F80ED),
                            ),
                          ),
                      ],
                    ),
                  ),
                ),
              );
            },
          ),
        ),
      ],
    ),
  );
}

class _DemoNotification {
  _DemoNotification(this.icon, this.color, this.title, this.message, this.time);

  final IconData icon;
  final Color color;
  final String title;
  final String message;
  final String time;
  bool read = false;
}
