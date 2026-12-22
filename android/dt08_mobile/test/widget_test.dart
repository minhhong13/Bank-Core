
import 'package:flutter_test/flutter_test.dart';
import 'package:dt08_mobile/main.dart';

void main() {
  testWidgets('DT08 Banking displays login screen', (
    WidgetTester tester,
  ) async {
    await tester.pumpWidget(const DT08BankingApp());

    expect(find.text('DT08 BANKING'), findsOneWidget);
    expect(find.text('Đăng nhập'), findsOneWidget);
    expect(find.text('Mã đăng nhập'), findsOneWidget);
    expect(find.text('Mật khẩu'), findsOneWidget);
    expect(find.text('ĐĂNG NHẬP'), findsOneWidget);
  });
}
