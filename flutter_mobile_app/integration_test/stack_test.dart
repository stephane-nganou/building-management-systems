// The app on an emulator against the whole compose stack (BM-68), run by
// tool/e2e.mjs: it signs the demo users in with the phone's PKCE flow and
// passes their token pairs, so each test starts signed in and everything after
// is real. Skipped without them, so `flutter test integration_test` alone runs
// the widget tests on fakes.

import 'dart:convert';

import 'package:bms_mobile/app.dart';
import 'package:bms_mobile/core/authenticator.dart';
import 'package:bms_mobile/core/config.dart';
import 'package:bms_mobile/core/i18n.dart';
import 'package:bms_mobile/core/services.dart';
import 'package:bms_mobile/core/session.dart';
import 'package:bms_mobile/core/store.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:integration_test/integration_test.dart';

const ownerAccess = String.fromEnvironment('E2E_OWNER_ACCESS');
const ownerRefresh = String.fromEnvironment('E2E_OWNER_REFRESH');
const assistantAccess = String.fromEnvironment('E2E_ASSISTANT_ACCESS');
const assistantRefresh = String.fromEnvironment('E2E_ASSISTANT_REFRESH');
const adminAccess = String.fromEnvironment('E2E_ADMIN_ACCESS');
const adminRefresh = String.fromEnvironment('E2E_ADMIN_REFRESH');

/// The owner's building, created by tool/e2e.mjs.
const building = String.fromEnvironment('E2E_BUILDING');

const noStack = ownerRefresh == '';

/// The store `main` uses, so a test starts as a cold start would.
final store = SecureStore('bms.session');

Future<void> signedInAs(String access, String refresh) =>
    store.write(jsonEncode(Session(accessToken: access, refreshToken: refresh).toJson()));

Future<Session?> stored() async {
  final value = await store.read();
  return value == null ? null : Session.fromJson(jsonDecode(value) as Map<String, dynamic>);
}

/// The app as `main` builds it, on what the phone holds.
Future<void> launch(WidgetTester tester) async {
  final client = http.Client();
  final services = Services(client, KeycloakAuthenticator(client), sessionStore: store);
  await services.start();
  await tester.pumpWidget(BmsApp(key: UniqueKey(), services: services));
}

/// Pumps until `finder` shows: a real request finishes outside the frames
/// `pumpAndSettle` waits for.
Future<void> pumpUntil(WidgetTester tester, Finder finder) async {
  for (var i = 0; i < 100 && finder.evaluate().isEmpty; i++) {
    await tester.pump(const Duration(milliseconds: 100));
  }
  expect(finder, findsOneWidget);
}

void main() {
  IntegrationTestWidgetsFlutterBinding.ensureInitialized();
  // The test reads English whatever the emulator is set to.
  setUp(() => language.value = Language.en);

  testWidgets('an owner is refreshed at Keycloak, kept across a restart, and signed out there', (tester) async {
    // A token the API refuses, as an expired one: the first request spends
    // the refresh token at Keycloak and retries.
    const refused = '${ownerAccess}x';
    await signedInAs(refused, ownerRefresh);
    await launch(tester);
    await pumpUntil(tester, find.text(building));
    final refreshed = (await stored())!;
    expect(refreshed.accessToken, isNot(refused));

    // A cold start: the stored pair, no sign-in.
    await launch(tester);
    await pumpUntil(tester, find.text(building));

    // The building's apartment, its rent and its tenant (BM-60).
    await tester.tap(find.text(building));
    await pumpUntil(tester, find.text('Zoë Meier'));
    expect(find.text('1A'), findsOneWidget);
    expect(find.text('€850.00'), findsOneWidget);
    expect(find.text(t(TranslationKey.enumStatusOCCUPIED)), findsOneWidget);
    // The buildings stay mounted under it: wait out the pop, not the button.
    await tester.pageBack();
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const ValueKey('sign-out')));
    await pumpUntil(tester, find.byKey(const ValueKey('sign-in')));
    expect(await stored(), isNull);
    // Keycloak ended the offline session: its refresh token opens nothing now.
    final answer = await http.post(
      Uri.parse('$keycloakIssuer/protocol/openid-connect/token'),
      body: {'grant_type': 'refresh_token', 'client_id': clientId, 'refresh_token': refreshed.refreshToken},
    );
    expect(answer.statusCode, 400);
  }, skip: noStack);

  testWidgets('an assistant given no owner sees that there is nothing to show', (tester) async {
    await signedInAs(assistantAccess, assistantRefresh);
    await launch(tester);
    await pumpUntil(tester, find.text(t(TranslationKey.noAccessTitle)));
  }, skip: noStack);

  testWidgets('an administrator is pointed to the web', (tester) async {
    await signedInAs(adminAccess, adminRefresh);
    await launch(tester);
    await pumpUntil(tester, find.text(t(TranslationKey.mobileAdminElsewhere)));
  }, skip: noStack);
}
