import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../../../core/theme/app_theme.dart';
import '../../auth/domain/entities/auth_user.dart';
import '../data/datasources/account_remote_data_source.dart';
import '../data/models/bank_account.dart';
import 'account_detail_screen.dart';

class AccountScreen extends StatefulWidget {
  const AccountScreen({super.key, required this.user});

  final AuthUser user;

  @override
  State<AccountScreen> createState() => _AccountScreenState();
}

class _AccountScreenState extends State<AccountScreen> {
  late final AccountRemoteDataSource _dataSource;
  late Future<List<BankAccount>> _accountsFuture;

  @override
  void initState() {
    super.initState();
    _dataSource = AccountRemoteDataSource();
    _loadAccounts();
  }

  void _loadAccounts() {
    _accountsFuture = _dataSource.getMyAccounts();
  }

  String _formatMoney(num amount, String currency) {
    final value = amount.toStringAsFixed(0);
    final formatted = value.replaceAllMapped(
      RegExp(r'\B(?=(\d{3})+(?!\d))'),
      (match) => '.',
    );
    return '$formatted $currency';
  }

  Future<void> _copyAccountNumber(String accountNumber) async {
    await Clipboard.setData(ClipboardData(text: accountNumber));
    if (!mounted) return;

    ScaffoldMessenger.of(context).showSnackBar(
      const SnackBar(content: Text('Đã sao chép số tài khoản')),
    );
  }

  void _retry() {
    setState(_loadAccounts);
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppTheme.background,
      appBar: AppBar(
        title: const Text(
          'Tài khoản',
          style: TextStyle(fontWeight: FontWeight.bold),
        ),
        backgroundColor: Colors.white,
        foregroundColor: AppTheme.textPrimary,
        elevation: 0,
        actions: [
          IconButton(
            tooltip: 'Tải lại',
            onPressed: _retry,
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
      body: FutureBuilder<List<BankAccount>>(
        future: _accountsFuture,
        builder: (context, snapshot) {
          if (snapshot.connectionState == ConnectionState.waiting) {
            return const Center(child: CircularProgressIndicator());
          }

          if (snapshot.hasError) {
            return _messageState(
              icon: Icons.cloud_off_outlined,
              title: 'Không tải được tài khoản',
              message: 'Không thể lấy dữ liệu từ máy chủ. '
                  'Hãy kiểm tra kết nối và đăng nhập lại nếu phiên đã hết hạn.',
              action: true,
            );
          }

          final accounts = snapshot.data ?? [];

          if (accounts.isEmpty) {
            return _messageState(
              icon: Icons.account_balance_wallet_outlined,
              title: 'Chưa có tài khoản',
              message: 'Chưa tìm thấy tài khoản nào trong dữ liệu kiểm thử '
                  'của khách hàng này.',
            );
          }

          return RefreshIndicator(
            onRefresh: () async {
              setState(_loadAccounts);
              await _accountsFuture;
            },
            child: ListView(
              padding: const EdgeInsets.all(20),
              children: [
                const Text(
                  'Thông tin chủ tài khoản',
                  style: TextStyle(
                    fontSize: 18,
                    fontWeight: FontWeight.bold,
                    color: AppTheme.textPrimary,
                  ),
                ),
                const SizedBox(height: 14),
                _infoTile(
                  icon: Icons.person_outline,
                  label: 'Họ và tên',
                  value: widget.user.fullName.trim().isNotEmpty
                      ? widget.user.fullName
                      : widget.user.username,
                ),
                _infoTile(
                  icon: Icons.badge_outlined,
                  label: 'Mã khách hàng',
                  value: widget.user.customerId.isNotEmpty
                      ? widget.user.customerId
                      : '—',
                ),
                const SizedBox(height: 14),
                const Text(
                  'Danh sách tài khoản',
                  style: TextStyle(
                    fontSize: 18,
                    fontWeight: FontWeight.bold,
                    color: AppTheme.textPrimary,
                  ),
                ),
                const SizedBox(height: 14),
                ...accounts.map(_accountCard),
                const SizedBox(height: 12),
                const Text(
                  'Dữ liệu hiển thị lấy từ API của môi trường kiểm thử DT08.',
                  style: TextStyle(
                    color: AppTheme.textSecondary,
                    fontSize: 12,
                  ),
                ),
              ],
            ),
          );
        },
      ),
    );
  }

  Widget _accountCard(BankAccount account) {
    return InkWell(
      borderRadius: BorderRadius.circular(18),
      onTap: () {
        Navigator.push(
          context,
          MaterialPageRoute(
            builder: (_) => AccountDetailScreen(account: account),
          ),
        );
      },
      child: Container(
        margin: const EdgeInsets.only(bottom: 16),
        padding: const EdgeInsets.all(20),
        decoration: BoxDecoration(
          color: AppTheme.primary,
          borderRadius: BorderRadius.circular(18),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Row(
              children: [
                Icon(Icons.account_balance_wallet_rounded,
                    color: Colors.white, size: 32),
                Spacer(),
                Icon(Icons.arrow_forward_ios_rounded,
                    color: Colors.white70, size: 17),
              ],
            ),
            const SizedBox(height: 18),
            const Text('SỐ DƯ TÀI KHOẢN',
                style: TextStyle(color: Colors.white70, fontSize: 12)),
            const SizedBox(height: 8),
            Text(
              _formatMoney(account.balance, account.currency),
              style: const TextStyle(
                color: Colors.white,
                fontSize: 25,
                fontWeight: FontWeight.bold,
              ),
            ),
            const SizedBox(height: 18),
            Text(
              account.accountTypeName.isNotEmpty
                  ? account.accountTypeName
                  : account.accountType,
              style: const TextStyle(color: Colors.white, fontSize: 14),
            ),
            const Divider(color: Colors.white30, height: 28),
            Row(
              children: [
                const Expanded(
                  child: Text('Số tài khoản',
                      style: TextStyle(color: Colors.white70, fontSize: 12)),
                ),
                IconButton(
                  tooltip: 'Sao chép số tài khoản',
                  onPressed: account.accountNumber.isEmpty
                      ? null
                      : () => _copyAccountNumber(account.accountNumber),
                  icon: const Icon(Icons.copy, color: Colors.white),
                ),
              ],
            ),
            SelectableText(
              account.accountNumber.isNotEmpty
                  ? account.accountNumber
                  : 'Chưa có số tài khoản',
              style: const TextStyle(
                color: Colors.white,
                fontSize: 18,
                fontWeight: FontWeight.bold,
              ),
            ),
            const SizedBox(height: 12),
            Text(
              'Trạng thái: ${account.status.isEmpty ? 'Chưa xác định' : account.status}',
              style: const TextStyle(color: Colors.white70, fontSize: 12),
            ),
            Text(
              'Mã chi nhánh: ${account.branchId}',
              style: const TextStyle(color: Colors.white70, fontSize: 12),
            ),
            const SizedBox(height: 10),
            const Text('Nhấn để xem chi tiết',
                style: TextStyle(
                  color: Colors.white70,
                  fontSize: 12,
                  fontStyle: FontStyle.italic,
                )),
          ],
        ),
      ),
    );
  }
  Widget _messageState({
    required IconData icon,
    required String title,
    required String message,
    bool action = false,
  }) {
    return Center(
      child: Padding(
        padding: const EdgeInsets.all(28),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(icon, size: 56, color: AppTheme.textSecondary),
            const SizedBox(height: 16),
            Text(
              title,
              textAlign: TextAlign.center,
              style: const TextStyle(
                fontSize: 18,
                fontWeight: FontWeight.bold,
                color: AppTheme.textPrimary,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              message,
              textAlign: TextAlign.center,
              style: const TextStyle(color: AppTheme.textSecondary),
            ),
            if (action) ...[
              const SizedBox(height: 18),
              ElevatedButton.icon(
                onPressed: _retry,
                icon: const Icon(Icons.refresh),
                label: const Text('Thử lại'),
              ),
            ],
          ],
        ),
      ),
    );
  }

  Widget _infoTile({
    required IconData icon,
    required String label,
    required String value,
  }) {
    return Container(
      margin: const EdgeInsets.only(bottom: 12),
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 15),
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
                Text(
                  value,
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
