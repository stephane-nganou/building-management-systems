import 'package:flutter/material.dart';

import 'core/i18n.dart';
import 'core/rail.dart';
import 'core/services.dart';
import 'core/tokens.dart';
import 'features/buildings_page.dart';
import 'features/sign_in_page.dart';

/// The buildings when someone is signed in on this phone, the sign-in when
/// not. Rebuilt in place when the session or the language changes, so a
/// page's state survives a language switch.
class BmsApp extends StatelessWidget {
  const BmsApp({super.key, required this.services});

  final Services services;

  @override
  Widget build(BuildContext context) => ListenableBuilder(
    listenable: Listenable.merge([services.auth, language]),
    builder: (context, _) => MaterialApp(
      title: brand,
      theme: classicTheme(),
      home: services.auth.signedIn ? BuildingsPage(services: services) : SignInPage(services: services),
    ),
  );
}
