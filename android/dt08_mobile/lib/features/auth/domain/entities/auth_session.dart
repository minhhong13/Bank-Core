import 'auth_user.dart';

class AuthSession {
  final AuthUser user;
  final String accessToken;
  final String tokenType;
  final int expiresIn;

  const AuthSession({
    required this.user,
    this.accessToken = '',
    this.tokenType = 'Bearer',
    this.expiresIn = 0,
  });

  factory AuthSession.fromJson(Map<String, dynamic> json) {
    return AuthSession(
      user: AuthUser.fromJson(json),
      accessToken: (json['accessToken'] ?? '').toString(),
      tokenType: (json['tokenType'] ?? 'Bearer').toString(),
      expiresIn: int.tryParse('${json['expiresIn'] ?? 0}') ?? 0,
    );
  }

  Map<String, dynamic> toJson() => {
        ...user.toJson(),
        'accessToken': accessToken,
        'tokenType': tokenType,
        'expiresIn': expiresIn,
      };
}
