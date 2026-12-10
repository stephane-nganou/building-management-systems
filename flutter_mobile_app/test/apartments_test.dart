import 'dart:async';

import 'package:bms_mobile/app.dart';
import 'package:bms_mobile/core/i18n.dart';
import 'package:bms_mobile/core/services.dart';
import 'package:bms_mobile/core/store.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;

import 'fakes.dart';

/// A building's apartments on the phone (BM-60), opened from the buildings.
void main() {
  tearDown(() => language.value = Language.en);

  /// The API as `permissions` see it: Lindenhof, and what `apartments` and
  /// `tenants` answer for it.
  FakeBackend backendOf({
    List<String> permissions = const ['BUILDING_READ', 'APARTMENT_READ', 'TENANT_READ'],
    required Future<http.Response> Function() apartments,
    Future<http.Response> Function()? tenants,
  }) => FakeBackend(
    (request) async => switch (request.url.path.split('/').last) {
      'me' => json(me(permissions: permissions)),
      'buildings' => json(page([building('Lindenhof', apartments: 2)])),
      'apartments' => apartments(),
      'tenants' => (tenants ?? () async => json(page([])))(),
      _ => refused(404, 'not_found'),
    },
  );

  /// The app signed in on `backend`, on Lindenhof's apartments.
  Future<void> openLindenhof(WidgetTester tester, FakeBackend backend, {FakeAuthenticator? keycloak}) async {
    final services = Services(
      backend.client,
      keycloak ?? FakeAuthenticator(),
      sessionStore: MemoryStore('{"access_token":"a1","refresh_token":"r1"}'),
    );
    await services.start();
    await tester.pumpWidget(BmsApp(services: services));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Lindenhof'));
    await tester.pumpAndSettle();
  }

  String? errorText(WidgetTester tester) => tester.widget<Text>(find.byKey(const ValueKey('error'))).data;

  testWidgets('a building lists its apartments: label, rooms, rent, status and who lives there', (tester) async {
    final backend = backendOf(
      apartments: () async =>
          json(page([apartment('1A', rent: 850), apartment('1B', rooms: 2, rent: 640.5, status: 'VACANT')])),
      tenants: () async => json(page([tenant('1A', 'Zoë', 'Meier'), tenant('1B', 'Anna', 'Adler', active: false)])),
    );
    await openLindenhof(tester, backend);

    expect(find.text('Lindenhof'), findsOneWidget);
    expect(find.text('1A'), findsOneWidget);
    expect(find.text('Rooms 3 · Kitchens 1 · Toilets 2'), findsOneWidget);
    expect(find.text('€850.00'), findsOneWidget);
    expect(find.text('Occupied'), findsOneWidget);
    expect(find.text('Zoë Meier'), findsOneWidget);
    expect(find.text('1B'), findsOneWidget);
    expect(find.text('€640.50'), findsOneWidget);
    expect(find.text('Vacant'), findsOneWidget);
    expect(find.text('Anna Adler'), findsNothing);
    expect(
      [for (final request in backend.requests.skip(2)) '${request.url.path.split('/').last}?${request.url.query}'],
      ['me?', 'apartments?buildingId=id-Lindenhof&limit=200', 'tenants?buildingId=id-Lindenhof&limit=200'],
    );
  });

  testWidgets('rent is written in the building\'s currency, with its own digits', (tester) async {
    await openLindenhof(
      tester,
      backendOf(apartments: () async => json(page([apartment('1A', rent: 85000, currency: 'XAF')]))),
    );

    expect(find.text('FCFA85,000'), findsOneWidget);
  });

  testWidgets('a language switch rewords the page and its amounts', (tester) async {
    await openLindenhof(tester, backendOf(apartments: () async => json(page([apartment('1A', rent: 850)]))));

    await tester.tap(find.byKey(const ValueKey('language')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Deutsch').last);
    await tester.pumpAndSettle();

    expect(find.text('Räume 3 · Küchen 1 · Toiletten 2'), findsOneWidget);
    expect(find.text('850,00 €'), findsOneWidget);
    expect(find.text('Vermietet'), findsOneWidget);
  });

  testWidgets('says it is loading until the apartments arrive', (tester) async {
    final answer = Completer<http.Response>();
    final backend = backendOf(apartments: () => answer.future);
    await openLindenhof(tester, backend);

    expect(find.text('Loading apartments.'), findsOneWidget);

    answer.complete(json(page([apartment('1A')])));
    await tester.pumpAndSettle();

    expect(find.text('1A'), findsOneWidget);
  });

  testWidgets('none yet reads as the web says it', (tester) async {
    final backend = backendOf(apartments: () async => json(page([])));
    await openLindenhof(tester, backend);

    expect(find.text('No apartments here'), findsOneWidget);
    expect(backend.paths.where((path) => path == '/tenants'), isEmpty);
  });

  testWidgets('an assistant without the apartments\' grant sees nothing to show', (tester) async {
    final backend = backendOf(permissions: ['BUILDING_READ'], apartments: () async => json(page([apartment('1A')])));
    await openLindenhof(tester, backend);

    expect(find.text('Nothing to show yet'), findsOneWidget);
    expect(backend.paths, ['/me', '/buildings', '/me']);
  });

  testWidgets('an assistant without the tenants\' grant sees the apartments, and no tenant', (tester) async {
    final backend = backendOf(
      permissions: ['BUILDING_READ', 'APARTMENT_READ'],
      apartments: () async => json(page([apartment('1A')])),
      tenants: () async => json(page([tenant('1A', 'Zoë', 'Meier')])),
    );
    await openLindenhof(tester, backend);

    expect(find.text('1A'), findsOneWidget);
    expect(find.text('Zoë Meier'), findsNothing);
    expect(backend.paths.last, '/apartments');
  });

  testWidgets('a failure says so, and can be tried again', (tester) async {
    var failing = true;
    final backend = backendOf(
      apartments: () async => failing ? http.Response('Server error', 500) : json(page([apartment('1A')])),
    );
    await openLindenhof(tester, backend);
    expect(errorText(tester), 'The apartments could not be loaded.');

    failing = false;
    await tester.tap(find.text('Try again'));
    await tester.pumpAndSettle();

    expect(find.text('1A'), findsOneWidget);
  });

  testWidgets('are read again when pulled down', (tester) async {
    final backend = backendOf(apartments: () async => json(page([apartment('1A')])));
    await openLindenhof(tester, backend);

    await tester.fling(find.text('1A'), const Offset(0, 400), 1000);
    await tester.pumpAndSettle();

    expect(backend.paths.skip(2), ['/me', '/apartments', '/tenants', '/me', '/apartments', '/tenants']);
  });

  testWidgets('back returns to the buildings', (tester) async {
    await openLindenhof(tester, backendOf(apartments: () async => json(page([apartment('1A')]))));

    await tester.pageBack();
    await tester.pumpAndSettle();

    expect(find.text('Buildings'), findsOneWidget);
    expect(find.text('1A'), findsNothing);
  });

  testWidgets('a session Keycloak ends here shows the sign-in, not this page', (tester) async {
    var ended = false;
    final backend = backendOf(
      apartments: () async => ended ? refused(401, 'not_signed_in') : json(page([apartment('1A')])),
    );
    await openLindenhof(tester, backend, keycloak: FakeAuthenticator(refreshAnswer: null));

    ended = true;
    await tester.fling(find.text('1A'), const Offset(0, 400), 1000);
    await tester.pumpAndSettle();

    expect(find.byKey(const ValueKey('sign-in')), findsOneWidget);
    expect(find.text('1A'), findsNothing);
  });
}
