# Changelog

Each release needs a section here. `scripts/release.sh` uses it as the release notes.

## 0.1.0-beta

First release.

- Keeps Google Play services on HyperOS's freezer exemption list, and repairs the list when HyperOS resets it
- Starts with the phone, retries failed repairs and notifies you if they keep failing
- Shows whether you're protected, which permissions are missing and a report you can copy
- Lets you protect other apps, in Thaw or over ADB
