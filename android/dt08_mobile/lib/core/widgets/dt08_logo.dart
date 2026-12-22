
import 'package:flutter/material.dart';

import '../theme/app_theme.dart';

class DT08Logo extends StatelessWidget {
  final double size;
  final bool showLabel;

  const DT08Logo({
    super.key,
    this.size = 100,
    this.showLabel = false,
  });

  @override
  Widget build(BuildContext context) {
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        Container(
          width: size,
          height: size,
          decoration: BoxDecoration(
            gradient: const LinearGradient(
              colors: [
                Color(0xFF123B70),
                Color(0xFF1769AA),
              ],
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
            ),
            borderRadius: BorderRadius.circular(size * 0.27),
            boxShadow: [
              BoxShadow(
                color: AppTheme.primary.withValues(alpha: 0.22),
                blurRadius: size * 0.22,
                offset: Offset(0, size * 0.09),
              ),
            ],
          ),
          child: Stack(
            alignment: Alignment.center,
            children: [
              Icon(
                Icons.account_balance_rounded,
                color: Colors.white,
                size: size * 0.57,
              ),
              Positioned(
                right: size * 0.07,
                bottom: size * 0.07,
                child: Container(
                  padding: EdgeInsets.symmetric(
                    horizontal: size * 0.07,
                    vertical: size * 0.025,
                  ),
                  decoration: BoxDecoration(
                    color: const Color(0xFFFFC247),
                    borderRadius: BorderRadius.circular(size * 0.07),
                  ),
                  child: Text(
                    'D8',
                    style: TextStyle(
                      color: const Color(0xFF123B70),
                      fontSize: size * 0.13,
                      fontWeight: FontWeight.w900,
                    ),
                  ),
                ),
              ),
            ],
          ),
        ),
        if (showLabel) ...[
          SizedBox(height: size * 0.16),
          const Text(
            'DT08 BANKING',
            style: TextStyle(
              color: AppTheme.primary,
              fontSize: 20,
              fontWeight: FontWeight.w900,
              letterSpacing: 1.5,
            ),
          ),
        ],
      ],
    );
  }
}
