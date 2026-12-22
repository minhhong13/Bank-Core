import 'package:flutter/material.dart';

import '../../../../core/theme/app_theme.dart';
import '../../auth/domain/entities/auth_user.dart';
import '../../transfer/presentation/transfer_screen.dart';
import '../../transactions/presentation/transaction_history_screen.dart';
import '../../receive/presentation/receive_screen.dart';
import '../../account/presentation/account_screen.dart';
import '../../account/data/datasources/account_remote_data_source.dart';
import '../../account/data/models/bank_account.dart';
import '../../profile/presentation/profile_screen.dart';
import '../../notifications/presentation/notification_screen.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key, required this.user});

  final AuthUser user;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  bool _hideBalance = false;
  int _selectedIndex = 0;

  late final AccountRemoteDataSource _accountDataSource;
  late Future<List<BankAccount>> _accountsFuture;

  @override
  void initState() {
    super.initState();
    _accountDataSource = AccountRemoteDataSource();
    _loadAccounts();
  }

  void _loadAccounts() {
    _accountsFuture = _accountDataSource.getMyAccounts();
  }

  void _retryLoadAccounts() {
    setState(_loadAccounts);
  }
  String get _customerName =>
      widget.user.fullName.trim().isNotEmpty
          ? widget.user.fullName
          : widget.user.username;

  String get _customerId =>
      widget.user.customerId.trim().isNotEmpty
          ? widget.user.customerId
          : '—';
  String _formatMoney(int amount) {
    return '${amount.toString().replaceAllMapped(
      RegExp(r'\B(?=(\d{3})+(?!\d))'),
      (match) => ',',
    )} ₫';
  }

  void _showMessage(String message) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(message),
        behavior: SnackBarBehavior.floating,
      ),
    );
  }


Widget _buildQuickAction(
  IconData icon,
  String title,
  Color color,
) {
  return Expanded(
    child: InkWell(
      onTap: () {
        if (title == 'Chuyển tiền') {
          Navigator.of(context)
    .push(
      MaterialPageRoute(
        builder: (context) => TransferScreen(user: widget.user),
      ),
    )
    .then((_) {
      if (mounted) {
        setState(() {});
      }
    });
        } else if (title == 'Nhận tiền') {
          Navigator.of(context).push(
            MaterialPageRoute(
              builder: (context) => ReceiveScreen(user: widget.user),
            ),
          );
        } else if (title == 'T\u00e0i kho\u1ea3n') {
          Navigator.of(context).push(
            MaterialPageRoute(
              builder: (context) => AccountScreen(user: widget.user),
            ),
          ).then((_) {
            if (mounted) {
              setState(() {});
            }
          });
        } else if (title == 'Lịch sử') {
          Navigator.of(context).push(
            MaterialPageRoute(
              builder: (context) => const TransactionHistoryScreen(),
            ),
          );
        } else {
          _showMessage(
            '$title sẽ được phát triển ở bước tiếp theo.',
          );
        }
      },
      borderRadius: BorderRadius.circular(16),
      child: Column(
        children: [
          Container(
            width: 58,
            height: 58,
            decoration: BoxDecoration(
              color: color.withValues(alpha: 0.10),
              borderRadius: BorderRadius.circular(18),
            ),
            child: Icon(icon, color: color, size: 28),
          ),
          const SizedBox(height: 9),
          Text(
            title,
            textAlign: TextAlign.center,
            style: const TextStyle(
              fontSize: 12,
              fontWeight: FontWeight.w600,
              color: AppTheme.textPrimary,
            ),
          ),
        ],
      ),
    ),
  );
}

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppTheme.background,
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.fromLTRB(20, 18, 20, 24),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              // Header
              Row(
                children: [
                  Container(
                    width: 46,
                    height: 46,
                    decoration: BoxDecoration(
                      color: AppTheme.primary,
                      borderRadius: BorderRadius.circular(15),
                    ),
                    child: const Icon(
                      Icons.account_balance_rounded,
                      color: Colors.white,
                      size: 26,
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        const Text(
                          'Xin chào,',
                          style: TextStyle(
                            color: AppTheme.textSecondary,
                            fontSize: 12,
                          ),
                        ),
                        Text(
                          _customerName,
                          style: const TextStyle(
                            color: AppTheme.textPrimary,
                            fontWeight: FontWeight.bold,
                            fontSize: 16,
                          ),
                        ),
                      ],
                    ),
                  ),
                  IconButton(
                    onPressed: () {
                      Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => const NotificationScreen(),
                        ),
                      );
                    },
                    icon: const Icon(
                      Icons.notifications_none_rounded,
                      size: 27,
                    ),
                  ),
                ],
              ),

              const SizedBox(height: 26),

              // Balance card - dữ liệu từ API
              FutureBuilder<List<BankAccount>>(
                future: _accountsFuture,
                builder: (context, snapshot) {
                  Widget balanceContent;
                  num totalBalance = 0;

                  if (snapshot.connectionState == ConnectionState.waiting) {
                    balanceContent = const Center(
                      child: Padding(
                        padding: EdgeInsets.all(20),
                        child: CircularProgressIndicator(
                          color: Colors.white,
                        ),
                      ),
                    );
                  } else if (snapshot.hasError) {
                    balanceContent = Column(
                      children: [
                        const Text(
                          'Không tải được số dư',
                          style: TextStyle(color: Colors.white),
                        ),
                        TextButton.icon(
                          onPressed: _retryLoadAccounts,
                          icon: const Icon(Icons.refresh, color: Colors.white),
                          label: const Text(
                            'Thử lại',
                            style: TextStyle(color: Colors.white),
                          ),
                        ),
                      ],
                    );
                  } else {
                    final accounts = snapshot.data ?? [];

                    if (accounts.isEmpty) {
                      balanceContent = const Padding(
                        padding: EdgeInsets.symmetric(vertical: 12),
                        child: Text(
                          'Chưa có tài khoản',
                          style: TextStyle(
                            color: Colors.white,
                            fontSize: 20,
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                      );
                    } else {
                      totalBalance = accounts
                          .where((account) =>
                              account.currency.toUpperCase() == 'VND')
                          .fold<num>(
                            0,
                            (sum, account) => sum + account.balance,
                          );

                      balanceContent = Text(
                        _hideBalance
                            ? '••••••••••'
                            : _formatMoney(totalBalance.toInt()),
                        style: const TextStyle(
                          color: Colors.white,
                          fontSize: 27,
                          fontWeight: FontWeight.bold,
                        ),
                      );
                    }
                  }

                  return Container(
                    width: double.infinity,
                    padding: const EdgeInsets.all(22),
                    decoration: BoxDecoration(
                      gradient: const LinearGradient(
                        colors: [AppTheme.primary, AppTheme.primaryDark],
                        begin: Alignment.topLeft,
                        end: Alignment.bottomRight,
                      ),
                      borderRadius: BorderRadius.circular(22),
                      boxShadow: [
                        BoxShadow(
                          color: AppTheme.primary.withValues(alpha: 0.20),
                          blurRadius: 18,
                          offset: const Offset(0, 8),
                        ),
                      ],
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Row(
                          mainAxisAlignment: MainAxisAlignment.spaceBetween,
                          children: [
                            const Text(
                              'TỔNG SỐ DƯ (VND)',
                              style: TextStyle(
                                color: Colors.white70,
                                fontSize: 12,
                                letterSpacing: 1,
                              ),
                            ),
                            IconButton(
                              onPressed: () {
                                setState(() {
                                  _hideBalance = !_hideBalance;
                                });
                              },
                              icon: Icon(
                                _hideBalance
                                    ? Icons.visibility_off
                                    : Icons.visibility,
                                color: Colors.white,
                                size: 21,
                              ),
                            ),
                          ],
                        ),
                        const SizedBox(height: 5),
                        balanceContent,
                        const SizedBox(height: 24),
                        const Divider(color: Colors.white30),
                        const SizedBox(height: 12),
                        Row(
                          mainAxisAlignment: MainAxisAlignment.spaceBetween,
                          children: [
                            Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                const Text(
                                  'CHỦ TÀI KHOẢN',
                                  style: TextStyle(
                                    color: Colors.white70,
                                    fontSize: 10,
                                  ),
                                ),
                                const SizedBox(height: 5),
                                Text(
                                  _customerName,
                                  style: const TextStyle(
                                    color: Colors.white,
                                    fontWeight: FontWeight.w600,
                                    fontSize: 12,
                                  ),
                                ),
                              ],
                            ),
                            Column(
                              crossAxisAlignment: CrossAxisAlignment.end,
                              children: [
                                const Text(
                                  'MÃ KHÁCH HÀNG',
                                  style: TextStyle(
                                    color: Colors.white70,
                                    fontSize: 10,
                                  ),
                                ),
                                const SizedBox(height: 5),
                                Text(
                                  _customerId,
                                  style: const TextStyle(
                                    color: Colors.white,
                                    fontWeight: FontWeight.w600,
                                    fontSize: 12,
                                  ),
                                ),
                              ],
                            ),
                          ],
                        ),
                      ],
                    ),
                  );
                },
              ),

              const SizedBox(height: 28),

                            InkWell(
                borderRadius: BorderRadius.circular(18),
                onTap: () => Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => const NotificationScreen())),
                child: Container(
                  width: double.infinity,
                  padding: const EdgeInsets.all(18),
                  decoration: BoxDecoration(
                    gradient: const LinearGradient(colors: [Color(0xFF123B70), Color(0xFF2F80ED)]),
                    borderRadius: BorderRadius.circular(18),
                  ),
                  child: const Row(children: [
                    Icon(Icons.campaign_rounded, color: Colors.white, size: 34),
                    SizedBox(width: 14),
                    Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text('Ưu đãi DT08', style: TextStyle(color: Colors.white, fontSize: 16, fontWeight: FontWeight.bold)),
                      SizedBox(height: 5),
                      Text('Khám phá thông tin và chương trình mô phỏng.', style: TextStyle(color: Colors.white, fontSize: 12)),
                      SizedBox(height: 5),
                      Text('Dữ liệu minh họa', style: TextStyle(color: Colors.white70, fontSize: 10)),
                    ])),
                    Icon(Icons.arrow_forward_ios_rounded, color: Colors.white, size: 16),
                  ]),
                ),
              ),
              const SizedBox(height: 24),
              // Quick actions
              const Text(
                'Giao dịch nhanh',
                style: TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.bold,
                  color: AppTheme.textPrimary,
                ),
              ),
              const SizedBox(height: 18),
              Row(
                children: [
                  _buildQuickAction(
                    Icons.send_rounded,
                    'Chuyển tiền',
                    AppTheme.secondary,
                  ),
                  _buildQuickAction(
                    Icons.qr_code_rounded,
                    'Nhận tiền',
                    Colors.green,
                  ),
                  _buildQuickAction(
                    Icons.account_balance_wallet_outlined,
                    'Tài khoản',
                    Colors.orange,
                  ),
                  _buildQuickAction(
                    Icons.history_rounded,
                    'Lịch sử',
                    Colors.purple,
                  ),
                ],
              ),

              const SizedBox(height: 30),

              // Transactions
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  const Text(
                    'Giao dịch gần đây',
                    style: TextStyle(
                      fontSize: 18,
                      fontWeight: FontWeight.bold,
                      color: AppTheme.textPrimary,
                    ),
                  ),
                  TextButton(
                    onPressed: () => Navigator.of(context).push(
                      MaterialPageRoute(
                        builder: (context) => const TransactionHistoryScreen(),
                      ),
                    ),
                    child: const Text('Xem tất cả'),
                  ),
                ],
              ),

              const SizedBox(height: 8),

              Container(
                padding: const EdgeInsets.symmetric(horizontal: 15),
                decoration: BoxDecoration(
                  color: Colors.white,
                  borderRadius: BorderRadius.circular(18),
                ),
                child: Padding(
                  padding: const EdgeInsets.symmetric(vertical: 28),
                  child: Column(
                    children: [
                      Icon(
                        Icons.receipt_long_outlined,
                        size: 42,
                        color: AppTheme.textSecondary.withValues(alpha: 0.55),
                      ),
                      const SizedBox(height: 12),
                      const Text(
                        'Chưa có giao dịch',
                        style: TextStyle(
                          fontSize: 15,
                          fontWeight: FontWeight.w600,
                          color: AppTheme.textPrimary,
                        ),
                      ),
                      const SizedBox(height: 5),
                      const Text(
                        'Lịch sử giao dịch sẽ hiển thị tại đây.',
                        textAlign: TextAlign.center,
                        style: TextStyle(
                          fontSize: 13,
                          color: AppTheme.textSecondary,
                        ),
                      ),
                    ],
                  ),
                ),
              ),

              const SizedBox(height: 20),

              const Center(
                child: Text(
                  'DT08 Banking System • Demo',
                  style: TextStyle(
                    color: AppTheme.textSecondary,
                    fontSize: 11,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),

      // Bottom navigation
      bottomNavigationBar: BottomNavigationBar(
        currentIndex: _selectedIndex,
        onTap: (index) {
          if (index == 0) {
            setState(() {
              _selectedIndex = 0;
            });
          } else if (index == 1) {
            Navigator.of(context)
                .push(
                  MaterialPageRoute(
                    builder: (context) => AccountScreen(user: widget.user),
                  ),
                )
                .then((_) {
                  if (mounted) {
                    setState(() {
                      _selectedIndex = 0;
                    });
                  }
                });
          } else if (index == 2) {
            Navigator.of(context)
                .push(
                  MaterialPageRoute(
                    builder: (context) =>
                        const TransactionHistoryScreen(),
                  ),
                )
                .then((_) {
                  if (mounted) {
                    setState(() {
                      _selectedIndex = 0;
                    });
                  }
                });
          } else if (index == 3) {
            Navigator.of(context)
                .push(
                  MaterialPageRoute(
                    builder: (context) => ProfileScreen(user: widget.user),
                  ),
                )
                .then((_) {
                  if (mounted) {
                    setState(() {
                      _selectedIndex = 0;
                    });
                  }
                });
          }
        },        type: BottomNavigationBarType.fixed,
        selectedItemColor: AppTheme.primary,
        unselectedItemColor: AppTheme.textSecondary,
        selectedFontSize: 11,
        unselectedFontSize: 11,
        items: const [
          BottomNavigationBarItem(
            icon: Icon(Icons.home_rounded),
            label: 'Trang chủ',
          ),
          BottomNavigationBarItem(
            icon: Icon(Icons.account_balance_wallet_outlined),
            label: 'Tài khoản',
          ),
          BottomNavigationBarItem(
            icon: Icon(Icons.receipt_long_outlined),
            label: 'Giao dịch',
          ),
          BottomNavigationBarItem(
            icon: Icon(Icons.person_outline_rounded),
            label: 'Cá nhân',
          ),
        ],
      ),
    );
  }
}
