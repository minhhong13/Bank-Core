import 'package:dio/dio.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

class DioClient {
  static const String _tokenKey = 'dt08_access_token';

  static Dio create() {
    const storage = FlutterSecureStorage();

    final dio = Dio(
      BaseOptions(
        baseUrl: 'http://10.0.2.2:8080',
        connectTimeout: const Duration(seconds: 15),
        receiveTimeout: const Duration(seconds: 15),
        contentType: Headers.jsonContentType,
      ),
    );

    dio.interceptors.add(
      InterceptorsWrapper(
        onRequest: (options, handler) async {
          final path = options.path;

          // Không gửi token cũ khi đăng nhập hoặc đăng ký.
          if (path != '/api/auth/login' &&
              path != '/api/auth/register') {
            final token = await storage.read(key: _tokenKey);

            if (token != null && token.isNotEmpty) {
              options.headers['Authorization'] = 'Bearer $token';
            }
          }

          handler.next(options);
        },
      ),
    );

    return dio;
  }
}
