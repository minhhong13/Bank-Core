class BankTransaction {
  final int transactionId;
  final String transactionCode;
  final String accountNumber;
  final String transactionType;
  final num amount;
  final String description;
  final String status;
  final DateTime? transactionAt;

  const BankTransaction({
    required this.transactionId,
    required this.transactionCode,
    required this.accountNumber,
    required this.transactionType,
    required this.amount,
    required this.description,
    required this.status,
    this.transactionAt,
  });

  bool get isIncome => transactionType == 'NHAN_TIEN';

  factory BankTransaction.fromJson(Map<String, dynamic> json) {
    return BankTransaction(
      transactionId:
          int.tryParse('${json['transactionId'] ?? 0}') ?? 0,
      transactionCode: '${json['transactionCode'] ?? ''}',
      accountNumber: '${json['accountNumber'] ?? ''}',
      transactionType: '${json['transactionType'] ?? ''}',
      amount: num.tryParse('${json['amount'] ?? 0}') ?? 0,
      description: '${json['description'] ?? ''}',
      status: '${json['status'] ?? ''}',
      transactionAt: DateTime.tryParse(
        '${json['transactionAt'] ?? ''}',
      ),
    );
  }
}