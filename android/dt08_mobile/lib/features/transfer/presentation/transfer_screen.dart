import 'package:dio/dio.dart';
import 'package:flutter/material.dart';

import '../../../../core/theme/app_theme.dart';
import '../../account/data/datasources/account_remote_data_source.dart';
import '../../account/data/models/bank_account.dart';
import '../../auth/domain/entities/auth_user.dart';
import '../data/datasources/transfer_remote_data_source.dart';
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
  final _amountController = TextEditingController();
  final _descriptionController = TextEditingController(text: 'Chuyen tien');

  final _accountSource = AccountRemoteDataSource();
  final _transferSource = TransferRemoteDataSource();

  late Future<List<BankAccount>> _accountsFuture;
  List<BankAccount> _accounts = [];
  BankAccount? _selectedAccount;
  TransferRecipient? _recipient;

  bool _lookingUp = false;
  bool _transferring = false;

  @override
  void initState() {
    super.initState();
    _accountsFuture = _loadAccounts();
  }

  Future<List<BankAccount>> _loadAccounts() async {
    final accounts = await _accountSource.getMyAccounts();
    _accounts = accounts;
    if (accounts.isNotEmpty) {
      _selectedAccount ??= accounts.first;
    }
    return accounts;
  }

  @override
  void dispose() {
    _accountController.dispose();
    _amountController.dispose();
    _descriptionController.dispose();
    super.dispose();
  }

  String _formatMoney(num amount) {
    final value = amount.toStringAsFixed(0);
    return '${value.replaceAllMapped(RegExp(r'\B(?=(\d{3})+(?!\d))'), (m) => '.')} đ';
  }

  String _errorMessage(Object error) {
    if (error is DioException) {
      final status = error.response?.statusCode;
      final data = error.response?.data;
      final serverMessage = data is Map
          ? (data['message'] ?? data['detail'])?.toString()
          : null;

      if (status == 401) return 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.';
      if (status == 403) return 'Bạn không có quyền sử dụng tài khoản nguồn.';
      if (status == 404) return 'Không tìm thấy tài khoản nhận hoặc tài khoản nguồn.';
      if (status == 400) return serverMessage ?? 'Thông tin chuyển tiền không hợp lệ hoặc số dư không đủ.';
      if (error.type == DioExceptionType.connectionTimeout ||
          error.type == DioExceptionType.connectionError) {
        return 'Không kết nối được máy chủ DT08. Hãy kiểm tra backend.';
      }
      return serverMessage ?? 'Không thể thực hiện yêu cầu. Mã lỗi: ${status ?? 'không rõ'}.';
    }
    return error.toString().replaceFirst('Exception: ', '');
  }

  Future<void> _findRecipient() async {
    FocusScope.of(context).unfocus();
    final number = _accountController.text.trim();

    if (!RegExp(r'^[A-Za-z0-9]{6,30}$').hasMatch(number)) {
      setState(() => _recipient = null);
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Số tài khoản gồm 6–30 chữ cái hoặc chữ số.'),
        ),
      );
      return;
    }

    setState(() {
      _lookingUp = true;
      _recipient = null;
    });

    try {
      final recipient = await _transferSource.findRecipient(number);
      if (!mounted) return;
      setState(() => _recipient = recipient);
    } catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(_errorMessage(error))),
      );
    } finally {
      if (mounted) setState(() => _lookingUp = false);
    }
  }

  Future<void> _confirmTransfer() async {
    FocusScope.of(context).unfocus();

    if (!_formKey.currentState!.validate()) return;

    final source = _selectedAccount;
    final recipient = _recipient;
    final amount = num.tryParse(_amountController.text.trim());

    if (source == null || recipient == null || amount == null || amount <= 0) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Vui lòng chọn tài khoản và tra cứu người nhận hợp lệ.'),
        ),
      );
      return;
    }

    if (recipient.accountNumber == source.accountNumber) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Không thể chuyển tiền vào chính tài khoản nguồn.'),
        ),
      );
      return;
    }

    if (source.balance < amount) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Số dư tài khoản nguồn không đủ.')),
      );
      return;
    }

    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Xác nhận chuyển tiền'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            _detail('Tài khoản nguồn', source.accountNumber),
            _detail('Người nhận', recipient.fullName),
            _detail('Tài khoản nhận', recipient.accountNumber),
            _detail('Số tiền', _formatMoney(amount)),
            _detail(
              'Nội dung',
              _descriptionController.text.trim().isEmpty
                  ? 'Không có nội dung'
                  : _descriptionController.text.trim(),
            ),
            const SizedBox(height: 12),
            const Text(
              'Đây là giao dịch thử nghiệm trên cơ sở dữ liệu H2 demo.',
              style: TextStyle(
                color: AppTheme.textSecondary,
                fontSize: 12,
              ),
            ),
          ],
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('Quay lại'),
          ),
          ElevatedButton(
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('XÁC NHẬN'),
          ),
        ],
      ),
    );

    if (confirmed != true || !mounted) return;
    await _executeTransfer(source, recipient, amount);
  }

  Future<void> _executeTransfer(
    BankAccount source,
    TransferRecipient recipient,
    num amount,
  ) async {
    setState(() => _transferring = true);

    try {
      final result = await _transferSource.transfer(
        sourceAccountId: source.accountId,
        destinationAccountNumber: recipient.accountNumber,
        amount: amount,
        description: _descriptionController.text.trim().isEmpty
            ? 'Khong co noi dung'
            : _descriptionController.text.trim(),
      );

      if (!mounted) return;

      if (result.status != 'THANH_CONG') {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text('Giao dịch chưa thành công: ${result.status}'),
          ),
        );
        return;
      }

      await Navigator.of(context).push(
        MaterialPageRoute(
          builder: (_) => TransferResultScreen(
            recipientName: recipient.fullName,
            accountNumber: result.destinationAccount,
            bankName: 'DT08 Banking - H2 Demo',
            amount: amount.round(),
            description: _descriptionController.text.trim().isEmpty
                ? 'Khong co noi dung'
                : _descriptionController.text.trim(),
            transactionCode: result.transactionCode,
            remainingBalance: result.remainingBalance,
          ),
        ),
      );
    } catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(_errorMessage(error))),
      );
    } finally {
      if (mounted) setState(() => _transferring = false);
    }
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

  Widget _label(String text) => Padding(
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
        child: FutureBuilder<List<BankAccount>>(
          future: _accountsFuture,
          builder: (context, snapshot) {
            if (snapshot.connectionState == ConnectionState.waiting) {
              return const Center(child: CircularProgressIndicator());
            }

            if (snapshot.hasError) {
              return Center(
                child: Padding(
                  padding: const EdgeInsets.all(24),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(_errorMessage(snapshot.error!)),
                      const SizedBox(height: 12),
                      ElevatedButton(
                        onPressed: () => setState(() {
                          _accountsFuture = _loadAccounts();
                        }),
                        child: const Text('Thử lại'),
                      ),
                    ],
                  ),
                ),
              );
            }

            if (_accounts.isEmpty) {
              return const Center(
                child: Text('Bạn chưa có tài khoản nguồn.'),
              );
            }

            return Form(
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
                          const SizedBox(height: 12),
                          DropdownButtonFormField<BankAccount>(
                            initialValue: _selectedAccount,
                            isExpanded: true,
                            dropdownColor: Colors.white,
                            decoration: const InputDecoration(
                              filled: true,
                              fillColor: Colors.white,
                              border: OutlineInputBorder(),
                            ),
                            selectedItemBuilder: (context) {
                              return _accounts.map((account) {
                                return Align(
                                  alignment: Alignment.centerLeft,
                                  child: Text(
                                    '${account.accountNumber} (${account.accountTypeName})',
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                  ),
                                );
                              }).toList();
                            },
                            items: _accounts.map((account) {
                              return DropdownMenuItem<BankAccount>(
                                value: account,
                                child: SizedBox(
                                  width: double.infinity,
                                  child: Text(
                                    '${account.accountNumber} (${account.accountTypeName})',
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                  ),
                                ),
                              );
                            }).toList(),
                            onChanged: (account) {
                              setState(() => _selectedAccount = account);
                            },
                          ),
                          const SizedBox(height: 14),
                          const Text(
                            'Số dư khả dụng',
                            style: TextStyle(
                              color: Colors.white70,
                              fontSize: 12,
                            ),
                          ),
                          const SizedBox(height: 5),
                          Text(
                            _selectedAccount == null
                                ? 'Chưa có dữ liệu'
                                : _formatMoney(_selectedAccount!.balance),
                            style: const TextStyle(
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
                    _label('Số tài khoản người nhận'),
                    TextFormField(
                      controller: _accountController,
                      textCapitalization: TextCapitalization.characters,
                      onChanged: (_) => setState(() => _recipient = null),
                      onFieldSubmitted: (_) => _findRecipient(),
                      decoration: _decoration(
                        'Nhập số tài khoản',
                        Icons.account_balance_outlined,
                      ),
                      validator: (value) {
                        final account = value?.trim() ?? '';
                        if (!RegExp(r'^[A-Za-z0-9]{6,30}$').hasMatch(account)) {
                          return 'Nhập 6–30 chữ cái hoặc chữ số';
                        }
                        return null;
                      },
                    ),
                    const SizedBox(height: 10),
                    OutlinedButton.icon(
                      onPressed: _lookingUp ? null : _findRecipient,
                      icon: _lookingUp
                          ? const SizedBox(
                              width: 18,
                              height: 18,
                              child: CircularProgressIndicator(strokeWidth: 2),
                            )
                          : const Icon(Icons.search),
                      label: Text(
                        _lookingUp
                            ? 'Đang tra cứu...'
                            : 'Tra cứu người nhận',
                      ),
                    ),
                    if (_recipient != null) ...[
                      const SizedBox(height: 10),
                      Container(
                        padding: const EdgeInsets.all(14),
                        decoration: BoxDecoration(
                          color: Colors.green.withValues(alpha: 0.08),
                          borderRadius: BorderRadius.circular(12),
                          border: Border.all(
                            color: Colors.green.withValues(alpha: 0.4),
                          ),
                        ),
                        child: Row(
                          children: [
                            const Icon(
                              Icons.verified_user,
                              color: Colors.green,
                            ),
                            const SizedBox(width: 10),
                            Expanded(
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(
                                    _recipient!.fullName,
                                    style: const TextStyle(
                                      fontWeight: FontWeight.bold,
                                    ),
                                  ),
                                  Text(
                                    _recipient!.accountNumber,
                                    style: const TextStyle(fontSize: 12),
                                  ),
                                ],
                              ),
                            ),
                          ],
                        ),
                      ),
                    ],
                    const SizedBox(height: 18),
                    _label('Số tiền chuyển (VND)'),
                    TextFormField(
                      controller: _amountController,
                      keyboardType: const TextInputType.numberWithOptions(
                        decimal: true,
                      ),
                      decoration: _decoration(
                        'Nhập số tiền cần chuyển',
                        Icons.payments_outlined,
                      ),
                      validator: (value) {
                        final amount = num.tryParse(value?.trim() ?? '');
                        if (amount == null || amount <= 0) {
                          return 'Nhập số tiền hợp lệ';
                        }
                        if (amount > 9999999999999999) {
                          return 'Số tiền vượt giới hạn';
                        }
                        return null;
                      },
                    ),
                    const SizedBox(height: 18),
                    _label('Nội dung chuyển tiền'),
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
                        onPressed: _transferring ? null : _confirmTransfer,
                        icon: _transferring
                            ? const SizedBox(
                                width: 20,
                                height: 20,
                                child: CircularProgressIndicator(
                                  strokeWidth: 2,
                                  color: Colors.white,
                                ),
                              )
                            : const Icon(Icons.arrow_forward_rounded),
                        label: Text(
                          _transferring ? 'ĐANG XỬ LÝ...' : 'TIẾP TỤC',
                          style: const TextStyle(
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
                      'Chỉ sử dụng dữ liệu giả lập trên H2 demo của dự án DT08.',
                      textAlign: TextAlign.center,
                      style: TextStyle(
                        color: AppTheme.textSecondary,
                        fontSize: 11,
                      ),
                    ),
                  ],
                ),
              ),
            );
          },
        ),
      ),
    );
  }
}
