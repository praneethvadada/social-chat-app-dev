import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';

import '../config/api_config.dart';
import '../theme/colors.dart';

/// Opens a public page (terms, privacy policy, ...) in the browser.
Future<void> openLegalPage(BuildContext context, String url) async {
  final messenger = ScaffoldMessenger.maybeOf(context);
  var opened = false;
  try {
    opened = await launchUrl(Uri.parse(url), mode: LaunchMode.externalApplication);
  } catch (_) {
    // No browser available: show the address instead.
  }
  if (!opened) {
    messenger?.showSnackBar(SnackBar(content: Text('Open this page in your browser: $url')));
  }
}

/// "[prefix] Terms of Service and Privacy Policy", with both names tappable.
class LegalNotice extends StatelessWidget {
  const LegalNotice({super.key, required this.prefix, this.alignment = WrapAlignment.center});

  final String prefix;
  final WrapAlignment alignment;

  @override
  Widget build(BuildContext context) {
    final style = Theme.of(context)
        .textTheme
        .bodySmall
        ?.copyWith(color: ThemedColors.of(context).text, height: 1.4);
    Widget link(String label, String url) => Semantics(
          link: true,
          child: InkWell(
            onTap: () => openLegalPage(context, url),
            child: Padding(
              padding: const EdgeInsets.symmetric(vertical: 6),
              child: Text(label,
                  style: style?.copyWith(
                      color: AppColors.primary,
                      fontWeight: FontWeight.w600,
                      decoration: TextDecoration.underline,
                      decorationColor: AppColors.primary)),
            ),
          ),
        );
    return Wrap(
      alignment: alignment,
      crossAxisAlignment: WrapCrossAlignment.center,
      children: [
        Text('$prefix ', style: style),
        link('Terms of Service', ApiConfig.termsUrl),
        Text(' and ', style: style),
        link('Privacy Policy', ApiConfig.privacyUrl),
      ],
    );
  }
}
