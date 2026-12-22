package com.dt08.banking.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record RegisterRequest(

    @NotBlank(message = "Họ tên không được để trống")
    @Size(max = 100, message = "Họ tên tối đa 100 ký tự")
    String hoTen,

    @NotNull(message = "Ngày sinh không được để trống")
    LocalDate ngaySinh,

    @NotBlank(message = "CCCD không được để trống")
    @Pattern(regexp = "^[0-9]{12}$", message = "CCCD phải gồm đúng 12 chữ số")
    String soCccd,

    @Size(max = 15, message = "Số điện thoại tối đa 15 ký tự")
    String soDienThoai,

    @Email(message = "Email không hợp lệ")
    @Size(max = 100, message = "Email tối đa 100 ký tự")
    String email,

    @Size(max = 200, message = "Địa chỉ tối đa 200 ký tự")
    String diaChi,

    @NotNull(message = "Chi nhánh không được để trống")
    Long cnId,

    @NotBlank(message = "Tên đăng nhập không được để trống")
    @Size(max = 50, message = "Tên đăng nhập tối đa 50 ký tự")
    String tenDangNhap,

    @NotBlank(message = "Mật khẩu không được để trống")
    @Size(min = 8, max = 72, message = "Mật khẩu phải từ 8 đến 72 ký tự")
    String matKhau

) {}