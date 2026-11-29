# Airlock

Airlock is a private-first Android app for freelancers reviewing contracts. Paste a short excerpt, redact identifiers on the phone, and review the resulting text before syncing it or asking Gemini for points to discuss.

## Run Android

Open `android/` in Android Studio. Use Android SDK 36 with the Studio JDK or a compatible JDK 17 or newer. The app runs on Android API 26 and up.

From `android/`:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

On Windows, use `.\gradlew.bat` in place of `./gradlew`. Install the debug APK from `android/app/build/outputs/apk/debug/` or use **Run** in Android Studio. The local drafting, pattern redaction, and approval workflow works in a fresh clone. Use **New contract → Use fictional sample** to try it.

## Connect Firebase

1. Create a Firebase project named **Airlock**, register Android package `com.ralvyathaya.airlock`, and save `google-services.json` to `android/app/`. Rebuild after adding it.
2. Enable **Email/Password** in Authentication and create a Cloud Firestore database. Deploy the repository's Firestore rules from the root with `npx firebase-tools deploy --only firestore:rules --project YOUR_PROJECT_ID`.
3. Enable Firebase AI Logic using the **Gemini Developer API** backend. Register the Android app in **App Check** and enable Firestore enforcement after verifying the development device can connect.
4. Run the debug app locally. Register the debug token printed by the Firebase App Check SDK in **App Check → Manage debug tokens**. Keep the token and the configured debug build private. Release builds use Play Integrity and need the corresponding Firebase and Play setup.

Use the same Firebase project and email/password account for the Web client. The [shared Firestore contract](docs/firestore.md) describes the approved snapshot and the owner query.

## Demo and verification

- On a supported Android device, opt into AICore Developer Preview and download Gemini Nano 4 before running the app. When redaction succeeds, the review shows that Gemini Nano checked the excerpt on the device. Pattern detection and manual editing are available while Nano is unavailable. [Android hybrid inference setup](https://firebase.google.com/docs/ai-logic/hybrid/android/get-started)
- Review the fictional sample, adjust placeholders, approve the excerpt, sign in, and tap **Sync approved excerpt**. The confirmation appears after Firestore acknowledges the write. Try syncing offline and reconnecting before retrying. The same approved snapshot and ID are used for the retry.
- In **Analyze approved excerpt**, confirm **Allow and analyze** to permit cloud fallback for that request. Check the SDK's inference source on the phone and on an emulator without Nano. Canceling the dialog leaves the approved excerpt ready for a later decision.
- Sign in with a different account and verify that the first account's synced documents are inaccessible. Reopen a saved local draft after restarting the app to check that the review persists.

Pattern detection covers common email and telephone formats. The Gemini Nano pass proposes exact matches for names. Both can miss identifiers, so read the entire sanitized excerpt before approving it. The app stores original text and placeholder mappings in encrypted local drafts and removes that local draft after Firestore confirms the sync. The separate analysis call receives only the approved excerpt.
