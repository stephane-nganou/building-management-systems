import 'package:flutter/material.dart';

/// Classic's light tokens of `frontend/src/styles/_tokens.scss`, for the
/// phone (BM-40). The colours are copied by hand; `test/tokens_test.dart`
/// reads the stylesheet and fails on a drift.
abstract final class Tokens {
  // The night sky over the buildings, and the one lit window.
  static const night = Color(0xFF1C1F3A);
  static const lamplight = Color(0xFFF0B43C);

  // The page and what lies on it.
  static const limestone = Color(0xFFF4F5F7);
  static const plaster = Color(0xFFFFFFFF);
  static const line = Color(0xFFE3E5EC);

  // Ink.
  static const ink = Color(0xFF1C1F3A);
  static const ink2 = Color(0xFF4A4F6A);

  // Only ever for a state.
  static const brick = Color(0xFFB93A2E);

  // Space, as the web's `--space-*`.
  static const space8 = 8.0;
  static const space16 = 16.0;
  static const space24 = 24.0;

  static const radius = 10.0;

  /// A control a finger can hit.
  static const controlHeight = 44.0;
}

/// Classic, the light theme: ink on limestone, the night across the top, a
/// button in night as on the web.
ThemeData classicTheme() => ThemeData(
  colorScheme: ColorScheme.fromSeed(
    seedColor: Tokens.night,
    primary: Tokens.night,
    onPrimary: Tokens.plaster,
    surface: Tokens.limestone,
    onSurface: Tokens.ink,
    onSurfaceVariant: Tokens.ink2,
    outlineVariant: Tokens.line,
    error: Tokens.brick,
  ),
  scaffoldBackgroundColor: Tokens.limestone,
  appBarTheme: const AppBarTheme(backgroundColor: Tokens.night, foregroundColor: Tokens.plaster),
  cardTheme: const CardThemeData(
    color: Tokens.plaster,
    elevation: 0,
    shape: RoundedRectangleBorder(
      side: BorderSide(color: Tokens.line),
      borderRadius: BorderRadius.all(Radius.circular(Tokens.radius)),
    ),
  ),
  filledButtonTheme: FilledButtonThemeData(
    style: FilledButton.styleFrom(
      backgroundColor: Tokens.night,
      foregroundColor: Tokens.plaster,
      minimumSize: const Size.fromHeight(Tokens.controlHeight),
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.all(Radius.circular(Tokens.radius))),
    ),
  ),
);
