
class MockTransaction {
  final String title;
  final DateTime date;
  final int amount;
  final bool isIncome;

  const MockTransaction({
    required this.title,
    required this.date,
    required this.amount,
    required this.isIncome,
  });
}

class MockBankData {
  MockBankData._();

  static int balance = 25800000;

  static final List<MockTransaction> transactions = [
    MockTransaction(
      title: 'Nhận tiền',
      date: DateTime(2026, 12, 8, 9, 30),
      amount: 2000000,
      isIncome: true,
    ),
    MockTransaction(
      title: 'Chuyển tiền',
      date: DateTime(2026, 12, 7, 15, 20),
      amount: 500000,
      isIncome: false,
    ),
    MockTransaction(
      title: 'Nhận tiền',
      date: DateTime(2026, 12, 6, 11, 45),
      amount: 1200000,
      isIncome: true,
    ),
  ];

  static void addTransfer({
    required String recipientName,
    required int amount,
  }) {
    if (amount <= 0 || amount > balance) {
      throw ArgumentError('Số tiền giao dịch không hợp lệ.');
    }

    balance -= amount;

    transactions.insert(
      0,
      MockTransaction(
        title: 'Chuyển tiền đến $recipientName',
        date: DateTime.now(),
        amount: amount,
        isIncome: false,
      ),
    );
  }
}
