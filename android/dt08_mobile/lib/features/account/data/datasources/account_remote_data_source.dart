import 'package:dio/dio.dart';

import '../../../../core/network/dio_client.dart';
import '../models/bank_account.dart';

class AccountRemoteDataSource {
  AccountRemoteDataSource() : _dio = DioClient.create();

  final Dio _dio;

  Future<List<BankAccount>> getMyAccounts() async {
    final response = await _dio.get('/api/accounts');

    if (response.data is! List) {
      throw Exception('Dữ liệu tài khoản từ máy chủ không hợp lệ.');
    }

    return (response.data as List)
        .map((item) => BankAccount.fromJson(
              Map<String, dynamic>.from(item as Map),
            ))
        .toList();
  }
}
