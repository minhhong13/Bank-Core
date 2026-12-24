import 'package:dio/dio.dart';

import '../../../../core/network/dio_client.dart';

class TransferRecipient {
  final String accountNumber;
  final String fullName;

  const TransferRecipient({
    required this.accountNumber,
    required this.fullName,
  });

  factory TransferRecipient.fromJson(Map<String, dynamic> json) {
    return TransferRecipient(
      accountNumber: '${json['accountNumber'] ?? ''}',
      fullName: '${json['fullName'] ?? ''}',
    );
  }
}

class TransferResult {
  final String transactionCode;
  final String sourceAccount;
  final String destinationAccount;
  final num amount;
  final num remainingBalance;
  final String status;

  const TransferResult({
    required this.transactionCode,
    required this.sourceAccount,
    required this.destinationAccount,
    required this.amount,
    required this.remainingBalance,
    required this.status,
  });

  factory TransferResult.fromJson(Map<String, dynamic> json) {
    return TransferResult(
      transactionCode: '${json['transactionCode'] ?? ''}',
      sourceAccount: '${json['sourceAccount'] ?? ''}',
      destinationAccount: '${json['destinationAccount'] ?? ''}',
      amount: num.tryParse('${json['amount'] ?? 0}') ?? 0,
      remainingBalance:
          num.tryParse('${json['remainingBalance'] ?? 0}') ?? 0,
      status: '${json['status'] ?? ''}',
    );
  }
}

class TransferRemoteDataSource {
  TransferRemoteDataSource() : _dio = DioClient.create();

  final Dio _dio;

  Future<TransferRecipient> findRecipient(String accountNumber) async {
    final response = await _dio.get(
      '/api/transfers/recipient/${Uri.encodeComponent(accountNumber)}',
    );

    if (response.data is! Map) {
      throw Exception('Du lieu nguoi nhan khong hop le.');
    }

    return TransferRecipient.fromJson(
      Map<String, dynamic>.from(response.data as Map),
    );
  }

  Future<TransferResult> transfer({
    required int sourceAccountId,
    required String destinationAccountNumber,
    required num amount,
    required String description,
  }) async {
    final response = await _dio.post(
      '/api/transfers',
      data: {
        'sourceAccountId': sourceAccountId,
        'destinationAccountNumber': destinationAccountNumber,
        'amount': amount,
        'description': description,
      },
    );

    if (response.data is! Map) {
      throw Exception('Ket qua chuyen tien khong hop le.');
    }

    return TransferResult.fromJson(
      Map<String, dynamic>.from(response.data as Map),
    );
  }
}
