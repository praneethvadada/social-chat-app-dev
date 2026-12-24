/// Minimum age in the published Privacy Policy and Terms of Service.
/// Keep in step with AuthService.MINIMUM_AGE on the server.
const int kMinimumAge = 13;

/// True if someone born on [dob] has reached [kMinimumAge] on [today].
bool isOldEnough(DateTime dob, {DateTime? today}) {
  final now = today ?? DateTime.now();
  final birthday = DateTime(dob.year + kMinimumAge, dob.month, dob.day);
  return !birthday.isAfter(DateTime(now.year, now.month, now.day));
}
