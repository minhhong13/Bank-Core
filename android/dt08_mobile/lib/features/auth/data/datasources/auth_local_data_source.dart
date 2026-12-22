import 'dart:convert';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../domain/entities/auth_session.dart';

class AuthLocalDataSource {
  AuthLocalDataSource(this._storage);

  final FlutterSecureStorage _storage;

  static const String _userKey = 'dt08_user';
  static const String _tokenKey = 'dt08_access_token';

  Future<void> saveSession(AuthSession session) async {
    await _storage.write(
      key: _userKey,
      value: jsonEncode(session.toJson()),
    );

    if (session.accessToken.isNotEmpty) {
      await _storage.write(
        key: _tokenKey,
        value: session.accessToken,
      );
    } else {
      await _storage.delete(key: _tokenKey);
    }
  }

  Future<AuthSession?> getSession() async {
    final sessionJson = await _storage.read(key: _userKey);

    if (sessionJson == null || sessionJson.isEmpty) {
      return null;
    }

    try {
      final data = Map<String, dynamic>.from(
        jsonDecode(sessionJson) as Map,
      );
      final session = AuthSession.fromJson(data);

      if (session.user.userId.isEmpty ||
          session.user.username.isEmpty) {
        await clearSession();
        return null;
      }

      return session;
    } catch (_) {
      await clearSession();
      return null;
    }
  }

  Future<String?> getAccessToken() {
    return _storage.read(key: _tokenKey);
  }

  Future<void> clearSession() async {
    await _storage.delete(key: _userKey);
    await _storage.delete(key: _tokenKey);
    await _storage.delete(key: 'dt08_refresh_token');
  }
}
