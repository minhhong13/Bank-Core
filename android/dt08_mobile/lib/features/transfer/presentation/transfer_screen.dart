import 'package:flutter/material.dart';

import '../../../../core/theme/app_theme.dart';
import '../../auth/domain/entities/auth_user.dart';
import 'transfer_result_screen.dart';

class TransferScreen extends StatefulWidget {
  const TransferScreen({super.key, required this.user});

  final AuthUser user;

  @override
  State<TransferScreen> createState() => _TransferScreenState();
}

class _TransferScreenState extends State<TransferScreen> {
  final _formKey = GlobalKey<FormState>();

  final _accountController = TextEditingController();
  final _nameController = TextEditingController();
  final _bankController = TextEditingController(text: 'DT08 Banking');
  final _amountController = TextEditingController();
  final _descriptionController = TextEditingController(
    text: 'Chuyen tien',
  );

  @override
  void dispose() {
    _accountController.dispose();
    _nameController.dispose();
    _bankController.dispose();
    _amountController.dispose();
    _descriptionController.dispose();
    super.dispose();
  }

  String _formatMoney(int amount) {
    final formatted = amount.toString().replaceAllMapped(
      RegExp(r'\B(?=(\d{3})+(?!\d))'),
      (match) => '.',
    );
    return '$formatted ₫';
  }

  void _confirmTransfer() {
    FocusScope.of(context).unfocus();

    if (!_formKey.currentState!.validate()) return;

    final amount = int.tryParse(_amountController.text.trim());
    if (amount == null || amount <= 0) return;

    showDialog<void>(
      context: context,
      builder: (dialogContext) {
        return AlertDialog(
          title: const Text('Xác nhận thông tin'),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              _detail('Người nhận', _nameController.text.trim()),
              _detail('Số tài khoản', _accountController.text.trim()),
              _detail('Ngân hàng', _bankController.text.trim()),
              _detail('Số tiền', _formatMoney(amount)),
              _detail('Nội dung', _descriptionController.text.trim()),
              const SizedBox(height: 12),
              const Text(
                'Đây là giao diện mô phỏng. Chưa có tiền thật được chuyển.',
                style: TextStyle(
                  color: AppTheme.error,
                  fontSize: 12,
                ),
              ),
            ],
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(dialogContext),
              child: const Text('Quay lại'),
            ),
            ElevatedButton(
              onPressed: () {
                Navigator.of(dialogContext).pop();
                Navigator.of(context).push(
                  MaterialPageRoute(
                    builder: (_) => TransferResultScreen(
                      recipientName: _nameController.text.trim(),
                      accountNumber: _accountController.text.trim(),
                      bankName: _bankController.text.trim(),
                      amount: amount,
                      description: _descriptionController.text.trim().isEmpty
                          ? 'Không có nội dung'
                          : _descriptionController.text.trim(),
                    ),
                  ),
                );
              },
              style: ElevatedButton.styleFrom(
                backgroundColor: AppTheme.primary,
                foregroundColor: Colors.white,
              ),
              child: const Text('XÁC NHẬN MÔ PHỎNG'),
            ),
          ],
        );
      },
    );
  }

  Widget _detail(String title, String value) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 5),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Expanded(
            flex: 4,
            child: Text(
              title,
              style: const TextStyle(
                color: AppTheme.textSecondary,
                fontSize: 12,
              ),
            ),
          ),
          Expanded(
            flex: 6,
            child: Text(
              value,
              textAlign: TextAlign.end,
              style: const TextStyle(
                color: AppTheme.textPrimary,
                fontWeight: FontWeight.w600,
                fontSize: 12,
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildLabel(String text) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 9),
      child: Text(
        text,
        style: const TextStyle(
          color: AppTheme.textPrimary,
          fontWeight: FontWeight.w600,
          fontSize: 14,
        ),
      ),
    );
  }

  InputDecoration _decoration(String hint, IconData icon) {
    return InputDecoration(
      hintText: hint,
      prefixIcon: Icon(icon),
      filled: true,
      fillColor: Colors.white,
      border: OutlineInputBorder(
        borderRadius: BorderRadius.circular(13),
      ),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(13),
        borderSide: const BorderSide(color: AppTheme.border),
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(13),
        borderSide: const BorderSide(
          color: AppTheme.primary,
          width: 1.5,
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final displayName = widget.user.fullName.trim().isNotEmpty
        ? widget.user.fullName
        : widget.user.username;

    return Scaffold(
      backgroundColor: AppTheme.background,
      appBar: AppBar(
        title: const Text(
          'Chuyển tiền',
          style: TextStyle(fontWeight: FontWeight.bold),
        ),
        backgroundColor: AppTheme.background,
        foregroundColor: AppTheme.textPrimary,
        elevation: 0,
      ),
      body: SafeArea(
        child: Form(
          key: _formKey,
          child: SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(20, 12, 20, 28),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Container(
                  padding: const EdgeInsets.all(18),
                  decoration: BoxDecoration(
                    color: AppTheme.primary,
                    borderRadius: BorderRadius.circular(18),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      const Text(
                        'TÀI KHOẢN NGUỒN',
                        style: TextStyle(
                          color: Colors.white70,
                          fontSize: 11,
                          letterSpacing: 1,
                        ),
                      ),
                      const SizedBox(height: 12),
                      Text(
                        displayName,
                        style: const TextStyle(
                          color: Colors.white,
                          fontWeight: FontWeight.bold,
                          fontSize: 16,
                        ),
                      ),
                      const SizedBox(height: 5),
                      const Text(
                        'Chưa có tài khoản nguồn',
                        style: TextStyle(
                          color: Colors.white70,
                          fontSize: 12,
                        ),
                      ),
                      const SizedBox(height: 16),
                      const Divider(color: Colors.white30),
                      const Text(
                        'Số dư khả dụng',
                        style: TextStyle(
                          color: Colors.white70,
                          fontSize: 12,
                        ),
                      ),
                      const SizedBox(height: 5),
                      const Text(
                        'Chưa có dữ liệu',
                        style: TextStyle(
                          color: Colors.white,
                          fontWeight: FontWeight.bold,
                          fontSize: 23,
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 26),
                const Text(
                  'THÔNG TIN NGƯỜI NHẬN',
                  style: TextStyle(
                    color: AppTheme.textSecondary,
                    fontSize: 12,
                    fontWeight: FontWeight.bold,
                    letterSpacing: 0.7,
                  ),
                ),
                const SizedBox(height: 18),

                _buildLabel('Số tài khoản người nhận'),
                TextFormField(
                  controller: _accountController,
                  keyboardType: TextInputType.number,
                  decoration: _decoration(
                    'Nhập số tài khoản',
                    Icons.account_balance_outlined,
                  ),
                  validator: (value) {
                    final account = value?.trim() ?? '';
                    if (account.isEmpty) {
                      return 'Vui lòng nhập số tài khoản';
                    }
                    if (!RegExp(r'^\d{6,20}$').hasMatch(account)) {
                      return 'Số tài khoản phải có 6–20 chữ số';
                    }
                    return null;
                  },
                ),

                const SizedBox(height: 18),
                _buildLabel('Tên người nhận'),
                TextFormField(
                  controller: _nameController,
                  textCapitalization: TextCapitalization.words,
                  decoration: _decoration(
                    'Nhập tên người nhận',
                    Icons.person_outline,
                  ),
                  validator: (value) {
                    if (value == null || value.trim().isEmpty) {
                      return 'Vui lòng nhập tên người nhận';
                    }
                    return null;
                  },
                ),

                const SizedBox(height: 18),
                _buildLabel('Ngân hàng nhận'),
                TextFormField(
                  controller: _bankController,
                  decoration: _decoration(
                    'Nhập tên ngân hàng',
                    Icons.account_balance,
                  ),
                  validator: (value) {
                    if (value == null || value.trim().isEmpty) {
                      return 'Vui lòng nhập ngân hàng nhận';
                    }
                    return null;
                  },
                ),

                const SizedBox(height: 18),
                _buildLabel('Số tiền chuyển (VND)'),
                TextFormField(
                  controller: _amountController,
                  keyboardType: TextInputType.number,
                  decoration: _decoration(
                    'Nhập số tiền cần chuyển',
                    Icons.payments_outlined,
                  ),
                  validator: (value) {
                    final amount = int.tryParse(value?.trim() ?? '');
                    if (amount == null || amount <= 0) {
                      return 'Vui lòng nhập số tiền hợp lệ';
                    }
                    return null;
                  },
                ),

                const SizedBox(height: 18),
                _buildLabel('Nội dung chuyển tiền'),
                TextFormField(
                  controller: _descriptionController,
                  maxLines: 3,
                  maxLength: 150,
                  decoration: _decoration(
                    'Nhập nội dung chuyển tiền',
                    Icons.edit_note,
                  ),
                ),

                const SizedBox(height: 26),
                SizedBox(
                  height: 54,
                  child: ElevatedButton.icon(
                    onPressed: _confirmTransfer,
                    icon: const Icon(Icons.arrow_forward_rounded),
                    label: const Text(
                      'TIẾP TỤC',
                      style: TextStyle(
                        fontWeight: FontWeight.bold,
                        fontSize: 15,
                      ),
                    ),
                    style: ElevatedButton.styleFrom(
                      backgroundColor: AppTheme.primary,
                      foregroundColor: Colors.white,
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(14),
                      ),
                    ),
                  ),
                ),
                const SizedBox(height: 14),
                const Text(
                  'Lưu ý: Đây là giao diện thử nghiệm sử dụng dữ liệu mẫu. '
                  'Không thực hiện giao dịch ngân hàng thật.',
                  textAlign: TextAlign.center,
                  style: TextStyle(
                    color: AppTheme.textSecondary,
                    fontSize: 11,
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
