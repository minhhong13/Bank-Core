import 'package:flutter/material.dart';

import '../../../../core/theme/app_theme.dart';
import '../data/datasources/transaction_remote_data_source.dart';
import '../data/models/bank_transaction.dart';

class TransactionHistoryScreen extends StatefulWidget {
  const TransactionHistoryScreen({super.key});

  @override
  State<TransactionHistoryScreen> createState() =>
      _TransactionHistoryScreenState();
}

class _TransactionHistoryScreenState
    extends State<TransactionHistoryScreen> {
  final TextEditingController _searchController =
      TextEditingController();
  final TransactionRemoteDataSource _dataSource =
      TransactionRemoteDataSource();

  late Future<List<BankTransaction>> _transactionsFuture;

  String _filter = 'Tất cả';

  final List<String> _filters = [
    'Tất cả',
    'Tiền vào',
    'Tiền ra',
  ];

  @override
  void initState() {
    super.initState();
    _loadTransactions();
  }

  void _loadTransactions() {
    _transactionsFuture = _dataSource.getMyTransactions();
  }

  List<BankTransaction> _filterTransactions(
    List<BankTransaction> transactions,
  ) {
    final keyword = _searchController.text.trim().toLowerCase();

    return transactions.where((transaction) {
      final matchesFilter = _filter == 'Tất cả' ||
          (_filter == 'Tiền vào' && transaction.isIncome) ||
          (_filter == 'Tiền ra' && !transaction.isIncome);

      final searchableText =
          '${transaction.transactionCode} '
          '${transaction.accountNumber} '
          '${transaction.description} '
          '${transaction.transactionType} '
          '${transaction.status}'.toLowerCase();

      return matchesFilter && searchableText.contains(keyword);
    }).toList();
  }

  String _formatMoney(num amount) {
    return amount.toStringAsFixed(0).replaceAllMapped(
      RegExp(r'\B(?=(\d{3})+(?!\d))'),
      (match) => ',',
    );
  }

  String _formatDate(DateTime? date) {
    if (date == null) return 'Chưa có thời gian';

    final day = date.day.toString().padLeft(2, '0');
    final month = date.month.toString().padLeft(2, '0');
    final hour = date.hour.toString().padLeft(2, '0');
    final minute = date.minute.toString().padLeft(2, '0');

    return '$day/$month/${date.year} • $hour:$minute';
  }

  String _statusLabel(String status) {
    switch (status.toUpperCase()) {
      case 'THANH_CONG':
        return 'Thành công';
      case 'DANG_XU_LY':
        return 'Đang xử lý';
      case 'THAT_BAI':
        return 'Thất bại';
      default:
        return status.isEmpty ? 'Chưa xác định' : status;
    }
  }

  Color _statusColor(String status) {
    switch (status.toUpperCase()) {
      case 'THANH_CONG':
        return Colors.green;
      case 'DANG_XU_LY':
        return Colors.orange;
      case 'THAT_BAI':
        return Colors.red;
      default:
        return AppTheme.textSecondary;
    }
  }

  Future<void> _refresh() async {
    setState(_loadTransactions);
    await _transactionsFuture;
  }

  @override
  void dispose() {
    _searchController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppTheme.background,
      appBar: AppBar(
        backgroundColor: Colors.white,
        elevation: 0,
        title: const Text(
          'Lịch sử giao dịch',
          style: TextStyle(
            color: AppTheme.textPrimary,
            fontWeight: FontWeight.bold,
          ),
        ),
        iconTheme: const IconThemeData(
          color: AppTheme.textPrimary,
        ),
        actions: [
          IconButton(
            tooltip: 'Tải lại',
            onPressed: () {
              setState(_loadTransactions);
            },
            icon: const Icon(Icons.refresh_rounded),
          ),
        ],
      ),
      body: Column(
        children: [
          Container(
            color: Colors.white,
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 18),
            child: Column(
              children: [
                TextField(
                  controller: _searchController,
                  onChanged: (_) => setState(() {}),
                  decoration: InputDecoration(
                    hintText: 'Tìm kiếm giao dịch...',
                    prefixIcon: const Icon(Icons.search_rounded),
                    suffixIcon: _searchController.text.isNotEmpty
                        ? IconButton(
                            icon: const Icon(Icons.clear),
                            onPressed: () {
                              _searchController.clear();
                              setState(() {});
                            },
                          )
                        : null,
                    filled: true,
                    fillColor: AppTheme.background,
                    border: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(14),
                      borderSide: BorderSide.none,
                    ),
                  ),
                ),
                const SizedBox(height: 14),
                Row(
                  children: _filters.map((filter) {
                    final selected = _filter == filter;

                    return Expanded(
                      child: Padding(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 3,
                        ),
                        child: ChoiceChip(
                          label: Center(child: Text(filter)),
                          selected: selected,
                          showCheckmark: false,
                          onSelected: (_) {
                            setState(() {
                              _filter = filter;
                            });
                          },
                          selectedColor:
                              AppTheme.primary.withValues(alpha: 0.12),
                          labelStyle: TextStyle(
                            color: selected
                                ? AppTheme.primary
                                : AppTheme.textSecondary,
                            fontWeight: FontWeight.w600,
                            fontSize: 12,
                          ),
                        ),
                      ),
                    );
                  }).toList(),
                ),
              ],
            ),
          ),
          Expanded(
            child: FutureBuilder<List<BankTransaction>>(
              future: _transactionsFuture,
              builder: (context, snapshot) {
                if (snapshot.connectionState ==
                    ConnectionState.waiting) {
                  return const Center(
                    child: CircularProgressIndicator(),
                  );
                }

                if (snapshot.hasError) {
                  return Center(
                    child: Padding(
                      padding: const EdgeInsets.all(24),
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          const Icon(
                            Icons.cloud_off_outlined,
                            size: 52,
                            color: AppTheme.textSecondary,
                          ),
                          const SizedBox(height: 12),
                          const Text(
                            'Không thể tải lịch sử giao dịch.',
                            textAlign: TextAlign.center,
                            style: TextStyle(
                              color: AppTheme.textPrimary,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                          const SizedBox(height: 8),
                          const Text(
                            'Vui lòng kiểm tra kết nối máy chủ demo.',
                            textAlign: TextAlign.center,
                            style: TextStyle(
                              color: AppTheme.textSecondary,
                            ),
                          ),
                          const SizedBox(height: 16),
                          ElevatedButton.icon(
                            onPressed: () {
                              setState(_loadTransactions);
                            },
                            icon: const Icon(Icons.refresh),
                            label: const Text('Thử lại'),
                          ),
                        ],
                      ),
                    ),
                  );
                }

                final allTransactions = snapshot.data ?? [];
                final transactions =
                    _filterTransactions(allTransactions);

                if (transactions.isEmpty) {
                  return Center(
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Icon(
                          Icons.receipt_long_outlined,
                          size: 54,
                          color: AppTheme.textSecondary.withValues(
                            alpha: 0.5,
                          ),
                        ),
                        const SizedBox(height: 12),
                        const Text(
                          'Không tìm thấy giao dịch',
                          style: TextStyle(
                            color: AppTheme.textSecondary,
                          ),
                        ),
                      ],
                    ),
                  );
                }

                return RefreshIndicator(
                  onRefresh: _refresh,
                  child: ListView.separated(
                    padding: const EdgeInsets.all(16),
                    itemCount: transactions.length,
                    separatorBuilder: (_, _) =>
                        const SizedBox(height: 12),
                    itemBuilder: (context, index) {
                      final transaction = transactions[index];
                      final isIncome = transaction.isIncome;
                      final accentColor =
                          isIncome ? Colors.green : Colors.deepOrange;
                      final statusColor =
                          _statusColor(transaction.status);

                      return Container(
                        padding: const EdgeInsets.all(16),
                        decoration: BoxDecoration(
                          color: Colors.white,
                          borderRadius: BorderRadius.circular(18),
                          boxShadow: [
                            BoxShadow(
                              color: Colors.black.withValues(alpha: 0.035),
                              blurRadius: 12,
                              offset: const Offset(0, 4),
                            ),
                          ],
                        ),
                        child: Column(
                          children: [
                            Row(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Container(
                                  width: 48,
                                  height: 48,
                                  decoration: BoxDecoration(
                                    color: accentColor.withValues(
                                      alpha: 0.10,
                                    ),
                                    borderRadius: BorderRadius.circular(15),
                                  ),
                                  child: Icon(
                                    isIncome
                                        ? Icons.south_west_rounded
                                        : Icons.north_east_rounded,
                                    color: accentColor,
                                    size: 25,
                                  ),
                                ),
                                const SizedBox(width: 12),
                                Expanded(
                                  child: Column(
                                    crossAxisAlignment:
                                        CrossAxisAlignment.start,
                                    children: [
                                      Text(
                                        transaction.description.isNotEmpty
                                            ? transaction.description
                                            : (isIncome
                                                ? 'Nhận tiền'
                                                : 'Chuyển tiền'),
                                        maxLines: 2,
                                        overflow: TextOverflow.ellipsis,
                                        style: const TextStyle(
                                          fontWeight: FontWeight.w700,
                                          fontSize: 14,
                                          color: AppTheme.textPrimary,
                                        ),
                                      ),
                                      const SizedBox(height: 5),
                                      Text(
                                        _formatDate(
                                          transaction.transactionAt,
                                        ),
                                        style: const TextStyle(
                                          fontSize: 12,
                                          color: AppTheme.textSecondary,
                                        ),
                                      ),
                                    ],
                                  ),
                                ),
                                const SizedBox(width: 8),
                                Flexible(
                                  child: Text(
                                    '${isIncome ? '+' : '-'}'
                                    '${_formatMoney(transaction.amount)} đ',
                                    textAlign: TextAlign.end,
                                    style: TextStyle(
                                      fontWeight: FontWeight.bold,
                                      fontSize: 14,
                                      color: accentColor,
                                    ),
                                  ),
                                ),
                              ],
                            ),
                            const Padding(
                              padding: EdgeInsets.symmetric(vertical: 13),
                              child: Divider(height: 1),
                            ),
                            Row(
                              children: [
                                const Icon(
                                  Icons.account_balance_outlined,
                                  size: 16,
                                  color: AppTheme.textSecondary,
                                ),
                                const SizedBox(width: 7),
                                Expanded(
                                  child: Text(
                                    'TK: ${transaction.accountNumber}',
                                    style: const TextStyle(
                                      fontSize: 12,
                                      color: AppTheme.textSecondary,
                                    ),
                                  ),
                                ),
                                Container(
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 9,
                                    vertical: 5,
                                  ),
                                  decoration: BoxDecoration(
                                    color: statusColor.withValues(
                                      alpha: 0.10,
                                    ),
                                    borderRadius: BorderRadius.circular(20),
                                  ),
                                  child: Text(
                                    _statusLabel(transaction.status),
                                    style: TextStyle(
                                      color: statusColor,
                                      fontSize: 11,
                                      fontWeight: FontWeight.w700,
                                    ),
                                  ),
                                ),
                              ],
                            ),
                            const SizedBox(height: 7),
                            Row(
                              children: [
                                const Icon(
                                  Icons.receipt_outlined,
                                  size: 15,
                                  color: AppTheme.textSecondary,
                                ),
                                const SizedBox(width: 7),
                                Expanded(
                                  child: Text(
                                    transaction.transactionCode,
                                    style: const TextStyle(
                                      fontSize: 11,
                                      color: AppTheme.textSecondary,
                                    ),
                                  ),
                                ),
                                Text(
                                  isIncome ? 'Tiền vào' : 'Tiền ra',
                                  style: TextStyle(
                                    fontSize: 11,
                                    fontWeight: FontWeight.w600,
                                    color: accentColor,
                                  ),
                                ),
                              ],
                            ),
                          ],
                        ),
                      );
                    },
                  ),
                );
              },
            ),
          ),
          const Padding(
            padding: EdgeInsets.fromLTRB(16, 0, 16, 12),
            child: Text(
              'Dữ liệu từ máy chủ demo • DT08 Banking',
              style: TextStyle(
                fontSize: 11,
                color: AppTheme.textSecondary,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
