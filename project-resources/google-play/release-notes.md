# What's New
📝 Release notes 

### Release Checklist
- [ ] Update version code and name in `app/build.gradle.kts`.
- [ ] Update `release-notes.md` with release notes.
- [ ] Verify release signing environment variables (`KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, optional `KEY_PASSWORD`).
- [ ] Build release bundle **locally**: `./gradlew clean assembleRelease bundleRelease`.
- [ ] Test release build locally.
- [ ] **Upload AAB to Google Play Console from your local machine** (not from GitHub Actions).

-----------------------------------------------------------------------------

## Release v1.28.1
- 🐞 Fixed a crash when opening **View All Logs** if multiple alert check logs shared the same timestamp.
- 🧹 Removed the stale lint baseline and resolved all lint warnings.
- ✅ Added regression test coverage for logs with identical timestamps.

Full changelog: https://github.com/hossain-khan/android-remote-notify/releases/tag/v1.28.1

## Release v1.28
- 📚 Updated all core dependencies to latest stable releases: Gradle 9.9.4, AGP 9.5.3, Kotlin 2.5.0, Circuit 0.40.0, Metro 1.6.1, Compose BOM 2026.12.00, Firebase BOM 35.3.0, Room 2.8.5, WorkManager 2.12.0, and OkHttp 5.5.1.
- 🎨 Migrated to the latest Material 3 and Compose APIs for bottom sheets, sliders, list items, secure password inputs, and clipboard support.
- 🐞 Fixed a startup crash in Circuit 0.40 navigation saver initialization.
- ⚙️ Updated compile SDK to 37.1 and improved compatibility with Kotlin 2.5, MockK 1.14.13, and Robolectric 4.18.1.
- 🧹 Cleared compiler warnings and verified all primary user flows on a Pixel 10 emulator.

Full changelog: https://github.com/hossain-khan/android-remote-notify/releases/tag/v1.28

## Release v1.27
- 🎨 Refined Material 3 UI/UX across the entire app:
  - **Logs History:** Added tonal card separation, status pill badges, expand/collapse chevrons, quick inline filter chips (`Triggered Only`, `Battery`, `Storage`), and improved filter bottom sheet alignment and touch targets.
  - **Home / Remote Alerts:** Unified card elevation and alignment, clarified storage free space display (`X / Y GB free`), simplified check status copy, added a `View All Logs` tonal button, and added a delete confirmation dialog.
  - **Notification Mediums:** Improved card contrast, neutral unconfigured state styling, safer reset confirmation dialog, and a live duration badge on Check Frequency.
  - **Configure Mediums:** Standardized all configuration forms on `OutlinedTextField` with clear actions, unified Email info/quota callout cards, and added a `Sample Payload` header.
  - **Add / Edit Alert:** Added check mode descriptions, threshold pill badges with slider scale labels, tonal summary cards, and tighter spacing so the battery optimization reminder fits cleanly.
- 🛠️ Developer Portal: Added a **Seed Sample Logs** option to populate diverse test log records across all delivery statuses and notification channels.

Full changelog: https://github.com/hossain-khan/android-remote-notify/releases/tag/v1.27

## Release v1.26
- 🐞 Fixed notification delivery tracking: failed deliveries are no longer recorded as sent, each notification channel retries independently, and check history now shows Sent / Failed / Skipped / Unconfirmed outcomes.
- ⏰ Guaranteed periodic monitoring: the background schedule now self-heals on app start, updates after notifier or interval changes, restores after configuration import, and cancels when no notifier is configured.
- 📈 Fixed the "Last Check Status" card not showing live worker status.
- 🔄 Notification channels list now refreshes immediately after configuring a medium.
- ✉️ Fixed Telegram notifications with newlines and special characters by properly JSON-encoding message payloads.
- 🔐 Release builds now require explicit signing configuration and fail fast instead of silently falling back to the debug keystore.
- ⚒️ CI now uses a Maven Central mirror to avoid transient rate-limit failures.

Full changelog: https://github.com/hossain-khan/android-remote-notify/releases/tag/v1.26

## Release v1.25
- 🆕 Upgraded syntax highlighting library `compose-highlight` to version 0.41.1.
- 🛡️ Excluded Compose UI previews and generated classes from Kover coverage.

Full changelog: https://github.com/hossain-khan/android-remote-notify/releases/tag/v1.25

## Release v1.24
- 🎯 Upgraded app Target SDK to API 37 (Android 17) with verified behavior change compatibility.
- 📚 Updated core library dependencies (Metro 1.3.2, Firebase BOM 34.16.0, Navigation Compose 2.9.8, KSP 2.3.10).
- 🧪 Expanded unit test coverage for WorkManager request builder.
- ⚒️ Upgraded AGP build system to 9.3.0 and devcontainer environment to Platform 37.

Full changelog: https://github.com/hossain-khan/android-remote-notify/releases/tag/v1.24

## Release v1.23
- 🆕 Upgraded syntax highlighting library `compose-highlight` to version 0.32.0.
- ⚡ Optimized GitHub Actions CI workflows using conditional paths-filtering to execute checks only when relevant files change.
- ⚒️ Upgraded GitHub Actions (`setup-android` to `v4` and `upload-artifact` to `v6`) to support Node.js 24 and remove deprecation warnings.
- 🧪 Added comprehensive test coverage for backup/restore configurations, UI components, and core presenters.
- 🐞 Fixed imports layout and ktlint-enforced lexicographical ordering.

Full changelog: https://github.com/hossain-khan/android-remote-notify/releases/tag/v1.23

## Release v1.22
- 🆕 Replaced custom JSON syntax highlighting with a lightweight, feature-rich Compose library (`dev.hossain:compose-highlight`).
- ⚡ Improved cold start times and memory footprint by lazy-loading the syntax highlighting engine only on screens that need it.
- ⚒️ Upgraded Gradle build system to 9.6.1 and compileSdk to 37.
- 📚 Updated all core library dependencies (Circuit 0.34.0, Metro DI 1.3.0, KSP 2.3.9, OkHttp 5.4.0) to their latest stable versions.

## Release v1.21
- 🆕 Added Periodic Status Reports mode to check and report remote device battery and storage health at regular intervals.
- ℹ️ Cleanly formatted status reports across Discord, Telegram, Twilio SMS, and Webhooks with dedicated status headings and icons.
- 📬 Automatically skips Email notifications during periodic checks to avoid daily Mailgun quota limits while recording check logs.
- 📚 Upgraded dependencies: AGP 9.2.0, Metro DI 1.0.0-RC4, KSP 2.3.7, and Compose BOM 2026.04.01.
- 🧪 Expanded unit test coverage and stability improvements.

Full changelog: https://github.com/hossain-khan/android-remote-notify/releases/tag/v1.21

## Release v1.20
- ⚒️ Upgraded Metro DI framework to 1.0.0-RC2 for improved API stability and performance.
- 🎯 Improved stability with latest dependency updates (AGP 9.1.1, Gradle 9.4.1).
- 🐞 Fixed DI multi-binding issue from previous release.

## Release v1.19
- Fix DI multi-binding issue causing app crash on launch for some users.

## Release v1.18
- 📚 Updated library dependencies to latest stable versions.
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Slack, Telegram, Discord, and REST webhooks.

Full changelog: https://github.com/hossain-khan/android-remote-notify/releases/tag/v1.18

## Release v1.17
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Slack, Telegram, Discord, and REST webhooks.
- ♿ Enhanced accessibility support with comprehensive content descriptions for screen readers.
- 🔧 Added keystore signing verification workflow for build integrity.
- 🐞 Fixed Diffuse workflow APK path issue.
- ⚒️ Maintenance - improved CI/CD workflows and documentation.

Full changelog: https://github.com/hossain-khan/android-remote-notify/releases/tag/v1.17


## Release v1.16
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Slack, Telegram, Discord, and REST webhooks.
- 🆕 Added Discord 💬 webhook integration for rich embed notifications with color-coded alerts.
- 🆕 Added Export/Import configuration feature with password-based encryption for secure backup and restore.
- 🆕 Added alert editing capability - modify existing alert thresholds and configurations.
- 🆕 Added GitHub Codespaces dev container support for easier development.
- ⚒️ Updated Metro DI library to version 0.8.0 with @AssistedInject support.
- ⚒️ Improved testing UX with alternating battery/storage test alerts.
- ⚒️ Enhanced Discord notification layout for better readability.
- ⚒️ Updated dependencies to latest stable versions.
- 🐞 Fixed password error display in configuration import dialog.
- 🐞 Fixed storage threshold bug and improved validation.

Full changelog: https://github.com/hossain-khan/android-remote-notify/releases/tag/v1.16


## Release v1.15
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Slack, Telegram, and REST webhooks.
- Added alert check log viewer with filtering to diagnose issues.
- ⚒️ Maintenance - Migrated DI framework from Dagger+Anvil to Metro 🚉

Full changelog: https://github.com/hossain-khan/android-remote-notify/releases/tag/v1.15

## Release v1.14.1
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Slack, Telegram, and REST webhooks.
- Added alert check log viewer with filtering to diagnose issues.
- 🆕 Added Slack 💬 workflow webhook integration for notifications.
- ⚒️ Maintenance - updated libraries.
- 🐞 Fixed notification format.

## Release v1.13
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Slack, Telegram, and REST webhooks.
- Added alert check log viewer with filtering to diagnose issues.
- 🆕 Added Slack 💬 workflow webhook integration for notifications.
- ⚒️ Maintenance - updated libraries.

## Release v1.12.1
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Slack, Telegram, and REST webhooks.
- Added alert check log viewer with filtering to diagnose issues.
- 🆕 Added Slack 💬 workflow webhook integration for notifications.
- 🆕 Added some basic analytics 📊 to track user engagement and app usage.
- 💥 Minor bug fixes and UI/UX improvements.

## Release v1.12
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Slack, Telegram, and REST webhooks.
- Added alert check log viewer with filtering to diagnose issues.
- Minor bug fixes and UI/UX improvements.
- Fixed alert check interval slider not persisting value.
- 🆕 Added Slack 💬 workflow webhook integration for notifications.
- 🆕 Added some basic analytics 📊 to track user engagement and app usage.

## Release v1.11
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Slack, Telegram, and REST webhooks.
- Added alert check log viewer with filtering to diagnose issues.
- Minor bug fixes and UI/UX improvements.
- Fixed alert check interval slider not persisting value.
- 🆕 Added Slack workflow webhook integration for notifications.

## Release v1.10.1
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Telegram, and REST webhooks.
- Added alert check log viewer with filtering to diagnose issues.
- Minor bug fixes and UI/UX improvements.
- Fixed alert check interval slider not persisting value.
- Configured medium now shows preview of config value.
- 💥 Fixed a crash on launch for some users.

## Release v1.10
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Telegram, and REST webhooks.
- Updated notification message formats.
- 🆕 Added alert check log viewer with filtering to diagnose issues.
- 🆕 Minor bug fixes and UI/UX improvements.
- 🆕 Fixed alert check interval slider not persisting value.
- 🆕 Configured medium now shows preview of config value.

## Release v1.9
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Telegram, and REST webhooks.
- Updated notification message formats.
- 🆕 Added alert check log viewer to diagnose issues.
- 🆕 Minor bug fixes and UI/UX improvements.
- 🆕 Fixed alert check interval slider not persisting value.

## Release v1.8
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Telegram, and REST webhooks.
- Updated notification message formats.
- 🆕 Added alert check log viewer to diagnose issues.
- 🆕 Minor bug fixes and UI/UX improvements.

## Release v1.7
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Telegram, and REST webhooks.
- Updated notification message formats.
- Enabled app minification and obfuscation to reduce app size.
- 🆕 Added alert check log viewer to diagnose issues.
- 🆕 Minor bug fixes and UI/UX improvements.

## Release v1.6
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Telegram, and REST webhooks.
- Updated notification message formats.
- Enabled app minification and obfuscation to reduce app size.
- 🆕 Minor bug fixes and ui/ux improvements.

## Release v1.5
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Telegram, and REST webhooks.
- 🆕 Added email ✉️ as a notification medium.
- 🆕 Updated notification message formats.
- 🆕 Enabled app minification and obfuscation to reduce app size.

## Release v1.4
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Email, Twilio SMS, Telegram, and REST webhooks.
- 🆕 Added email ✉️ as a notification medium.

## Release v1.3
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Twilio SMS, Telegram, and REST webhooks.
- 🆕 Added user guide for each service integration.
- 🆕 Fixed alert check conditions and improved alert handling.
- 🆕 Added last alert check status.
- 🆕 Improved first time user experience with guides.

## Release v1.2
- Initial 1.x release of 'Remote Notify'! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Twilio SMS, Telegram, and REST webhooks.
- 🆕 Added user guide for each service integration.
- 🆕 Fixed alert check conditions and improved alert handling.
- 🆕 Added last alert check status

## Release v1.1
- Initial release of *Remote Notify*! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Twilio SMS, Telegram, and REST webhooks.
- Enjoy a seamless experience with Material 3 design, dark/light mode, and reliable periodic checks using WorkManager.
- Manage alerts easily, view detailed stats, and stay in control no matter where your devices are! 🌍📲
- 🆕 Added user guide for each service integration.
- 🆕 Minor bug fixes and ui/ux improvements.


## What's New in Version 1.0
- Initial release of *Remote Notify*! 🎉
- Monitor battery 🔋 and storage 💾 levels of your remote Android devices.
- Set up custom alerts and receive notifications via Twilio SMS, Telegram, and REST webhooks.
- Enjoy a seamless experience with Material 3 design, dark/light mode, and reliable periodic checks using WorkManager.
- Manage alerts easily, view detailed stats, and stay in control no matter where your devices are! 🌍📲
