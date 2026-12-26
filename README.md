# Wifit3Android

Android starter for a standalone Wifit3 port.

## Current MVP
- Kotlin + Jetpack Compose interface.
- Chaquopy embeds Python 3.11.
- Android USB Host API enumerates attached USB devices and requests user permission.
- GitHub Actions builds Debug and Release APKs.

## Important limitations
The Termux port is not a drop-in standalone Android transport. Its USB path depends on Termux-specific `termux-usb` and libusb changes. This starter does **not** yet run Wifit3 mini-drivers or provide monitor mode. A native Android USB backend compatible with the Python layer is still required.

## Build
Push to GitHub. The workflow in `.github/workflows/android-build.yml` builds both variants and uploads APK artifacts.

## Signing
Release builds are unsigned unless signing secrets are configured:
- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_STORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

Keep the keystore and passwords backed up securely. Without signing, a later APK cannot update an installation signed with another key.

## Python source
The workflow vendors the pinned Wifit3 Termux source into `app/src/main/python/wifit3` during CI. Run `scripts/vendor_wifit3.sh` locally to vendor it before committing a source snapshot.
