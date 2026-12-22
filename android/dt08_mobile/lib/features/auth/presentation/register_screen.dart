import 'package:dt08_mobile/core/network/dio_client.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter/material.dart';

import 'package:dt08_mobile/core/theme/app_theme.dart';
import 'package:dt08_mobile/features/auth/data/datasources/auth_remote_data_source.dart';
import 'package:dt08_mobile/features/auth/data/repositories/auth_repository_impl.dart';
import 'package:dt08_mobile/features/auth/data/datasources/auth_local_data_source.dart';

class RegisterScreen extends StatefulWidget {
  const RegisterScreen({super.key});

  @override
  State<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends State<RegisterScreen> {
  final _formKey = GlobalKey<FormState>();

  final _nameController = TextEditingController();
  final _dobController = TextEditingController();
  final _cccdController = TextEditingController();
  final _phoneController = TextEditingController();
  final _emailController = TextEditingController();
  final _addressController = TextEditingController();
  final _usernameController = TextEditingController();
  final _passwordController = TextEditingController();
  final _confirmPasswordController = TextEditingController();

  late final AuthRepositoryImpl _authRepository;

  bool _obscurePassword = true;
  bool _obscureConfirmPassword = true;
  bool _isLoading = false;

  int? _selectedBranchId;

  final Map<int, String> _branches = {
    1: 'HSO01 - Hội sở chính',
    2: 'CN001 - Chi nhánh Cầu Giấy',
    3: 'CN002 - Chi nhánh Đống Đa',
  };

  @override
  void initState() {
    super.initState();

    final dio = DioClient.create();

    _authRepository = AuthRepositoryImpl(
      remoteDataSource: AuthRemoteDataSource(dio),
      localDataSource: AuthLocalDataSource(
        const FlutterSecureStorage(),
      ),
    );
  }

  @override
  void dispose() {
    _nameController.dispose();
    _dobController.dispose();
    _cccdController.dispose();
    _phoneController.dispose();
    _emailController.dispose();
    _addressController.dispose();
    _usernameController.dispose();
    _passwordController.dispose();
    _confirmPasswordController.dispose();
    super.dispose();
  }

  Future<void> _selectDate() async {
    final now = DateTime.now();

    final selected = await showDatePicker(
      context: context,
      initialDate: DateTime(2000, 1, 1),
      firstDate: DateTime(1900),
      lastDate: now,
      helpText: 'Chọn ngày sinh',
    );

    if (selected != null) {
      _dobController.text =
          '${selected.year.toString().padLeft(4, '0')}-'
          '${selected.month.toString().padLeft(2, '0')}-'
          '${selected.day.toString().padLeft(2, '0')}';
    }
  }

  InputDecoration _decoration(
    String label,
    IconData icon, {
    Widget? suffixIcon,
  }) {
    return InputDecoration(
      labelText: label,
      prefixIcon: Icon(icon),
      suffixIcon: suffixIcon,
      border: OutlineInputBorder(
        borderRadius: BorderRadius.circular(12),
      ),
    );
  }

  String? _requiredValidator(String? value, String label) {
    if (value == null || value.trim().isEmpty) {
      return 'Vui lòng nhập $label';
    }
    return null;
  }

  Future<void> _handleRegister() async {
    FocusScope.of(context).unfocus();

    if (!_formKey.currentState!.validate()) return;

    if (_selectedBranchId == null) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Vui lòng chọn chi nhánh.')),
      );
      return;
    }

    setState(() => _isLoading = true);

    try {
      await _authRepository.register(
        hoTen: _nameController.text.trim(),
        ngaySinh: _dobController.text,
        soCccd: _cccdController.text.trim(),
        soDienThoai: _phoneController.text.trim(),
        email: _emailController.text.trim(),
        diaChi: _addressController.text.trim(),
        cnId: _selectedBranchId!,
        tenDangNhap: _usernameController.text.trim(),
        matKhau: _passwordController.text,
      );

      if (!mounted) return;

      final messenger = ScaffoldMessenger.of(context);

      Navigator.pop(context);

      messenger.showSnackBar(
        const SnackBar(
          content: Text('Đăng ký tài khoản thành công. Vui lòng đăng nhập.'),
          backgroundColor: Colors.green,
          behavior: SnackBarBehavior.floating,
        ),
      );
    } catch (e) {
      if (!mounted) return;

      final message = e.toString().replaceFirst('Exception: ', '');

      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(message),
          backgroundColor: Colors.red,
          behavior: SnackBarBehavior.floating,
        ),
      );
    } finally {
      if (mounted) {
        setState(() => _isLoading = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppTheme.background,
      appBar: AppBar(
        title: const Text('Đăng ký tài khoản'),
        backgroundColor: AppTheme.background,
        foregroundColor: AppTheme.textPrimary,
        elevation: 0,
      ),
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(24),
          child: Form(
            key: _formKey,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                const Text(
                  'Tạo tài khoản mới',
                  style: TextStyle(
                    fontSize: 24,
                    fontWeight: FontWeight.bold,
                    color: AppTheme.textPrimary,
                  ),
                ),
                const SizedBox(height: 8),
                const Text(
                  'Vui lòng cung cấp thông tin để đăng ký tài khoản ngân hàng.',
                  style: TextStyle(
                    color: AppTheme.textSecondary,
                    fontSize: 13,
                  ),
                ),
                const SizedBox(height: 24),

                TextFormField(
                  controller: _nameController,
                  decoration: _decoration('Họ và tên', Icons.person_outline),
                  validator: (v) => _requiredValidator(v, 'họ và tên'),
                  maxLength: 100,
                ),
                const SizedBox(height: 12),

                TextFormField(
                  controller: _dobController,
                  readOnly: true,
                  onTap: _selectDate,
                  decoration: _decoration(
                    'Ngày sinh',
                    Icons.calendar_today_outlined,
                  ),
                  validator: (v) => _requiredValidator(v, 'ngày sinh'),
                ),
                const SizedBox(height: 12),

                TextFormField(
                  controller: _cccdController,
                  keyboardType: TextInputType.number,
                  maxLength: 12,
                  decoration: _decoration(
                    'Số CCCD (12 chữ số)',
                    Icons.badge_outlined,
                  ),
                  validator: (v) {
                    if (v == null || !RegExp(r'^[0-9]{12}$').hasMatch(v.trim())) {
                      return 'CCCD phải gồm đúng 12 chữ số';
                    }
                    return null;
                  },
                ),
                const SizedBox(height: 12),

                TextFormField(
                  controller: _phoneController,
                  keyboardType: TextInputType.phone,
                  maxLength: 15,
                  decoration: _decoration(
                    'Số điện thoại',
                    Icons.phone_outlined,
                  ),
                  validator: (v) => _requiredValidator(v, 'số điện thoại'),
                ),
                const SizedBox(height: 12),

                TextFormField(
                  controller: _emailController,
                  keyboardType: TextInputType.emailAddress,
                  decoration: _decoration('Email', Icons.email_outlined),
                  validator: (v) {
                    if (v == null || v.trim().isEmpty) {
                      return 'Vui lòng nhập email';
                    }
                    if (!RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]+$')
                        .hasMatch(v.trim())) {
                      return 'Email không hợp lệ';
                    }
                    return null;
                  },
                ),
                const SizedBox(height: 12),

                TextFormField(
                  controller: _addressController,
                  maxLength: 200,
                  maxLines: 2,
                  decoration: _decoration(
                    'Địa chỉ',
                    Icons.location_on_outlined,
                  ),
                  validator: (v) => _requiredValidator(v, 'địa chỉ'),
                ),
                const SizedBox(height: 12),

                DropdownButtonFormField<int>(
                  initialValue: _selectedBranchId,
                  decoration: _decoration(
                    'Chi nhánh đăng ký',
                    Icons.account_balance_outlined,
                  ),
                  items: _branches.entries.map((entry) {
                    return DropdownMenuItem<int>(
                      value: entry.key,
                      child: Text(entry.value),
                    );
                  }).toList(),
                  onChanged: _isLoading
                      ? null
                      : (value) {
                          setState(() => _selectedBranchId = value);
                        },
                  validator: (value) =>
                      value == null ? 'Vui lòng chọn chi nhánh' : null,
                ),
                const SizedBox(height: 12),

                TextFormField(
                  controller: _usernameController,
                  maxLength: 50,
                  decoration: _decoration(
                    'Tên đăng nhập',
                    Icons.account_circle_outlined,
                  ),
                  validator: (v) {
                    if (v == null || v.trim().isEmpty) {
                      return 'Vui lòng nhập tên đăng nhập';
                    }
                    return null;
                  },
                ),
                const SizedBox(height: 12),

                TextFormField(
                  controller: _passwordController,
                  obscureText: _obscurePassword,
                  decoration: _decoration(
                    'Mật khẩu (8–72 ký tự)',
                    Icons.lock_outline,
                    suffixIcon: IconButton(
                      onPressed: () {
                        setState(() => _obscurePassword = !_obscurePassword);
                      },
                      icon: Icon(
                        _obscurePassword
                            ? Icons.visibility_off_outlined
                            : Icons.visibility_outlined,
                      ),
                    ),
                  ),
                  validator: (v) {
                    if (v == null || v.length < 8 || v.length > 72) {
                      return 'Mật khẩu phải từ 8 đến 72 ký tự';
                    }
                    return null;
                  },
                ),
                const SizedBox(height: 12),

                TextFormField(
                  controller: _confirmPasswordController,
                  obscureText: _obscureConfirmPassword,
                  decoration: _decoration(
                    'Xác nhận mật khẩu',
                    Icons.lock_reset_outlined,
                    suffixIcon: IconButton(
                      onPressed: () {
                        setState(() {
                          _obscureConfirmPassword =
                              !_obscureConfirmPassword;
                        });
                      },
                      icon: Icon(
                        _obscureConfirmPassword
                            ? Icons.visibility_off_outlined
                            : Icons.visibility_outlined,
                      ),
                    ),
                  ),
                  validator: (v) {
                    if (v == null || v.isEmpty) {
                      return 'Vui lòng xác nhận mật khẩu';
                    }
                    if (v != _passwordController.text) {
                      return 'Mật khẩu xác nhận không khớp';
                    }
                    return null;
                  },
                ),
                const SizedBox(height: 24),

                SizedBox(
                  height: 52,
                  child: ElevatedButton(
                    onPressed: _isLoading ? null : _handleRegister,
                    child: _isLoading
                        ? const SizedBox(
                            width: 22,
                            height: 22,
                            child: CircularProgressIndicator(
                              strokeWidth: 2,
                              color: Colors.white,
                            ),
                          )
                        : const Text('ĐĂNG KÝ TÀI KHOẢN'),
                  ),
                ),
                const SizedBox(height: 12),

                TextButton(
                  onPressed: _isLoading ? null : () => Navigator.pop(context),
                  child: const Text('Quay lại đăng nhập'),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
