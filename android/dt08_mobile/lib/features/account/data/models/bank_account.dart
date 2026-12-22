class BankAccount {
  final int accountId;
  final String accountNumber;
  final String accountType;
  final String accountTypeName;
  final int branchId;
  final num balance;
  final String currency;
  final String status;
  final String? openedAt;

  const BankAccount({
    required this.accountId,
    required this.accountNumber,
    required this.accountType,
    required this.accountTypeName,
    required this.branchId,
    required this.balance,
    required this.currency,
    required this.status,
    this.openedAt,
  });

  factory BankAccount.fromJson(Map<String, dynamic> json) {
    return BankAccount(
      accountId: int.tryParse('${json['accountId'] ?? 0}') ?? 0,
      accountNumber: '${json['accountNumber'] ?? ''}',
      accountType: '${json['accountType'] ?? ''}',
      accountTypeName: '${json['accountTypeName'] ?? ''}',
      branchId: int.tryParse('${json['branchId'] ?? 0}') ?? 0,
      balance: num.tryParse('${json['balance'] ?? 0}') ?? 0,
      currency: '${json['currency'] ?? 'VND'}',
      status: '${json['status'] ?? ''}',
      openedAt: json['openedAt']?.toString(),
    );
  }
}
