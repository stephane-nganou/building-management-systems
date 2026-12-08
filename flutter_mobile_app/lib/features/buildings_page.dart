import 'package:flutter/material.dart';

import '../core/api_client.dart';
import '../core/buildings.dart';
import '../core/i18n.dart';
import '../core/rail.dart';
import '../core/services.dart';
import '../core/tokens.dart';

/// The buildings the signed-in person may read (BM-40): an owner's own, an
/// assistant's owners'. An administrator is pointed to the web, an assistant
/// given no buildings sees the web's "nothing to show yet". Read on opening
/// and when pulled down.
class BuildingsPage extends StatefulWidget {
  const BuildingsPage({super.key, required this.services});

  final Services services;

  @override
  State<BuildingsPage> createState() => _BuildingsPageState();
}

/// What the page shows: one of these at a time.
sealed class _View {
  const _View();
}

class _Loading extends _View {
  const _Loading();
}

class _Message extends _View {
  const _Message(this.title, [this.body]);

  final TranslationKey title;
  final TranslationKey? body;
}

class _Failed extends _View {
  const _Failed(this.error);

  final TranslationKey error;
}

class _Ready extends _View {
  const _Ready(this.buildings);

  final List<Building> buildings;
}

class _BuildingsPageState extends State<BuildingsPage> {
  _View _view = const _Loading();

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final view = await _read();
    if (mounted) {
      setState(() => _view = view);
    }
  }

  Future<_View> _read() async {
    final client = widget.services.client;
    try {
      final me = await readMe(client);
      if (me.admin) {
        return const _Message(TranslationKey.mobileAdminElsewhere);
      }
      if (!me.readsBuildings) {
        return const _Message(TranslationKey.noAccessTitle, TranslationKey.noAccessBody);
      }
      final buildings = await readBuildings(client);
      return buildings.isEmpty
          ? const _Message(TranslationKey.buildingsEmptyTitle, TranslationKey.buildingsEmptyBody)
          : _Ready(buildings);
    } on ApiException catch (failure) {
      return _Failed(refusal(failure, TranslationKey.buildingsLoadFailed));
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: rail(
      actions: [
        IconButton(
          key: const ValueKey('sign-out'),
          icon: const Icon(Icons.logout),
          tooltip: t(TranslationKey.appSignOut),
          onPressed: widget.services.auth.signOut,
        ),
      ],
    ),
    body: RefreshIndicator(
      onRefresh: _load,
      child: ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.all(Tokens.space16),
        children: [
          Text(t(TranslationKey.buildingsTitle), style: Theme.of(context).textTheme.headlineSmall),
          const SizedBox(height: Tokens.space16),
          ..._body(context),
        ],
      ),
    ),
  );

  List<Widget> _body(BuildContext context) => switch (_view) {
    _Loading() => [Text(t(TranslationKey.buildingsLoading), key: const ValueKey('loading'))],
    _Message(:final title, :final body) => [
      Text(t(title), key: const ValueKey('message'), style: Theme.of(context).textTheme.titleMedium),
      if (body != null) Text(t(body)),
    ],
    _Failed(:final error) => [
      Text(
        t(error),
        key: const ValueKey('error'),
        style: TextStyle(color: Theme.of(context).colorScheme.error),
      ),
      const SizedBox(height: Tokens.space8),
      OutlinedButton(onPressed: _retry, child: Text(t(TranslationKey.mobileRetry))),
    ],
    _Ready(:final buildings) => [for (final building in buildings) _BuildingCard(building)],
  };

  void _retry() {
    setState(() => _view = const _Loading());
    _load();
  }
}

class _BuildingCard extends StatelessWidget {
  const _BuildingCard(this.building);

  final Building building;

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
    ),
  );
}
