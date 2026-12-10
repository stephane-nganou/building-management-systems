import 'package:bms_mobile/core/api_client.dart';
import 'package:bms_mobile/core/i18n.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  tearDown(() => language.value = Language.en);

  test('the words are the web dictionaries, in each language', () {
    expect(t(TranslationKey.buildingsTitle), 'Buildings');
    language.value = Language.de;
    expect(t(TranslationKey.buildingsTitle), 'Gebäude');
    language.value = Language.fr;
    expect(t(TranslationKey.buildingsTitle), 'Immeubles');
    language.value = Language.es;
    expect(t(TranslationKey.buildingsTitle), 'Edificios');
  });

  test('every language is named in the switcher', () {
    expect(languageNames.keys, unorderedEquals(Language.values));
  });

  test('a parameter is filled in, by name', () {
    expect(t(TranslationKey.buildingsDeleteFailed, {'name': 'Lindenhof'}), 'Lindenhof could not be deleted.');
  });

  test('a device in another language reads English', () {
    expect(resolveLanguage('it'), Language.en);
    expect(resolveLanguage('de'), Language.de);
    expect(resolveLanguage('es'), Language.es);
  });

  test('a refusal is worded as the web words its code, else as the screen says', () {
    const fallback = TranslationKey.buildingsLoadFailed;

    expect(refusal(const ApiException(403, 'account_suspended'), fallback), TranslationKey.errorsAccountSuspended);
    expect(refusal(const ApiException(418, 'no_such_code'), fallback), fallback);
    expect(refusal(const ApiException(0, ''), fallback), TranslationKey.mobileUnreachable);
    expect(refusal(const ApiException(504, ''), fallback), TranslationKey.mobileUnreachable);
  });
}
