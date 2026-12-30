---
name: age-range-signals-age-check
description: >-
  Use when adding, changing, testing or debugging an age check in a Flutter app
  with the age_range_signals package, which wraps Google Play Age Signals on
  Android and Apple's Declared Age Range on iOS.
---

# Check a user's age with age_range_signals

The plugin returns the age range the store has for the user, never a birth date. The app decides what to lock.

## Steps

Import only `package:age_range_signals/age_range_signals.dart` and use `AgeRangeSignals.instance`.

1. Call `initialize(ageGates: [13, 16, 18])` with the same gates on both platforms. Use 1 to 3 gates, at least 2 years apart. Prefer 13, 16 and 18, because they match Play's default age bands.
2. Optional: to ask only people a law applies to, call `isEligibleForAgeFeatures()`. If it returns `false`, skip the next steps. The app then has no age from the store. On iOS, `false` is only Apple's answer right now and can change later. If a law applies to the app anyway, keep your own regional check and don't let `false` alone hide the prompt. If the store can't answer, the call throws. Catch that and decide by region yourself ([REGULATORY.md](https://github.com/zigapovhe/age_range_signals/blob/main/REGULATORY.md) lists the laws). Below iOS 26.2 it throws `UnsupportedPlatformException`, but steps 3 and 4 still work on iOS 26.0 and 26.1.
3. Call `requestAgeSignalsAccess()` while the app is in the foreground. On Android, Play's prompt can appear here. On iOS it shows nothing and returns `shared`, and a refusal comes back in step 4 as `declined`.

   | Returns | What to do |
   |---|---|
   | `shared` | Go to step 4 |
   | `notShared` | The user declined or isn't eligible. There's no age to read, but it isn't an error |
   | `verificationRequired` | The user has to verify their age in the Play Store. Explain that and open the Play Store app, which asks them to verify. Google documents no direct link to that screen. When the app resumes, repeat this step, but only if the last answer was `verificationRequired`, because Play's own prompt also pauses and resumes the app |
   | `unknown` | Play sent an answer the plugin doesn't recognize. The age is unknown |

4. Call `checkAgeSignals()` while the app is in the foreground. On iOS, Apple's prompt can appear here. Compare `ageLower` with each minimum age in the app.
   * `ageLower` is `0` for someone under the lowest gate.
   * If `ageLower` is `null`, the age is unknown.
   * Never use `ageUpper == null` to mean adult.

## Status

`verified` and `supervised` compare the user with the highest gate only. The other values say why there's no age, or what a parent decided.

| `status` | Platform | Meaning |
|---|---|---|
| `verified` | Both | The age range starts at or above the highest gate. It doesn't mean an ID was checked |
| `supervised` | Both | The age range starts below the highest gate. It doesn't mean a parent manages the account |
| `declined` | iOS | The user refused to share their age |
| `unknown` | Both | There's no age to check |
| `supervisedApprovalPending` | Android | A parent hasn't approved the app's latest significant change yet. Keep that change locked |
| `supervisedApprovalDenied` | Android | A parent refused the change. Keep what was approved before it |

The two approval values usually come with an age range, but `ageLower` can be `null`. Once a parent approves, `status` goes back to `verified` or `supervised`, and `significantChangeStatus` is `approved`. `declared` is deprecated and never returned.

## Rules

* Catch `AgeSignalsException`. Every exception the plugin throws extends it. The [README](https://github.com/zigapovhe/age_range_signals/blob/main/README.md#exceptions) lists them all. The main ones are:
  * `UnsupportedPlatformException`: the age check needs iOS 26.0 or later. Handle this instead of raising the app's minimum iOS version, which can be as low as 13.0.
  * `MissingEntitlementException`: the iOS setup below isn't finished.
  * `PlayServicesException`: the Play Store is missing or out of date.
  * `NetworkErrorException`: a network or server problem.
* `ageRangeSource` (Android) and `source` (iOS) say how the age was established, not what it is. Don't require `AgeRangeSource.tierC` or `tierD`, because Play only returns them where a law requires age verification.
* Never use Play's age signals for ads, analytics or profiling, and don't share them with third parties. Google's policy forbids it.

## Significant changes

Some laws need a parent's approval, or a notice to adults, when an app makes a significant change.

* Android: the developer reports the change in Play Console. The parent's answer comes back in `status`.
* iOS 26.4 or later: call `getRequiredRegulatoryFeatures()`. If the set contains `AgeRegulatoryFeature.significantAppChangeRequiresAdultNotification`, call `showSignificantUpdateAcknowledgment(updateDescription: '...')`. If it contains `significantAppChangeRequiresParentalConsent`, the app has to ask the parent through Apple's PermissionKit, which this plugin doesn't cover. Below iOS 26.4 both calls throw `UnsupportedPlatformException`. `showSignificantUpdateAcknowledgment()` completes when the user acknowledges the notice, and throws otherwise.

## Setup

* Android: set `minSdk` to 24 or higher. Don't add a Gradle dependency, because the plugin brings in the Play library.
* iOS:
  1. Add `com.apple.developer.declared-age-range` with the value `true` to `ios/Runner/Runner.entitlements`.
  2. If you created that file, point the Runner target's `CODE_SIGN_ENTITLEMENTS` build setting to it.
  3. Tell the developer to enable the Declared Age Range capability on their App ID, in Xcode or the Apple Developer portal. Without it, signing removes the entitlement and the age check fails.

## Example

```dart
import 'package:age_range_signals/age_range_signals.dart';

Future<void> checkAge() async {
  await AgeRangeSignals.instance.initialize(ageGates: [13, 16, 18]);

  try {
    final access = await AgeRangeSignals.instance.requestAgeSignalsAccess();
    if (access == AgeSignalsAccessStatus.verificationRequired) {
      // Android: ask the user to verify their age in the Play Store.
      return;
    }
    if (access != AgeSignalsAccessStatus.shared) {
      // The user isn't sharing their age.
      return;
    }

    final result = await AgeRangeSignals.instance.checkAgeSignals();
    final ageLower = result.ageLower;
    if (ageLower == null) {
      // The age is unknown.
    } else if (ageLower >= 18) {
      // 18 or over.
    } else {
      // Under 18. The range is ageLower to result.ageUpper.
    }
  } on AgeSignalsException {
    // The check failed. The exception's code and message say why.
  }
}
```

## Testing

On Android, use mock data. It only works in debuggable builds. In other builds `initialize()` throws `MockDataNotAllowedException`. To switch to another case, call `initialize()` again.

```dart
await AgeRangeSignals.instance.initialize(
  ageGates: [13, 16, 18],
  useMockData: true,
  mockData: const AgeSignalsMockData(
    status: AgeSignalsStatus.supervised,
    ageLower: 16,
    ageUpper: 17,
  ),
);
```

* `status` is required. Use `unknown` when the case has no age.
* A parent's answer: set `status` to `supervisedApprovalPending` or `supervisedApprovalDenied`.
* The access result: set `accessStatus`, for example to `AgeSignalsAccessStatus.verificationRequired`. The default is `shared`.
* The eligibility result: set `mandatorySharing`. The default is `true`.

Without mock data, Play only answers apps installed from Google Play, or devices whose Google account is a license tester. Other builds get `ApiNotAvailableException`.

iOS ignores mock data. Test on a real device with iOS 26.2 or later and a [Sandbox Apple Account](https://github.com/zigapovhe/age_range_signals/blob/main/README.md#ios-testing).

## Upgrading

[MIGRATION.md](https://github.com/zigapovhe/age_range_signals/blob/main/MIGRATION.md) lists what to change in code written for an older version.
