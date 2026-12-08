import 'package:flutter/widgets.dart';
import 'package:provider/provider.dart';

import '../state/chat_store.dart';
import 'select_listenable.dart';

/// Like `Consumer<ChatStore>`, but redraws only when [select]'s value changes.
/// [messages]: listen to message/unread changes. [presence]: listen to online/typing changes.
class ChatStoreSelect<T> extends StatelessWidget {
  final T Function(ChatStore store) select;
  final Widget Function(BuildContext context, ChatStore store, Widget? child) builder;
  final bool messages;
  final bool presence;

  const ChatStoreSelect({
    super.key,
    required this.select,
    required this.builder,
    this.messages = true,
    this.presence = false,
  });

  @override
  Widget build(BuildContext context) {
    final store = Provider.of<ChatStore>(context, listen: false);
    return SelectListenable<T>(
      listen: [if (messages) store, if (presence) store.presence],
      select: () => select(store),
      builder: (context, _) => builder(context, store, null),
    );
  }
}
