import 'package:dio/dio.dart';

import '../../../../core/network/dio_client.dart';
import '../models/bank_transaction.dart';

class TransactionRemoteDataSource {
  TransactionRemoteDataSource() : _dio = DioClient.create();

  final Dio _dio;

  Future<List<BankTransaction>> getMyTransactions() async {
    final response = await _dio.get('/api/transactions');

    if (response.data is! List) {
      throw Exception('Du lieu giao dich tu may chu khong hop le.');
    }

    return (response.data as List)
        .map(
          (item) => BankTransaction.fromJson(
            Map<String, dynamic>.from(item as Map),
          ),
        )
        .toList();
  }
}