import 'package:flutter/material.dart';

import '../core/apartments.dart';
import '../core/buildings.dart';
import '../core/i18n.dart';
import '../core/money.dart';
import '../core/reading.dart';
import '../core/services.dart';

/// An apartment with the tenant living in it, if any is, or if the reader may
/// see tenants at all.
typedef Let = ({Apartment apartment, Tenant? tenant});

/// A building's apartments, read only (BM-60): label, rooms, rent in the
/// building's currency, status and the active tenant. Read under the
/// apartments' grant, tenants only under theirs; without the first, the web's
/// "nothing to show yet".
class ApartmentsPage extends StatelessWidget {
  const ApartmentsPage({super.key, required this.services, required this.building});

  final Services services;
  final Building building;

  Future<Shown<List<Let>>> _read() async {
    final client = services.client;
    final me = await readMe(client);
    if (!me.readsApartments) {
      return const Message(TranslationKey.noAccessTitle, TranslationKey.noAccessBody);
    }
    final apartments = await readApartments(client, building.id);
    if (apartments.isEmpty) {
      return const Message(TranslationKey.apartmentsEmptyTitle);
    }
    final tenants = me.readsTenants ? await readActiveTenants(client, building.id) : const <String, Tenant>{};
    return Ready([for (final apartment in apartments) (apartment: apartment, tenant: tenants[apartment.id])]);
  }

  /// Pushed, it is still rebuilt with the app on a language switch: the
  /// navigator tells its routes (`ModalRoute.changedExternalState`).
  @override
  Widget build(BuildContext context) => Reading(
    heading: building.name,
    loading: TranslationKey.apartmentsLoading,
    failed: TranslationKey.apartmentsLoadFailed,
    read: _read,
    ready: (lets) => [for (final let in lets) _ApartmentCard(let)],
  );
}

class _ApartmentCard extends StatelessWidget {
  const _ApartmentCard(this.let);

  final Let let;

  @override
  Widget build(BuildContext context) {
    final (:apartment, :tenant) = let;
    final text = Theme.of(context).textTheme;
    return Card(
      key: ValueKey('apartment-${apartment.id}'),
      child: ListTile(
        title: Text(apartment.label),
        subtitle: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              [
                '${t(TranslationKey.apartmentsRooms)} ${apartment.rooms}',
                '${t(TranslationKey.apartmentsKitchens)} ${apartment.kitchens}',
                '${t(TranslationKey.apartmentsToilets)} ${apartment.toilets}',
              ].join(' · '),
            ),
            if (tenant != null) Text(tenant.name, key: ValueKey('tenant-${apartment.id}'), style: text.bodyLarge),
          ],
        ),
        trailing: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            Text(money(apartment.baseRent, apartment.currency), style: text.titleMedium),
            Text(t(label('status', apartment.status)), style: text.bodySmall),
          ],
        ),
      ),
    );
  }
}
