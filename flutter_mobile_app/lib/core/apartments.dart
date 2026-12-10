import 'api_client.dart';
import 'paging.dart';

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

/// A building's apartments by label, through every page (BM-66).
Future<List<Apartment>> readApartments(ApiClient client, String buildingId) =>
    readAll(client, '/apartments?buildingId=$buildingId', Apartment.fromJson);

/// The tenant living in each of a building's apartments, by apartment id.
/// The list holds past tenants too, so every page is read: the current one
/// can sit on any (BM-66).
Future<Map<String, Tenant>> readActiveTenants(ApiClient client, String buildingId) async {
  final tenants = await readAll(client, '/tenants?buildingId=$buildingId', Tenant.fromJson);
  return {
    for (final tenant in tenants)
      if (tenant.active) tenant.apartmentId: tenant,
  };
}
