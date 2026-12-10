import 'package:flutter/widgets.dart';

import 'api_exception.dart';
import 'dictionaries.g.dart';

export 'dictionaries.g.dart' show Language, TranslationKey;

/// Each language named in itself, which is how a switcher should read.
const languageNames = {Language.en: 'English', Language.fr: 'Français', Language.de: 'Deutsch', Language.es: 'Español'};

/// The device's language if the app is written in it, else English.
Language resolveLanguage(String languageCode) =>
    Language.values.firstWhere((language) => language.name == languageCode, orElse: () => Language.en);

/// The language the app reads in. The app root listens to it, so a switch
/// rebuilds in place, the web's no-reload contract. Module state, so `t`
/// stays a plain function, as on the web.
final language = ValueNotifier(resolveLanguage(WidgetsBinding.instance.platformDispatcher.locale.languageCode));

/// The words for `key` in the current language, with each `{param}` filled in.
String t(TranslationKey key, [Map<String, Object> params = const {}]) => dictionaries[language.value]![key]!
    .replaceAllMapped(RegExp(r'\{(\w+)\}'), (match) => '${params[match[1]] ?? match[0]}');

/// Why a request was refused, as a key, so it follows a language switch: no
/// answer at all, the API's code as the web words it (`errors.<code>`), else
/// the screen's own `fallback`. The web's `refusal` (BM-36).
TranslationKey refusal(ApiException failure, TranslationKey fallback) {
  if (failure.unanswered) {
    return TranslationKey.mobileUnreachable;
  }
  final id = 'errors.${failure.code}';
  return TranslationKey.values.firstWhere((key) => key.id == id, orElse: () => fallback);
}

/// An enum value's label, looked up in its family, never humanised from the
/// value: `enum.<family>.<value>`. The web's `label` pipe (BM-4).
TranslationKey label(String family, String value) =>
    TranslationKey.values.firstWhere((key) => key.id == 'enum.$family.$value');
