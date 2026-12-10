import 'package:flutter/material.dart';

import '../core/buildings.dart';
import '../core/i18n.dart';
import '../core/reading.dart';
import '../core/services.dart';
import 'apartments_page.dart';

/// The buildings the signed-in person may read (BM-40): an owner's own, an
/// assistant's owners'. An administrator is pointed to the web, an assistant
/// given no buildings sees the web's "nothing to show yet". A building opens
/// its apartments (BM-60).
class BuildingsPage extends StatelessWidget {
  const BuildingsPage({super.key, required this.services});

  final Services services;

  Future<Shown<List<Building>>> _read() async {
    final client = services.client;
    final me = await readMe(client);
    if (me.admin) {
      return const Message(TranslationKey.mobileAdminElsewhere);
    }
    if (!me.readsBuildings) {
      return const Message(TranslationKey.noAccessTitle, TranslationKey.noAccessBody);
    }
    final buildings = await readBuildings(client);
    return buildings.isEmpty
        ? const Message(TranslationKey.buildingsEmptyTitle, TranslationKey.buildingsEmptyBody)
        : Ready(buildings);
  }

  @override
  Widget build(BuildContext context) => Reading(
    heading: t(TranslationKey.buildingsTitle),
    loading: TranslationKey.buildingsLoading,
    failed: TranslationKey.buildingsLoadFailed,
    read: _read,
    ready: (buildings) => [for (final building in buildings) _BuildingCard(building, services)],
    actions: [
      IconButton(
        key: const ValueKey('sign-out'),
        icon: const Icon(Icons.logout),
        tooltip: t(TranslationKey.appSignOut),
        onPressed: services.auth.signOut,
      ),
    ],
  );
}

class _BuildingCard extends StatelessWidget {
  const _BuildingCard(this.building, this.services);

  final Building building;
  final Services services;

  @override
  Widget build(BuildContext context) => Card(
    key: ValueKey('building-${building.id}'),
    child: ListTile(
      title: Text(building.name),
      subtitle: building.address.isEmpty ? null : Text(building.address),
      trailing: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        crossAxisAlignment: CrossAxisAlignment.end,
        children: [
          Text('${building.apartmentCount}', style: Theme.of(context).textTheme.titleMedium),
          Text(t(TranslationKey.buildingsApartments), style: Theme.of(context).textTheme.bodySmall),
        ],
      ),
      onTap: () => Navigator.of(context).push(
        MaterialPageRoute<void>(
          builder: (_) => ApartmentsPage(services: services, building: building),
        ),
      ),
    ),
  );
}
