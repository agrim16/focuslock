# FocusLock V7

## What's changed
- First-run setup card now opens a step-by-step guide with a separate explanation page for each setup item.
- Each page has an **Open Settings** action for the relevant Android settings screen.
- Permission completion is detected from Android state when the app returns; tapping Next alone does not grant permissions.
- Restricted Settings page explains the Android 13+ App info > ⋮ > Allow restricted settings path. Android does not expose a reliable direct intent to that exact menu.
- Battery guidance is optional; FocusLock no longer requests the direct battery-optimisation exemption permission.
- Fixed strict-session app-mode controls so Whole app / Only [feature] cannot be changed during a strict session.
- App version name is now 1.5.

## Build
Push this project to the `main` branch or manually run **Actions > Build APK > Run workflow**.
The workflow publishes `FocusLock.apk` to the GitHub release tagged `latest`.

Keep the same signing keystore secrets as your previous release:
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
If you build with a different signing key, Android will not install it as an update over the old app.

`FB_URL` remains an optional repository secret for the existing group feature.
