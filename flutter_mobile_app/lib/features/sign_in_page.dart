import 'package:flutter/material.dart';

import '../core/authenticator.dart';
import '../core/i18n.dart';
import '../core/rail.dart';
import '../core/services.dart';
import '../core/tokens.dart';

/// One button to Keycloak's own sign-in page, in the system browser (BM-40).
/// The password is typed there, never in the app.
class SignInPage extends StatefulWidget {
  const SignInPage({super.key, required this.services});

  final Services services;

  @override
  State<SignInPage> createState() => _SignInPageState();
}

class _SignInPageState extends State<SignInPage> {
  bool _busy = false;
  TranslationKey? _error;

  Future<void> _signIn() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await widget.services.auth.signIn();
    } on SignInFailed {
      _error = TranslationKey.mobileSignInFailed;
    }
    if (mounted) {
      setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: rail(),
    body: SafeArea(
      child: Padding(
        padding: const EdgeInsets.all(Tokens.space24),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Text(t(TranslationKey.gatePitch), style: Theme.of(context).textTheme.headlineSmall),
            const SizedBox(height: Tokens.space24),
            FilledButton(
              key: const ValueKey('sign-in'),
              onPressed: _busy ? null : _signIn,
              child: Text(t(TranslationKey.homeSignIn)),
            ),
            if (_error case final error?) ...[
              const SizedBox(height: Tokens.space16),
              Text(
                t(error),
                key: const ValueKey('error'),
                style: TextStyle(color: Theme.of(context).colorScheme.error),
              ),
            ],
          ],
        ),
      ),
    ),
  );
}
