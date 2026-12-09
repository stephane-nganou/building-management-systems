import 'package:flutter/material.dart';

import 'i18n.dart';

/// The name, as the web's `core/brand.ts` writes it: in no language.
const brand = 'Hausbuch';

/// The bar across the top of every screen, sign-in included: the brand and
/// the language switch, as on the web.
AppBar rail({List<Widget> actions = const []}) => AppBar(
  title: const Text(brand),
  actions: [
    ...actions,
    PopupMenuButton<Language>(
      key: const ValueKey('language'),
      icon: const Icon(Icons.translate),
      tooltip: t(TranslationKey.appLanguage),
      initialValue: language.value,
      onSelected: (choice) => language.value = choice,
      itemBuilder: (_) => [
        for (final choice in Language.values) PopupMenuItem(value: choice, child: Text(languageNames[choice]!)),
      ],
    ),
  ],
);

/// A failure on screen, in the theme's error colour, worded from its key so
/// it follows a language switch.
class ErrorText extends StatelessWidget {
  const ErrorText(this.error, {super.key});

  final TranslationKey error;

  @override
  Widget build(BuildContext context) => Text(
    t(error),
    key: const ValueKey('error'),
    style: TextStyle(color: Theme.of(context).colorScheme.error),
  );
}
