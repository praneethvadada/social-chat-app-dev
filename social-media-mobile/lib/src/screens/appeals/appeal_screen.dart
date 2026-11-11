import 'package:flutter/material.dart';

import '../../services/api_service.dart';
import '../../services/moderation_api.dart';
import '../../theme/colors.dart';

/// Appeal a moderation decision, or answer a request for more information.
///
/// Works when signed out (a suspended or banned user cannot sign in), so it asks for the
/// account's email or username and password. They are sent with each request and never stored.
class AppealScreen extends StatefulWidget {
  /// Reference number from the notice or email (a moderation action id).
  final int? actionId;

  /// Set when answering a request for more information on an existing appeal.
  final int? replyToAppealId;

  const AppealScreen({super.key, this.actionId, this.replyToAppealId});

  @override
  State<AppealScreen> createState() => _AppealScreenState();
}

class _AppealScreenState extends State<AppealScreen> {
  final _identifier = TextEditingController();
  final _password = TextEditingController();
  final _reference = TextEditingController();
  final _reason = TextEditingController();
  final _details = TextEditingController();
  bool _busy = false;
  bool _done = false;
  String? _error;

  bool get _replying => widget.replyToAppealId != null;

  @override
  void initState() {
    super.initState();
    if (widget.actionId != null) _reference.text = widget.actionId.toString();
    ApiService.getEmail().then((e) {
      if (mounted && _identifier.text.isEmpty && e != null) _identifier.text = e;
    });
  }

  @override
  void dispose() {
    for (final c in [_identifier, _password, _reference, _reason, _details]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _send() async {
    final id = _identifier.text.trim();
    final ref = int.tryParse(_reference.text.trim());
    if (id.isEmpty || _password.text.isEmpty) return _fail('Enter your email or username and your password.');
    if (_replying) {
      if (_details.text.trim().length < 3) return _fail('Please write your response.');
    } else {
      if (ref == null) return _fail('Enter the reference number from your notice or email.');
      if (_reason.text.trim().isEmpty) return _fail('Tell us briefly why you are appealing.');
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      if (_replying) {
        await ModerationApi.respond(identifier: id, password: _password.text, appealId: widget.replyToAppealId!, text: _details.text);
      } else {
        await ModerationApi.submit(identifier: id, password: _password.text, actionId: ref!, reason: _reason.text, description: _details.text);
      }
      if (mounted) setState(() => _done = true);
    } on AppealException catch (e) {
      _fail(e.message);
    } catch (_) {
      _fail('No connection. Check your internet and try again.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _fail(String m) {
    if (mounted) setState(() => _error = m);
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: Text(_replying ? 'Reply to our request' : 'Appeal a decision')),
      body: SafeArea(
        child: _done ? _success(theme) : _form(theme),
      ),
    );
  }

  Widget _success(ThemeData theme) => Center(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            const Icon(Icons.check_circle, size: 56, color: AppColors.primary),
            const SizedBox(height: 12),
            Text(_replying ? 'Response sent' : 'Appeal submitted', style: theme.textTheme.titleLarge),
            const SizedBox(height: 8),
            const Text("We'll review it and let you know the result by notification and email.", textAlign: TextAlign.center),
            const SizedBox(height: 20),
            FilledButton(onPressed: () => Navigator.of(context).pop(true), child: const Text('Done')),
          ]),
        ),
      );

  Widget _form(ThemeData theme) => ListView(
        padding: const EdgeInsets.all(20),
        children: [
          Text(
            _replying
                ? 'Answer the question from our team. Your response is added to your appeal.'
                : 'If you think a decision about your account or content was a mistake, tell us why. A person reviews every appeal.',
            style: theme.textTheme.bodyMedium,
          ),
          const SizedBox(height: 16),
          TextField(
            controller: _identifier,
            enabled: !_busy,
            keyboardType: TextInputType.emailAddress,
            autocorrect: false,
            decoration: const InputDecoration(labelText: 'Email or username', border: OutlineInputBorder()),
          ),
          const SizedBox(height: 12),
          TextField(
            controller: _password,
            enabled: !_busy,
            obscureText: true,
            enableSuggestions: false,
            autocorrect: false,
            decoration: const InputDecoration(
              labelText: 'Password',
              helperText: 'Used only to confirm it is you. Not saved.',
              border: OutlineInputBorder(),
            ),
          ),
          if (!_replying) ...[
            const SizedBox(height: 12),
            TextField(
              controller: _reference,
              enabled: !_busy && widget.actionId == null,
              keyboardType: TextInputType.number,
              decoration: const InputDecoration(labelText: 'Reference number', helperText: 'Shown as "Reference: #…" in your notice or email', border: OutlineInputBorder()),
            ),
            const SizedBox(height: 12),
            TextField(
              controller: _reason,
              enabled: !_busy,
              maxLength: 100,
              decoration: const InputDecoration(labelText: 'Why are you appealing?', border: OutlineInputBorder()),
            ),
          ],
          const SizedBox(height: 4),
          TextField(
            controller: _details,
            enabled: !_busy,
            maxLength: 2000,
            minLines: 3,
            maxLines: 6,
            decoration: InputDecoration(labelText: _replying ? 'Your response' : 'More details (optional)', border: const OutlineInputBorder()),
          ),
          if (_error != null) Padding(padding: const EdgeInsets.only(bottom: 8), child: Text(_error!, style: const TextStyle(color: AppColors.danger))),
          const SizedBox(height: 8),
          FilledButton(
            onPressed: _busy ? null : _send,
            child: _busy
                ? const SizedBox(height: 18, width: 18, child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white))
                : Text(_replying ? 'Send response' : 'Submit appeal'),
          ),
        ],
      );
}
