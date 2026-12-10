import 'package:bms_mobile/app.dart';
import 'package:bms_mobile/core/authenticator.dart';
import 'package:bms_mobile/core/i18n.dart';
import 'package:bms_mobile/core/services.dart';
import 'package:bms_mobile/core/store.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;

import 'fakes.dart';

void main() {
  tearDown(() => language.value = Language.en);

  /// The app on `backend` and `keycloak`, signed in when `session` is.
  Future<Services> open(
    WidgetTester tester,
    FakeBackend backend, {
    FakeAuthenticator? keycloak,
    bool session = true,
  }) async {
    final services = Services(
      backend.client,
      keycloak ?? FakeAuthenticator(),
      sessionStore: MemoryStore(session ? '{"access_token":"a1","refresh_token":"r1"}' : null),
    );
    await services.start();
    await tester.pumpWidget(BmsApp(services: services));
    await tester.pumpAndSettle();
    return services;
  }

  /// `GET /me` as `who`, then `GET /buildings` as `buildings`.
  FakeBackend backendOf(Map<String, dynamic> who, Future<http.Response> Function() buildings) =>
      FakeBackend((request) async => request.url.path.endsWith('/me') ? json(who) : buildings());

  String? errorText(WidgetTester tester) => tester.widget<Text>(find.byKey(const ValueKey('error'))).data;

  group('signed out', () {
    testWidgets('a phone with no session shows the sign-in, and asks the API nothing', (tester) async {
      final backend = FakeBackend((_) async => json({}));
      await open(tester, backend, session: false);

      expect(find.byKey(const ValueKey('sign-in')), findsOneWidget);
      expect(backend.requests, isEmpty);
    });

    testWidgets('signing in on Keycloak\'s page lands on the buildings', (tester) async {
      final backend = backendOf(me(), () async => json(page([building('Lindenhof')])));
      await open(tester, backend, keycloak: FakeAuthenticator(signInAnswer: signedIn), session: false);

      await tester.tap(find.byKey(const ValueKey('sign-in')));
      await tester.pumpAndSettle();

      expect(find.text('Lindenhof'), findsOneWidget);
      expect(backend.requests.first.headers['Authorization'], 'Bearer a1');
    });

    testWidgets('closing the browser changes nothing, and is no error', (tester) async {
      await open(tester, FakeBackend((_) async => json({})), keycloak: FakeAuthenticator(), session: false);

      await tester.tap(find.byKey(const ValueKey('sign-in')));
      await tester.pumpAndSettle();

      expect(find.byKey(const ValueKey('sign-in')), findsOneWidget);
      expect(find.byKey(const ValueKey('error')), findsNothing);
    });

    testWidgets('a failed sign-in says so, and follows a language switch', (tester) async {
      final keycloak = FakeAuthenticator(signInAnswer: const SignInFailed('server_error'));
      await open(tester, FakeBackend((_) async => json({})), keycloak: keycloak, session: false);

      await tester.tap(find.byKey(const ValueKey('sign-in')));
      await tester.pumpAndSettle();
      expect(errorText(tester), 'Signing in did not finish. Try again.');

      await tester.tap(find.byKey(const ValueKey('language')));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Deutsch').last);
      await tester.pumpAndSettle();

      expect(errorText(tester), 'Die Anmeldung wurde nicht abgeschlossen. Bitte erneut versuchen.');
    });
  });

  group('the buildings', () {
    testWidgets('are listed by name, with their address and apartments', (tester) async {
      final backend = backendOf(
        me(),
        () async => json(
          page([
            building('Lindenhof', street: 'Lindenstrasse 12', city: 'Berlin', apartments: 2),
            building('Rosengarten'),
          ]),
        ),
      );
      await open(tester, backend);

      expect(find.text('Lindenhof'), findsOneWidget);
      expect(find.text('Lindenstrasse 12, 10969 Berlin'), findsOneWidget);
      expect(find.text('2'), findsOneWidget);
      expect(find.text('Rosengarten'), findsOneWidget);
      expect(backend.requests.last.url.query, 'limit=200&offset=0');
    });

    testWidgets('past 200, every page is read, and the last one shows', (tester) async {
      final buildings = [for (var i = 1; i <= 201; i++) building('Building ${i.toString().padLeft(3, '0')}')];
      final backend = FakeBackend(
        (request) async => request.url.path.endsWith('/me') ? json(me()) : json(pageOf(buildings, request)),
      );
      await open(tester, backend);

      await tester.scrollUntilVisible(find.text('Building 201'), 500, scrollable: find.byType(Scrollable).last);

      expect(find.text('Building 201'), findsOneWidget);
      expect(
        [for (final request in backend.requests.skip(1)) request.url.query],
        ['limit=200&offset=0', 'limit=200&offset=200'],
      );
    });

    testWidgets('a failure on a later page fails the read', (tester) async {
      final buildings = [for (var i = 1; i <= 201; i++) building('Building $i')];
      final backend = FakeBackend(
        (request) async => switch (request.url.queryParameters['offset']) {
          null => json(me()),
          '0' => json(pageOf(buildings, request)),
          _ => http.Response('Server error', 500),
        },
      );
      await open(tester, backend);

      expect(errorText(tester), 'The buildings could not be loaded.');
      expect(find.text('Building 1'), findsNothing);
    });

    testWidgets('none yet reads as the web says it', (tester) async {
      await open(tester, backendOf(me(), () async => json(page([]))));

      expect(find.text('No buildings yet'), findsOneWidget);
    });

    testWidgets('an assistant given no buildings is told to ask their owner', (tester) async {
      final backend = backendOf(me(permissions: []), () async => json(page([])));
      await open(tester, backend);

      expect(find.text('Nothing to show yet'), findsOneWidget);
      expect(backend.paths, ['/me']);
    });

    testWidgets('an administrator is pointed to the web', (tester) async {
      final backend = backendOf(me(admin: true, permissions: []), () async => json(page([])));
      await open(tester, backend);

      expect(find.textContaining('Administrators work in the web app'), findsOneWidget);
      expect(backend.paths, ['/me']);
    });

    testWidgets('a refusal is worded by its code, and can be tried again', (tester) async {
      var suspended = true;
      final backend = backendOf(
        me(),
        () async => suspended ? refused(403, 'account_suspended') : json(page([building('Lindenhof')])),
      );
      await open(tester, backend);
      expect(errorText(tester), 'This account is suspended.');

      suspended = false;
      await tester.tap(find.text('Try again'));
      await tester.pumpAndSettle();

      expect(find.text('Lindenhof'), findsOneWidget);
    });

    testWidgets('no answer at all says the service is out of reach', (tester) async {
      await open(tester, FakeBackend((_) async => throw http.ClientException('no route')));

      expect(errorText(tester), t(TranslationKey.mobileUnreachable));
    });

    testWidgets('are read again when pulled down', (tester) async {
      final backend = backendOf(me(), () async => json(page([building('Lindenhof')])));
      await open(tester, backend);

      await tester.fling(find.text('Lindenhof'), const Offset(0, 400), 1000);
      await tester.pumpAndSettle();

      expect(backend.paths, ['/me', '/buildings', '/me', '/buildings']);
    });
  });

  testWidgets('a session Keycloak ends shows the sign-in again', (tester) async {
    final backend = FakeBackend((_) async => refused(401, 'not_signed_in'));
    await open(tester, backend, keycloak: FakeAuthenticator(refreshAnswer: null));

    expect(find.byKey(const ValueKey('sign-in')), findsOneWidget);
  });

  testWidgets('signing out ends the session at Keycloak and shows the sign-in', (tester) async {
    final keycloak = FakeAuthenticator();
    final services = await open(
      tester,
      backendOf(me(), () async => json(page([building('Lindenhof')]))),
      keycloak: keycloak,
    );

    await tester.tap(find.byKey(const ValueKey('sign-out')));
    await tester.pumpAndSettle();

    expect(find.byKey(const ValueKey('sign-in')), findsOneWidget);
    expect(services.client.session, isNull);
    expect(keycloak.signedOut.single.refreshToken, 'r1');
  });
}
