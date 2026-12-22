
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../../../../core/theme/app_theme.dart';
import '../../auth/domain/entities/auth_user.dart';

class ReceiveScreen extends StatelessWidget {
  const ReceiveScreen({super.key, required this.user});

  final AuthUser user;

  String get accountName => user.fullName.trim().isNotEmpty ? user.fullName.trim().toUpperCase() : user.username.toUpperCase();
  static const String accountNumber = '0123456789';
  static const String bankName = 'Bank Core';

  void _showMessage(BuildContext context, String message) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(message),
        behavior: SnackBarBehavior.floating,
      ),
    );
  }

  void _copyAccount(BuildContext context) {
    Clipboard.setData(
      const ClipboardData(text: accountNumber),
    );
    _showMessage(context, 'Đã sao chép số tài khoản demo.');
  }

  void _shareInfo(BuildContext context) {
    final info = 'Ngân hàng: $bankName\n'
        'Chủ tài khoản: $accountName\n'
        'Số tài khoản: $accountNumber\n'
        'Lưu ý: Đây là thông tin mô phỏng của ứng dụng DT08.';

    Clipboard.setData(ClipboardData(text: info));
    _showMessage(context, 'Đã sao chép thông tin tài khoản demo.');
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppTheme.background,
      appBar: AppBar(
        title: const Text(
          'Nhận tiền',
          style: TextStyle(fontWeight: FontWeight.bold),
        ),
        backgroundColor: Colors.white,
        foregroundColor: AppTheme.textPrimary,
        elevation: 0,
      ),
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(20),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              const SizedBox(height: 8),

              const Icon(
                Icons.account_balance_rounded,
                size: 42,
                color: AppTheme.primary,
              ),
              const SizedBox(height: 12),

              const Text(
                'Thông tin nhận tiền',
                textAlign: TextAlign.center,
                style: TextStyle(
                  fontSize: 22,
                  fontWeight: FontWeight.bold,
                  color: AppTheme.textPrimary,
                ),
              ),
              const SizedBox(height: 8),

              const Text(
                'Chia sẻ thông tin tài khoản để người khác '
                'tham khảo trong bản demo.',
                textAlign: TextAlign.center,
                style: TextStyle(
                  fontSize: 14,
                  color: AppTheme.textSecondary,
                ),
              ),
              const SizedBox(height: 24),

              // Account information card
              Container(
                padding: const EdgeInsets.all(22),
                decoration: BoxDecoration(
                  gradient: const LinearGradient(
                    colors: [
                      AppTheme.primary,
                      AppTheme.primaryDark,
                    ],
                    begin: Alignment.topLeft,
                    end: Alignment.bottomRight,
                  ),
                  borderRadius: BorderRadius.circular(20),
                  boxShadow: [
                    BoxShadow(
                      color: AppTheme.primary.withValues(alpha: 0.16),
                      blurRadius: 16,
                      offset: const Offset(0, 7),
                    ),
                  ],
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Row(
                      children: [
                        Icon(
                          Icons.account_balance_rounded,
                          color: Colors.white,
                          size: 28,
                        ),
                        SizedBox(width: 10),
                        Text(
                          bankName,
                          style: TextStyle(
                            color: Colors.white,
                            fontSize: 18,
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 28),

                    const Text(
                      'CHỦ TÀI KHOẢN',
                      style: TextStyle(
                        color: Color(0xFFDCE8F8),
                        fontSize: 11,
                        letterSpacing: 1.2,
                      ),
                    ),
                    const SizedBox(height: 7),

                    Text(accountName,
                      style: TextStyle(
                        color: Colors.white,
                        fontSize: 18,
                        fontWeight: FontWeight.bold,
                      ),
                    ),
                    const SizedBox(height: 24),

                    const Text(
                      'SỐ TÀI KHOẢN',
                      style: TextStyle(
                        color: Color(0xFFDCE8F8),
                        fontSize: 11,
                        letterSpacing: 1.2,
                      ),
                    ),
                    const SizedBox(height: 6),

                    Row(
                      children: [
                        const Expanded(
                          child: Text(
                            accountNumber,
                            style: TextStyle(
                              color: Colors.white,
                              fontSize: 25,
                              fontWeight: FontWeight.bold,
                              letterSpacing: 1.5,
                            ),
                          ),
                        ),
                        IconButton(
                          onPressed: () => _copyAccount(context),
                          tooltip: 'Sao chép số tài khoản',
                          icon: const Icon(
                            Icons.copy_rounded,
                            color: Colors.white,
                          ),
                        ),
                      ],
                    ),

                    const SizedBox(height: 8),
                    const Divider(color: Color(0x665F83AC)),
                    const SizedBox(height: 8),

                    const Row(
                      children: [
                        Icon(
                          Icons.verified_user_outlined,
                          color: Color(0xFFDCE8F8),
                          size: 16,
                        ),
                        SizedBox(width: 8),
                        Text(
                          'TÀI KHOẢN MÔ PHỎNG DT08',
                          style: TextStyle(
                            color: Color(0xFFDCE8F8),
                            fontSize: 11,
                            letterSpacing: 0.5,
                          ),
                        ),
                      ],
                    ),
                  ],
                ),
              ),

              const SizedBox(height: 22),

              // QR illustration card
              Container(
                padding: const EdgeInsets.all(20),
                decoration: BoxDecoration(
                  color: Colors.white,
                  borderRadius: BorderRadius.circular(20),
                  border: Border.all(color: AppTheme.border),
                ),
                child: Column(
                  children: [
                    const Text(
                      'MÃ QR MINH HỌA',
                      style: TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.bold,
                        color: AppTheme.textPrimary,
                        letterSpacing: 0.7,
                      ),
                    ),
                    const SizedBox(height: 16),

                    Container(
                      width: 190,
                      height: 190,
                      decoration: BoxDecoration(
                        color: const Color(0xFFF5F7FA),
                        borderRadius: BorderRadius.circular(14),
                        border: Border.all(color: AppTheme.border),
                      ),
                      child: const Column(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          Icon(
                            Icons.qr_code_2_rounded,
                            size: 125,
                            color: AppTheme.primary,
                          ),
                          Text(
                            'DEMO QR',
                            style: TextStyle(
                              fontWeight: FontWeight.bold,
                              color: AppTheme.textSecondary,
                            ),
                          ),
                        ],
                      ),
                    ),

                    const SizedBox(height: 14),
                    const Text(
                      'Mã QR chỉ dùng minh họa giao diện, '
                      'không chứa thông tin thanh toán thực.',
                      textAlign: TextAlign.center,
                      style: TextStyle(
                        fontSize: 12,
                        color: AppTheme.textSecondary,
                      ),
                    ),
                  ],
                ),
              ),

              const SizedBox(height: 22),

              // Receiving instructions
              Container(
                padding: const EdgeInsets.all(18),
                decoration: BoxDecoration(
                  color: Colors.white,
                  borderRadius: BorderRadius.circular(18),
                  border: Border.all(color: AppTheme.border),
                ),
                child: const Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'HƯỚNG DẪN NHẬN TIỀN',
                      style: TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.bold,
                        color: AppTheme.textPrimary,
                      ),
                    ),
                    SizedBox(height: 16),
                    _InstructionItem(
                      number: '1',
                      title: 'Sao chép số tài khoản',
                      description: 'Nhấn biểu tượng sao chép trên thẻ tài khoản.',
                    ),
                    SizedBox(height: 14),
                    _InstructionItem(
                      number: '2',
                      title: 'Chia sẻ thông tin',
                      description: 'Gửi thông tin tài khoản cho người chuyển tiền.',
                    ),
                    SizedBox(height: 14),
                    _InstructionItem(
                      number: '3',
                      title: 'Kiểm tra giao dịch',
                      description: 'Theo dõi lịch sử giao dịch trong ứng dụng.',
                    ),
                  ],
                ),
              ),

              const SizedBox(height: 22),

              SizedBox(
                height: 54,
                child: ElevatedButton.icon(
                  onPressed: () => _shareInfo(context),
                  icon: const Icon(Icons.share_rounded),
                  label: const Text('CHIA SẺ THÔNG TIN'),
                  style: ElevatedButton.styleFrom(
                    backgroundColor: AppTheme.primary,
                    foregroundColor: Colors.white,
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(14),
                    ),
                  ),
                ),
              ),

              const SizedBox(height: 16),

              Container(
                padding: const EdgeInsets.all(15),
                decoration: BoxDecoration(
                  color: const Color(0xFFFFF4E5),
                  borderRadius: BorderRadius.circular(14),
                ),
                child: const Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Icon(
                      Icons.info_outline_rounded,
                      color: Colors.orange,
                    ),
                    SizedBox(width: 10),
                    Expanded(
                      child: Text(
                        'Chức năng nhận tiền đang sử dụng dữ liệu '
                        'mô phỏng. Ứng dụng chưa kết nối ngân hàng '
                        'và không thực hiện giao dịch tiền thật.',
                        style: TextStyle(
                          fontSize: 12,
                          color: AppTheme.textPrimary,
                          height: 1.5,
                        ),
                      ),
                    ),
                  ],
                ),
              ),

              const SizedBox(height: 20),
            ],
          ),
        ),
      ),
    );
  }
}

class _InstructionItem extends StatelessWidget {
  final String number;
  final String title;
  final String description;

  const _InstructionItem({
    required this.number,
    required this.title,
    required this.description,
  });

  @override
  Widget build(BuildContext context) {
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Container(
          width: 30,
          height: 30,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            color: const Color(0xFFEAF1FA),
            borderRadius: BorderRadius.circular(10),
          ),
          child: Text(
            number,
            style: const TextStyle(
              color: AppTheme.primary,
              fontWeight: FontWeight.bold,
            ),
          ),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                title,
                style: const TextStyle(
                  fontSize: 14,
                  fontWeight: FontWeight.w600,
                  color: AppTheme.textPrimary,
                ),
              ),
              const SizedBox(height: 4),
              Text(
                description,
                style: const TextStyle(
                  fontSize: 12,
                  color: AppTheme.textSecondary,
                  height: 1.4,
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
