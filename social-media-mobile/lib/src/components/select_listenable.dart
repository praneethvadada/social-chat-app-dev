import 'package:flutter/widgets.dart';

/// Rebuilds [builder] only when the value picked by [select] actually changes,
/// even though [listen] may fire for many unrelated reasons (another chat's
/// message, someone else going online, ...). Values are compared with ==, so
/// records like `(unread, online, preview)` work as expected.
class SelectListenable<T> extends StatefulWidget {
  final List<Listenable> listen;
  final T Function() select;
  final Widget Function(BuildContext context, T value) builder;

  const SelectListenable({super.key, required this.listen, required this.select, required this.builder});

  @override
  State<SelectListenable<T>> createState() => _SelectListenableState<T>();
}

class _SelectListenableState<T> extends State<SelectListenable<T>> {
  late T _value;

  @override
  void initState() {
    super.initState();
    _value = widget.select();
    for (final l in widget.listen) {
      l.addListener(_changed);
    }
  }

  @override
  void didUpdateWidget(covariant SelectListenable<T> old) {
    super.didUpdateWidget(old);
    if (!_sameListenables(old.listen, widget.listen)) {
      for (final l in old.listen) {
        l.removeListener(_changed);
      }
      for (final l in widget.listen) {
        l.addListener(_changed);
      }
    }
    // The parent rebuilt (e.g. a new builder closure): always rebuild with fresh inputs.
    _value = widget.select();
  }

  bool _sameListenables(List<Listenable> a, List<Listenable> b) {
    if (a.length != b.length) return false;
    for (var i = 0; i < a.length; i++) {
      if (!identical(a[i], b[i])) return false;
    }
    return true;
  }

  void _changed() {
    if (!mounted) return;
    final next = widget.select();
    if (next == _value) return;
    setState(() => _value = next);
  }

  @override
  void dispose() {
    for (final l in widget.listen) {
      l.removeListener(_changed);
    }
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => widget.builder(context, _value);
}
