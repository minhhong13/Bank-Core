import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../../../core/theme/app_theme.dart';
import '../data/models/bank_account.dart';

class AccountDetailScreen extends StatelessWidget {
  const AccountDetailScreen({
    super.key,
    required this.account,
  });

  final BankAccount account;

  String _formatMoney(num amount, String currency) {
    final value = amount.toStringAsFixed(0);
    final formatted = value.replaceAllMapped(
      RegExp(r'\B(?=(\d{3})+(?!\d))'),
      (match) => '.',
    );
    return '$formatted $currency';
  }

  String _formatDate(String? value) {
    if (value == null || value.isEmpty) return 'Chưa có thông tin';

    final date = DateTime.tryParse(value);
    if (date == null) return 'Chưa có thông tin';

    final local = date.toLocal();
    return '${local.day.toString().padLeft(2, '0')}/'
        '${local.month.toString().padLeft(2, '0')}/'
        '${local.year} '
        '${local.hour.toString().padLeft(2, '0')}:'
        '${local.minute.toString().padLeft(2, '0')}';
  }

  String _statusLabel(String status) {
    switch (status.toUpperCase()) {
      case 'HOAT_DONG':
        return 'Đang hoạt động';
      case 'TAM_KHOA':
        return 'Tạm khóa';
      case 'DA_DONG':
        return 'Đã đóng';
      default:
        return status.isEmpty ? 'Chưa xác định' : status;
    }
  }

  Future<void> _copyAccountNumber(BuildContext context) async {
    if (account.accountNumber.isEmpty) return;

    await Clipboard.setData(
      ClipboardData(text: account.accountNumber),
    );

    if (!context.mounted) return;

    ScaffoldMessenger.of(context).showSnackBar(
      const SnackBar(content: Text('Đã sao chép số tài khoản')),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppTheme.background,
      appBar: AppBar(
        title: const Text(
          'Chi tiết tài khoản',
          style: TextStyle(fontWeight: FontWeight.bold),
        ),
        backgroundColor: Colors.white,
        foregroundColor: AppTheme.textPrimary,
        elevation: 0,
      ),
      body: ListView(
        padding: const EdgeInsets.all(20),
        children: [
          Container(
            padding: const EdgeInsets.all(22),
            decoration: BoxDecoration(
              color: AppTheme.primary,
              borderRadius: BorderRadius.circular(20),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Icon(
                  Icons.account_balance_wallet_rounded,
                  color: Colors.white,
                  size: 34,
                ),
                const SizedBox(height: 20),
                const Text(
                  'SỐ DƯ HIỆN TẠI',
                  style: TextStyle(
                    color: Colors.white70,
                    fontSize: 12,
                  ),
                ),
                const SizedBox(height: 8),
                Text(
                  _formatMoney(account.balance, account.currency),
                  style: const TextStyle(
                    color: Colors.white,
                    fontSize: 27,
                    fontWeight: FontWeight.bold,
                  ),
                ),
                const SizedBox(height: 22),
                Text(
                  account.accountTypeName.isNotEmpty
                      ? account.accountTypeName
                      : account.accountType,
                  style: const TextStyle(
                    color: Colors.white,
                    fontSize: 15,
                  ),
                ),
                const SizedBox(height: 8),
                Row(
                  children: [
                    Expanded(
                      child: SelectableText(
                        account.accountNumber.isEmpty
                            ? 'Chưa có số tài khoản'
                            : account.accountNumber,
                        style: const TextStyle(
                          color: Colors.white,
                          fontSize: 19,
                          fontWeight: FontWeight.bold,
                        ),
                      ),
                    ),
                    IconButton(
                      tooltip: 'Sao chép số tài khoản',
                      onPressed: () => _copyAccountNumber(context),
                      icon: const Icon(
                        Icons.copy,
                        color: Colors.white,
                      ),
                    ),
                  ],
                ),
              ],
            ),
          ),
          const SizedBox(height: 24),
          const Text(
            'Thông tin tài khoản',
            style: TextStyle(
              fontSize: 18,
              fontWeight: FontWeight.bold,
              color: AppTheme.textPrimary,
            ),
          ),
          const SizedBox(height: 12),
          _detailTile(
            icon: Icons.numbers,
            label: 'Mã tài khoản',
            value: account.accountId.toString(),
          ),
          _detailTile(
            icon: Icons.credit_card,
            label: 'Số tài khoản',
            value: account.accountNumber,
          ),
          _detailTile(
            icon: Icons.category_outlined,
            label: 'Mã loại tài khoản',
            value: account.accountType,
          ),
          _detailTile(
            icon: Icons.account_balance_outlined,
            label: 'Mã chi nhánh',
            value: account.branchId.toString(),
          ),
          _detailTile(
            icon: Icons.verified_outlined,
            label: 'Trạng thái',
            value: _statusLabel(account.status),
          ),
          _detailTile(
            icon: Icons.calendar_today_outlined,
            label: 'Ngày mở tài khoản',
            value: _formatDate(account.openedAt),
          ),
          _detailTile(
            icon: Icons.currency_exchange,
            label: 'Loại tiền',
            value: account.currency,
          ),
        ],
      ),
    );
  }

  Widget _detailTile({
    required IconData icon,
    required String label,
    required String value,
  }) {
    return Container(
      margin: const EdgeInsets.only(bottom: 11),
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(14),
      ),
      child: Row(
        children: [
          Icon(icon, color: AppTheme.primary, size: 23),
          const SizedBox(width: 14),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  label,
                  style: const TextStyle(
                    color: AppTheme.textSecondary,
                    fontSize: 12,
                  ),
                ),
                const SizedBox(height: 5),
                SelectableText(
                  value.isEmpty ? 'Chưa có thông tin' : value,
                  style: const TextStyle(
                    color: AppTheme.textPrimary,
                    fontSize: 15,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
