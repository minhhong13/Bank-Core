class AuthUser {
  final String userId;
  final String customerId;
  final String username;
  final String fullName;
  final String role;

  const AuthUser({
    required this.userId,
    required this.customerId,
    required this.username,
    required this.fullName,
    this.role = 'KHACH_HANG',
  });

  factory AuthUser.fromJson(Map<String, dynamic> json) {
    return AuthUser(
      userId: json['userId']?.toString() ?? '',
      customerId: json['customerId']?.toString() ?? '',
      username: json['username']?.toString() ?? '',
      fullName: json['fullName']?.toString() ?? '',
      role: json['role']?.toString() ?? 'KHACH_HANG',
    );
  }

  Map<String, dynamic> toJson() {
    return {
      'userId': userId,
      'customerId': customerId,
      'username': username,
      'fullName': fullName,
      'role': role,
    };
  }
}
