# VirtualApp compatibility test for IG CREATE

## Status
Isolated prototype only. This branch does not change `main`, the existing IG CREATE WebViews, Phonyva API handling, Firebase behavior, or the production APK.

## Pinned engine
- Upstream: https://github.com/ISEKHON/VirtualApp
- Revision: `b3c634ad7941765df3da84a207aca94b7861afae`
- License declared upstream: Apache-2.0
- Upstream build stack: JDK 17, Android SDK 34, Gradle wrapper 7.5, NDK 21.4.7075529.
- Upstream architecture is a complete virtualization host app plus engine modules, not a drop-in Android View/AAR.

## Test stages
1. Build the upstream host APK from the pinned revision in CI.
2. Install the host APK on a real Android device and import/install Instagram Lite into its virtual app space.
3. Verify launch, sign-in screen, keyboard, network, camera/photo permissions, lifecycle, and a second independent clone/session.
4. Record Android version, ABI, crashes, and logcat.
5. Only after these pass, design an in-process integration spike for IG CREATE.

## Important integration constraint
The upstream project launches cloned apps through its virtual Activity/task machinery. This does not by itself provide a Compose/WebView child view that can be placed inside the existing IG CREATE tab. A separate VirtualApp host screen is only a diagnostic test and does not meet the final in-tab requirement. Do not merge that behavior into production as a substitute.

## Acceptance criteria for eventual IPRN integration
- Instagram Lite is visibly contained inside the IG CREATE tab, not a separate launcher/app screen.
- Multiple instances have independent app data and login sessions.
- Existing IPRN number/OTP functions remain unchanged.
- No new Firebase reads/writes or Cloud Functions.
- Main branch remains untouched until a real-device test and an in-tab proof of concept both pass.
