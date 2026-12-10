import 'api_client.dart';

/// An apartment, as `GET /apartments` lists it: only what the phone shows.
class Apartment {
  Apartment.fromJson(Map<String, dynamic> json)
    : id = json['id'] as String,
      label = json['label'] as String,
      rooms = json['rooms'] as int,
      kitchens = json['kitchens'] as int,
      toilets = json['toilets'] as int,
      baseRent = json['baseRent'] as num,
      status = json['status'] as String,
      currency = json['currency'] as String;

  final String id;
  final String label;
  final int rooms;
  final int kitchens;
  final int toilets;
  final num baseRent;
  final String status;

  /// The building's, as every amount travels with its currency (BM-5).
  final String currency;
}

/// A tenant, as `GET /tenants` lists them: only what the phone shows.
class Tenant {
  Tenant.fromJson(Map<String, dynamic> json)
    : apartmentId = json['apartmentId'] as String,
      name = '${json['firstName']} ${json['lastName']}',
      active = json['active'] as bool;

  final String apartmentId;
  final String name;
  final bool active;
}

/// A building's apartments by label, one page of 200, as the buildings.
Future<List<Apartment>> readApartments(ApiClient client, String buildingId) async {
  final page = await client.get('/apartments?buildingId=$buildingId&limit=200') as Map<String, dynamic>;
  return [for (final item in page['items'] as List) Apartment.fromJson(item as Map<String, dynamic>)];
}

/// The tenant living in each of a building's apartments, by apartment id. One
/// page of 200 holds past tenants too: a building's, not an owner's.
Future<Map<String, Tenant>> readActiveTenants(ApiClient client, String buildingId) async {
  final page = await client.get('/tenants?buildingId=$buildingId&limit=200') as Map<String, dynamic>;
  final tenants = [for (final item in page['items'] as List) Tenant.fromJson(item as Map<String, dynamic>)];
  return {
    for (final tenant in tenants)
      if (tenant.active) tenant.apartmentId: tenant,
  };
}
