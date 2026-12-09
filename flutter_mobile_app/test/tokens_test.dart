import 'dart:io';
import 'dart:ui';

import 'package:bms_mobile/core/tokens.dart';
import 'package:flutter_test/flutter_test.dart';

/// The phone's colours and sizes are Classic's light tokens, copied by hand:
/// this reads the stylesheet and fails on a drift.
void main() {
  final scss = File('../frontend/src/styles/_tokens.scss').readAsStringSync();

  test('the colours are the web tokens', () {
    // The first definition is Classic's light one; the themes after it restate
    // the same names.
    final web = <String, Color>{};
    for (final match in RegExp(r'--([\w-]+):\s*#([0-9a-f]{6});').allMatches(scss)) {
      web.putIfAbsent(match[1]!, () => Color(int.parse('ff${match[2]}', radix: 16)));
    }
    final app = {
      'night': Tokens.night,
      'lamplight': Tokens.lamplight,
      'limestone': Tokens.limestone,
      'plaster': Tokens.plaster,
      'line': Tokens.line,
      'ink': Tokens.ink,
      'ink-2': Tokens.ink2,
      'brick': Tokens.brick,
    };

    expect({for (final name in app.keys) name: web[name]}, app);
  });

  test('the sizes are the web tokens', () {
    final web = {
      for (final match in RegExp(r'--([\w-]+):\s*(\d+)px;').allMatches(scss)) match[1]!: double.parse(match[2]!),
    };

    expect(
      {
        for (final name in ['space-8', 'space-16', 'space-24', 'radius']) name: web[name],
      },
      {'space-8': Tokens.space8, 'space-16': Tokens.space16, 'space-24': Tokens.space24, 'radius': Tokens.radius},
    );
  });
}
