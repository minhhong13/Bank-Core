import '../entities/auth_session.dart';

abstract class AuthRepository {
  Future<AuthSession> login({
    required String username,
    required String password,
  });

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
  });

  Future<AuthSession?> getCurrentSession();

  Future<void> changePassword({
    required String currentPassword,
    required String newPassword,
  });

  Future<void> logout();
}
