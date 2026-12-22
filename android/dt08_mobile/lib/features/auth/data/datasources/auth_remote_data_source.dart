import 'package:dio/dio.dart';

import '../../domain/entities/auth_session.dart';

class AuthRemoteDataSource {
  AuthRemoteDataSource(this._dio);

  final Dio _dio;

  Future<AuthSession> login({
    required String username,
    required String password,
  }) async {
    try {
      final response = await _dio.post(
        '/api/auth/login',
        data: {
          'tenDangNhap': username,
          'matKhau': password,
        },
      );

      final data = Map<String, dynamic>.from(response.data as Map);
      final session = AuthSession.fromJson(data);

      if (session.user.userId.isEmpty ||
          session.user.customerId.isEmpty) {
        throw Exception('Phản hồi đăng nhập từ máy chủ không hợp lệ.');
      }

      return session;
    } on DioException catch (e) {
      _handleApiError(e);
    }
  }

  Future<void> register({
    required String hoTen,
    required String ngaySinh,
    required String soCccd,
    required String soDienThoai,
    required String email,
    required String diaChi,
    required int cnId,
    required String tenDangNhap,
    required String matKhau,
  }) async {
    try {
      await _dio.post(
        '/api/auth/register',
        data: {
          'hoTen': hoTen,
          'ngaySinh': ngaySinh,
          'soCccd': soCccd,
          'soDienThoai': soDienThoai,
          'email': email,
          'diaChi': diaChi,
          'cnId': cnId,
          'tenDangNhap': tenDangNhap,
          'matKhau': matKhau,
        },
      );
    } on DioException catch (e) {
      _handleApiError(e);
    }
  }

  Never _handleApiError(DioException e) {
    final responseData = e.response?.data;

    if (responseData is Map) {
      final message = responseData['detail'] ??
          responseData['message'];

      if (message != null) {
        throw Exception(message.toString());
      }
    }

    if (e.response == null) {
      throw Exception(
        'Không thể kết nối máy chủ. Hãy kiểm tra backend và mạng.',
      );
    }

    switch (e.response?.statusCode) {
      case 401:
        throw Exception('Tên đăng nhập hoặc mật khẩu không đúng.');
      case 409:
        throw Exception(
          'CCCD hoặc tên đăng nhập đã được sử dụng.',
        );
      case 423:
        throw Exception('Tài khoản hiện đang bị khóa.');
      case 400:
        throw Exception('Thông tin đăng ký không hợp lệ.');
      default:
        throw Exception(
          'Máy chủ trả về lỗi HTTP ${e.response?.statusCode}.',
        );
    }
  }
}
