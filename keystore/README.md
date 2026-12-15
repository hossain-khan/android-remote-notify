## Android Signing Keystore

This directory contains keystores for signing Android builds.

### Debug Keystore

For local development, a debug keystore (`debug.keystore`) is used with standard Android debug credentials:
- Store Password: `android`
- Key Alias: `androiddebugkey`
- Key Password: `android`

See https://developer.android.com/studio/publish/app-signing#debug-mode

### Release Keystore (Production)
Release builds are signed by workflows using securely stored keystore files and credentials.
As soon as a tagged release is created, the release workflow signs the APK using the production keystore and uploads it to GitHub Releases.

Release builds **never silently fall back to the debug keystore**. A release build requires one of:

1. **Environment variables** (CLI local release or CI):
   - `KEYSTORE_FILE` — path to the keystore file
   - `KEYSTORE_PASSWORD` — keystore password
   - `KEY_ALIAS` — key alias
   - `KEY_PASSWORD` (optional) — key password if different from the keystore password
2. **Android Studio's Generate Signed App Bundle or APK wizard**:
   - Android Studio passes the selected keystore via Gradle's `android.injected.signing.*` properties (`store.file`, `store.password`, `key.alias`, `key.password`) rather than shell environment variables, so `app/build.gradle.kts` accepts those properties directly and lets AGP sign the release artifact.

If neither is configured, `assembleRelease` / `bundleRelease` fail with an explanatory error.

For a **non-distributable local or CI snapshot** build that may be signed with the debug keystore, explicitly opt in:

```bash
ALLOW_DEBUG_RELEASE_SIGNING=true ./gradlew assembleRelease
# or
./gradlew assembleRelease -PallowDebugReleaseSigning=true
```

For example:

<img src="../project-resources/static-res/github-release-build-assets-example.png" width="500" alt="GitHub Release Assets with built APK" />

### Workflows

GitHub Actions workflows are available for building releases and testing keystore configuration:

- **[android-release.yml](https://github.com/hossain-khan/android-remote-notify/actions/workflows/android-release.yml)**: Builds release APK and AAB on main branch pushes and GitHub releases
- **[test-keystore-apk-signing.yml](https://github.com/hossain-khan/android-remote-notify/actions/workflows/test-keystore-apk-signing.yml)**: Tests production keystore configuration and validates signing (manual trigger only)

### Setting Up Release Signing (for maintainers)

To set up release signing:

1. Create a release keystore file
2. Convert it to base64: `base64 -i your-release.keystore > keystore-base64.txt`
3. Add the following secrets in GitHub repository settings:
   - `KEYSTORE_BASE64`: Content of `keystore-base64.txt`
   - `KEYSTORE_PASSWORD`: Keystore password
   - `KEY_ALIAS`: Key alias name
   - `KEY_PASSWORD` (optional): Key password if different from keystore password
   - `EMAIL_API_KEY`: API key for email notifications (required for release builds)
