import 'package:intl/intl.dart';

import 'i18n.dart';

/// The locale each language writes amounts in, the web's `LOCALES`.
const _locales = {Language.en: 'en_GB', Language.fr: 'fr_FR', Language.de: 'de_DE', Language.es: 'es_ES'};

/// `amount` in `currency`, as the current language writes it, with the
/// currency's own digits: none for the CFA francs. The web's `money` pipe.
String money(num amount, String currency) =>
    NumberFormat.simpleCurrency(locale: _locales[language.value], name: currency).format(amount);
