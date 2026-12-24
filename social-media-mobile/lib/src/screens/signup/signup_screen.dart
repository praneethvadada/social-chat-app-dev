import 'package:country_code_picker/country_code_picker.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart' show DateFormat;
import '../../components/app_logo.dart';
import '../../components/custom_text_field.dart';
import '../../components/legal_links.dart';
import '../../components/phone_number_field.dart';
import '../../components/segment_tabs.dart';
import '../../components/two_step_card.dart';
import '../../theme/colors.dart';
import '../../services/api_service.dart';
import '../../state/app_state_manager.dart';
import '../../utils/age.dart';
import '../../utils/friendly_error.dart';
import 'otp_screen.dart';

class SignupScreen extends ConsumerStatefulWidget {
  const SignupScreen({super.key});

  @override
  ConsumerState<SignupScreen> createState() => _SignupScreenState();
}

class _SignupScreenState extends ConsumerState<SignupScreen>
    with SingleTickerProviderStateMixin {
  final TextEditingController _fullNameCtrl = TextEditingController();
  final TextEditingController _usernameCtrl = TextEditingController();
  final TextEditingController _emailCtrl = TextEditingController();
  final TextEditingController _phoneCtrl = TextEditingController();
  final TextEditingController _passwordCtrl = TextEditingController();
  bool _obscure = true;
  bool _isLoading = false;
  DateTime? _dateOfBirth;
  bool _acceptedTerms = false;

  /// Set once an under-age date was submitted, so it can't simply be changed and retried.
  /// Kept until the app is closed.
  static bool _ageRefused = false;

  /// 0 = sign up with Email, 1 = sign up with Phone — matches the backend's
  /// "exactly one of email or phoneNumber" signup requirement.
  int _method = 0;

  /// ISO code of the country picked at the top of the form. Phone sign-up (SMS code) is only offered for India;
  /// every other country signs up with email only.
  String _countryIso = 'IN';
  bool get _isIndia => kPhoneAuthEnabled && _countryIso == 'IN';

  late final AnimationController _animController;
  late final Animation<Offset> _slide;
  late final Animation<double> _fade;

  @override
  void initState() {
    super.initState();
    _animController = AnimationController(
        vsync: this, duration: const Duration(milliseconds: 250));
    _slide = Tween<Offset>(begin: const Offset(0, 0.04), end: Offset.zero)
        .animate(
            CurvedAnimation(parent: _animController, curve: Curves.easeOut));
    _fade = CurvedAnimation(parent: _animController, curve: Curves.easeIn);
    _animController.forward();
    _redirectIfLoggedIn();
  }

  Future<void> _redirectIfLoggedIn() async {
    final hasSession = await ApiService.hasSession();
    if (!mounted || !hasSession) return;
    try {
      ref.read(appStateProvider.notifier).goToAuthenticated();
    } catch (_) {}
  }

  @override
  void dispose() {
    _fullNameCtrl.dispose();
    _usernameCtrl.dispose();
    _emailCtrl.dispose();
    _phoneCtrl.dispose();
    _passwordCtrl.dispose();
    _animController.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    final full = _fullNameCtrl.text.trim();
    final user = _usernameCtrl.text.trim();
    final email = _emailCtrl.text.trim();
    final phone = _phoneCtrl.text.trim();
    final pass = _passwordCtrl.text;
    final snack = ScaffoldMessenger.of(context);
    final usingPhone = _isIndia && _method == 1;

    if (full.isEmpty ||
        user.isEmpty ||
        pass.isEmpty ||
        (usingPhone ? phone.isEmpty : email.isEmpty)) {
      snack.showSnackBar(
          const SnackBar(content: Text('Please fill all fields')));
      return;
    }
    // Found live: nothing was blocking a space (or any other character) in
    // the username here — it would sail through this screen's own
    // check-availability call (which only checks uniqueness, not format)
    // and only get caught later by the backend's own validation. Mirrors
    // RegisterRequest's @Pattern exactly, so this is a pure early-exit — the
    // backend remains the real, authoritative check either way.
    if (!RegExp(r'^[a-zA-Z0-9_.]+$').hasMatch(user)) {
      snack.showSnackBar(const SnackBar(
          content: Text(
              'Username can only contain letters, numbers, underscores, and periods — no spaces')));
      return;
    }
    final dob = _dateOfBirth;
    if (dob == null) {
      snack.showSnackBar(
          const SnackBar(content: Text('Please enter your date of birth')));
      return;
    }
    if (_ageRefused || !isOldEnough(dob)) {
      _ageRefused = true;
      snack.showSnackBar(const SnackBar(
          content: Text('You are not eligible to create an account.')));
      return;
    }
    if (!_acceptedTerms) {
      snack.showSnackBar(const SnackBar(
          content: Text(
              'Please accept the Terms of Service and Privacy Policy to continue')));
      return;
    }
    if (pass.length < 6) {
      snack.showSnackBar(const SnackBar(
          content: Text('Password must be at least 6 characters')));
      return;
    }

    setState(() => _isLoading = true);

    try {
      // Check username (and email, for the email path) availability BEFORE
      // sending an OTP — phone uniqueness is checked later, by the phone
      // OTP/register endpoints themselves (no separate availability check
      // exists for phone on the backend).
      final checkResponse = await ApiService.checkAvailability(
        email: usingPhone ? null : email,
        username: user,
      );

      if (!usingPhone && checkResponse['emailExists'] == true) {
        snack.showSnackBar(
            const SnackBar(content: Text('Email already exists')));
        setState(() => _isLoading = false);
        return;
      }

      if (checkResponse['usernameExists'] == true) {
        snack.showSnackBar(
            const SnackBar(content: Text('Username already exists')));
        setState(() => _isLoading = false);
        return;
      }

      final otpResponse = usingPhone
          ? await ApiService.sendPhoneOtp(
              phoneNumber: phone, purpose: 'PHONE_SIGNUP')
          : await ApiService.sendOtp(email: email);

      if (otpResponse['success'] == true) {
        snack.showSnackBar(
          SnackBar(
              content: Text(usingPhone
                  ? 'OTP sent to your phone'
                  : 'OTP sent to your email')),
        );

        // Navigate to OTP verification screen
        // Pass user data without creating account yet
        if (mounted) {
          Navigator.of(context).push(
            MaterialPageRoute(
              builder: (_) => OtpScreen(
                email: usingPhone ? null : email,
                phoneNumber: usingPhone ? phone : null,
                username: user,
                fullName: full,
                password: pass,
                dateOfBirth: dob,
              ),
            ),
          );
        }
      } else {
        snack.showSnackBar(
          SnackBar(
            content: Text(
              otpResponse['message'] ?? 'Failed to send OTP',
            ),
          ),
        );
      }
    } catch (e) {
      snack.showSnackBar(SnackBar(content: Text(errorText(e))));
    } finally {
      if (mounted) {
        setState(() => _isLoading = false);
      }
    }
  }

  Future<void> _pickDateOfBirth() async {
    FocusScope.of(context).unfocus();
    final now = DateTime.now();
    final picked = await showDatePicker(
      context: context,
      initialDate: _dateOfBirth ?? DateTime(now.year - 20, now.month),
      firstDate: DateTime(now.year - 120),
      lastDate: now,
      initialDatePickerMode: DatePickerMode.year,
      helpText: 'Date of birth',
    );
    if (picked != null && mounted) setState(() => _dateOfBirth = picked);
  }

  Widget _dateOfBirthField(BuildContext context) {
    final themed = ThemedColors.of(context);
    final dob = _dateOfBirth;
    final label = dob == null
        ? 'Date of birth'
        : DateFormat('d MMMM yyyy').format(dob);
    return Semantics(
      button: true,
      child: InkWell(
        onTap: _pickDateOfBirth,
        borderRadius: BorderRadius.circular(12),
        child: InputDecorator(
          decoration: InputDecoration(
              suffixIcon: Icon(Icons.calendar_today_outlined,
                  size: 20, color: themed.muted)),
          child: Text(label,
              style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                  color: dob == null ? themed.mutedSolid : themed.text)),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final mq = MediaQuery.of(context);
    final maxWidth = MediaQuery.of(context).size.width > 520
        ? 520.0
        : MediaQuery.of(context).size.width * 0.94;
    final themed = ThemedColors.of(context);

    return Scaffold(
      // No explicit backgroundColor — see login_screen.dart for why.
      body: SafeArea(
        child: RepaintBoundary(
          child: Center(
            child: SingleChildScrollView(
              padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 24),
              child: Center(
                child: ConstrainedBox(
                  constraints: BoxConstraints(maxWidth: maxWidth),
                  child: SlideTransition(
                    position: _slide,
                    child: FadeTransition(
                      opacity: _fade,
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: <Widget>[
                          const AppLogo(size: 92),
                          const SizedBox(height: 18),
                          Text(
                            'Revolution Chat',
                            style: Theme.of(context)
                                .textTheme
                                .headlineSmall
                                ?.copyWith(
                                    color: AppColors.primary,
                                    fontWeight: FontWeight.w700),
                          ),
                          const SizedBox(height: 6),
                          Text(
                            'Connect with friends and share moments',
                            textAlign: TextAlign.center,
                            style: Theme.of(context)
                                .textTheme
                                .bodyMedium
                                ?.copyWith(color: themed.muted),
                          ),
                          const SizedBox(height: 22),
                          CustomTextField(
                              controller: _fullNameCtrl,
                              hintText: 'Full Name',
                              keyboardType: TextInputType.name),
                          const SizedBox(height: 12),
                          CustomTextField(
                              controller: _usernameCtrl,
                              hintText: 'Username',
                              keyboardType: TextInputType.text),
                          const SizedBox(height: 16),
                          if (kPhoneAuthEnabled) ...[
                            Container(
                              width: double.infinity,
                              decoration: BoxDecoration(
                                border: Border.all(color: themed.border),
                                borderRadius: BorderRadius.circular(12),
                              ),
                              padding:
                                  const EdgeInsets.symmetric(horizontal: 8),
                              child: Row(
                                children: [
                                  Text('Country',
                                      style: Theme.of(context)
                                          .textTheme
                                          .bodyMedium
                                          ?.copyWith(color: themed.muted)),
                                  const Spacer(),
                                  CountryCodePicker(
                                    initialSelection: 'IN',
                                    favorite: const ['IN'],
                                    showCountryOnly: true,
                                    showOnlyCountryWhenClosed: true,
                                    alignLeft: false,
                                    padding: EdgeInsets.zero,
                                    textStyle: Theme.of(context)
                                        .textTheme
                                        .bodyLarge
                                        ?.copyWith(color: themed.text),
                                    dialogTextStyle:
                                        TextStyle(color: themed.text),
                                    searchStyle: TextStyle(color: themed.text),
                                    backgroundColor: themed.surface,
                                    barrierColor: Colors.black54,
                                    onChanged: (c) => setState(() {
                                      _countryIso = c.code ?? 'IN';
                                      // Outside India there is no phone option: make sure the email form is the one in use.
                                      if (!_isIndia) _method = 0;
                                    }),
                                  ),
                                ],
                              ),
                            ),
                          ],
                          const SizedBox(height: 12),
                          if (_isIndia) ...[
                            SegmentTabs(
                              labels: const ['Email', 'Phone'],
                              currentIndex: _method,
                              onChanged: (i) => setState(() => _method = i),
                            ),
                            const SizedBox(height: 12),
                          ],
                          if (!_isIndia || _method == 0)
                            CustomTextField(
                                controller: _emailCtrl,
                                hintText: 'Email',
                                keyboardType: TextInputType.emailAddress)
                          else
                            PhoneNumberField(
                                controller: _phoneCtrl,
                                hintText: 'Phone number'),
                          if (kPhoneAuthEnabled && !_isIndia)
                            Padding(
                              padding: const EdgeInsets.only(top: 6, left: 4),
                              child: Align(
                                alignment: Alignment.centerLeft,
                                child: Text(
                                    'Sign up with your email. Phone sign-up is only available in India for now.',
                                    style: Theme.of(context)
                                        .textTheme
                                        .bodySmall
                                        ?.copyWith(color: themed.muted)),
                              ),
                            ),
                          const SizedBox(height: 12),
                          CustomTextField(
                            controller: _passwordCtrl,
                            hintText: 'Password',
                            obscureText: _obscure,
                            suffix: IconButton(
                              tooltip: _obscure ? 'Show password' : 'Hide password',
                              icon: Icon(
                                  _obscure
                                      ? Icons.visibility_off
                                      : Icons.visibility,
                                  color: themed.muted),
                              onPressed: () =>
                                  setState(() => _obscure = !_obscure),
                            ),
                          ),
                          const SizedBox(height: 12),
                          _dateOfBirthField(context),
                          const SizedBox(height: 16),
                          const TwoStepCard(),
                          const SizedBox(height: 12),
                          Row(
                            children: [
                              Checkbox(
                                value: _acceptedTerms,
                                activeColor: AppColors.primary,
                                semanticLabel:
                                    'I agree to the Terms of Service and Privacy Policy',
                                onChanged: (v) =>
                                    setState(() => _acceptedTerms = v ?? false),
                              ),
                              const Expanded(
                                child: LegalNotice(
                                    prefix: 'I agree to the',
                                    alignment: WrapAlignment.start),
                              ),
                            ],
                          ),
                          const SizedBox(height: 12),
                          SizedBox(
                            width: double.infinity,
                            child: ElevatedButton(
                              onPressed: _isLoading ? null : _submit,
                              style: ElevatedButton.styleFrom(
                                backgroundColor: AppColors.primary,
                                foregroundColor: Colors.white,
                                elevation: 10,
                                padding:
                                    const EdgeInsets.symmetric(vertical: 16),
                                shape: RoundedRectangleBorder(
                                    borderRadius: BorderRadius.circular(12)),
                              ),
                              child: _isLoading
                                  ? const SizedBox(
                                      width: 20,
                                      height: 20,
                                      child: CircularProgressIndicator(
                                          color: Colors.white),
                                    )
                                  : const Text('Sign Up',
                                      style: TextStyle(
                                          color: Colors.white,
                                          fontWeight: FontWeight.w600)),
                            ),
                          ),
                          const SizedBox(height: 16),
                          GestureDetector(
                            onTap: () {
                              ref.read(appStateProvider.notifier).goToLogin();
                            },
                            child: Text('Already have an account? Login',
                                style: Theme.of(context)
                                    .textTheme
                                    .bodyMedium
                                    ?.copyWith(color: AppColors.primary)),
                          ),
                          SizedBox(height: mq.size.height * 0.06),
                        ],
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
