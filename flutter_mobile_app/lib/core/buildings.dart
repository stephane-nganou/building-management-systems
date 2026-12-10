import 'api_client.dart';

/// Who is signed in, as `GET /me` describes them: only what the phone decides
/// on.
class Me {
  Me.fromJson(Map<String, dynamic> json)
    : admin = json['admin'] as bool,
      permissions = {for (final permission in json['permissions'] as List) permission as String};

  final bool admin;
  final Set<String> permissions;

  bool get readsBuildings => permissions.contains('BUILDING_READ');
  bool get readsApartments => permissions.contains('APARTMENT_READ');
  bool get readsTenants => permissions.contains('TENANT_READ');
}

/// A building, as `GET /buildings` lists it.
class Building {
  Building.fromJson(Map<String, dynamic> json)
    : id = json['id'] as String,
      name = json['name'] as String,
      street = json['street'] as String?,
      postalCode = json['postalCode'] as String?,
      city = json['city'] as String?,
      apartmentCount = json['apartmentCount'] as int;

  final String id;
  final String name;
  final String? street;
  final String? postalCode;
  final String? city;
  final int apartmentCount;

  /// The address on one line, as far as it is known.
  String get address => [
    street,
    [postalCode, city].nonNulls.join(' '),
  ].where((part) => part?.isNotEmpty ?? false).join(', ');
}

Future<Me> readMe(ApiClient client) async => Me.fromJson(await client.get('/me') as Map<String, dynamic>);

/// One page of 200, by name: more than an owner runs. A page beyond it is a
/// story of its own, with the list's paging (PLAN.md, E6).
Future<List<Building>> readBuildings(ApiClient client) async {
  final page = await client.get('/buildings?limit=200') as Map<String, dynamic>;
  return [for (final item in page['items'] as List) Building.fromJson(item as Map<String, dynamic>)];
}
