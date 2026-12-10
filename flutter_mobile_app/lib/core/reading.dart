import 'package:flutter/material.dart';

import 'api_exception.dart';
import 'i18n.dart';
import 'rail.dart';
import 'tokens.dart';

/// What a screen that reads data shows, one at a time. A read answers a
/// [Message] in place of the data, or the data [Ready].
sealed class Shown<T> {
  const Shown();
}

class _Loading<T> extends Shown<T> {
  const _Loading();
}

class _Failed<T> extends Shown<T> {
  const _Failed(this.error);

  final TranslationKey error;
}

class Message<T> extends Shown<T> {
  const Message(this.title, [this.body]);

  final TranslationKey title;
  final TranslationKey? body;
}

class Ready<T> extends Shown<T> {
  const Ready(this.value);

  final T value;
}

/// A screen that reads on opening and when pulled down: loading, failed with
/// a retry, a message, or the data under its heading. A refusal is worded by
/// its code, else `failed`.
class Reading<T> extends StatefulWidget {
  const Reading({
    super.key,
    required this.heading,
    required this.loading,
    required this.failed,
    required this.read,
    required this.ready,
    this.actions = const [],
  });

  final String heading;
  final TranslationKey loading;
  final TranslationKey failed;
  final Future<Shown<T>> Function() read;
  final List<Widget> Function(T value) ready;
  final List<Widget> actions;

  @override
  State<Reading<T>> createState() => _ReadingState<T>();
}

class _ReadingState<T> extends State<Reading<T>> {
  Shown<T> _shown = const _Loading();

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    Shown<T> shown;
    try {
      shown = await widget.read();
    } on ApiException catch (failure) {
      shown = _Failed(refusal(failure, widget.failed));
    }
    if (mounted) {
      setState(() => _shown = shown);
    }
  }

  void _retry() {
    setState(() => _shown = const _Loading());
    _load();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: rail(actions: widget.actions),
    body: RefreshIndicator(
      onRefresh: _load,
      child: ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.all(Tokens.space16),
        children: [
          Text(widget.heading, style: Theme.of(context).textTheme.headlineSmall),
          const SizedBox(height: Tokens.space16),
          ..._body(context),
        ],
      ),
    ),
  );

  List<Widget> _body(BuildContext context) => switch (_shown) {
    _Loading() => [Text(t(widget.loading), key: const ValueKey('loading'))],
    _Failed(:final error) => [
      ErrorText(error),
      const SizedBox(height: Tokens.space8),
      OutlinedButton(onPressed: _retry, child: Text(t(TranslationKey.mobileRetry))),
    ],
    Message(:final title, :final body) => [
      Text(t(title), key: const ValueKey('message'), style: Theme.of(context).textTheme.titleMedium),
      if (body != null) Text(t(body)),
    ],
    Ready(:final value) => widget.ready(value),
  };
}
