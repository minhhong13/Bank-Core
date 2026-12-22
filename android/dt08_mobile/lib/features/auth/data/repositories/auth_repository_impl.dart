import '../../domain/entities/auth_session.dart';
import '../../domain/repositories/auth_repository.dart';
import '../datasources/auth_local_data_source.dart';
import '../datasources/auth_remote_data_source.dart';

class AuthRepositoryImpl implements AuthRepository {
  AuthRepositoryImpl({
    required this._remoteDataSource,
    required this._localDataSource,
  });

  final AuthRemoteDataSource _remoteDataSource;
  final AuthLocalDataSource _localDataSource;

  @override
  Future<AuthSession> login({
    required String username,
    required String password,
  }) async {
    final session = await _remoteDataSource.login(
      username: username,
      password: password,
    );
    await _localDataSource.saveSession(session);
    return session;
  }

  @override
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
  }) {
    return _remoteDataSource.register(
      hoTen: hoTen,
      ngaySinh: ngaySinh,
      soCccd: soCccd,
      soDienThoai: soDienThoai,
      email: email,
      diaChi: diaChi,
      cnId: cnId,
      tenDangNhap: tenDangNhap,
      matKhau: matKhau,
    );
  }

  @override
  Future<AuthSession?> getCurrentSession() {
    return _localDataSource.getSession();
  }

  @override
  Future<void> changePassword({
    required String currentPassword,
    required String newPassword,
  }) {
    throw UnimplementedError('Chức năng đổi mật khẩu chưa được triển khai.');
  }

  @override
  Future<void> logout() {
    return _localDataSource.clearSession();
  }
}
