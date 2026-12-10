import 'api_client.dart';

/// The largest page the API gives, `PageQuery`'s (BM-41).
const maxLimit = 200;

/// Every row of the list at `path`, read a page of the largest size at a time
/// until the total is reached, as the web's `core/paging.ts::readAll`. Stops
/// at an empty page, so rows deleted meanwhile cannot make it loop. A failure
/// on any page fails the read.
Future<List<T>> readAll<T>(ApiClient client, String path, T Function(Map<String, dynamic> json) fromJson) async {
  final separator = path.contains('?') ? '&' : '?';
  final rows = <T>[];
  while (true) {
    final page = await client.get('$path${separator}limit=$maxLimit&offset=${rows.length}') as Map<String, dynamic>;
    final items = page['items'] as List;
    rows.addAll([for (final item in items) fromJson(item as Map<String, dynamic>)]);
    if (items.isEmpty || rows.length >= (page['total'] as int)) {
      return rows;
    }
  }
}
