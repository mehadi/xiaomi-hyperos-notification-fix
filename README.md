<p align="center">
  <img src="docs/logo.svg" width="128" alt="Thaw logo">
</p>

<h1 align="center">Thaw</h1>

<p align="center">
  Your phone sleeps. Your notifications shouldn't.<br>
  <b>Fixes late notifications on Xiaomi phones running a HyperOS China ROM.</b>
</p>

<p align="center">
  <a href="https://github.com/mehadi/xiaomi-hyperos-notification-fix/actions/workflows/build.yml"><img src="https://github.com/mehadi/xiaomi-hyperos-notification-fix/actions/workflows/build.yml/badge.svg" alt="Build status"></a>
  <a href="https://github.com/mehadi/xiaomi-hyperos-notification-fix/releases"><img src="https://img.shields.io/github/v/release/mehadi/xiaomi-hyperos-notification-fix?include_prereleases&label=version&color=FF8A3D" alt="Latest version"></a>
  <img src="https://img.shields.io/badge/root-not_required-0B464A" alt="Root not required">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-0B464A" alt="MIT License"></a>
</p>

<table>
<tr>
<th width="50%">Without Thaw</th>
<th width="50%">With Thaw</th>
</tr>
<tr>
<td valign="top">

- The screen turns off
- HyperOS freezes Google Play services
- The push connection drops
- Messages wait until you wake the phone

</td>
<td valign="top">

- The screen turns off
- Play services is exempt from freezing
- The push connection stays open
- Messages can arrive right away

</td>
</tr>
</table>

<p align="center">
  <img src="docs/screenshots/status.png" width="300" align="top" alt="Thaw showing Protected, the last check, six repairs made, and the three apps it always protects">
  &nbsp;&nbsp;
  <img src="docs/screenshots/permissions.png" width="300" align="top" alt="Thaw's Permissions section, with every required permission allowed"><br>
  <sub>On a Xiaomi 18 Pro. Left: the home screen in 0.1.2-beta. Right: Permissions in 0.1.1-beta.</sub>
</p>

## Quick start

If your phone accepts the APK directly, you don't need a computer or developer mode.

**1. Download** `Thaw-<version>.apk` from the [Releases page](https://github.com/mehadi/xiaomi-hyperos-notification-fix/releases) and open it to install. If your phone refuses, [install it with ADB](#if-the-apk-wont-install) instead.

**2. Open Thaw** and allow everything marked **Required** under **Permissions**. For battery, choose **No restrictions**.

**3. Check the status.** When Thaw says **Protected**, you're done.

If Android warns that the app was built for an older version, tap **OK**.

### If the APK won't install

Some Android versions block apps built for older versions, and [Thaw has to be one](#good-to-know). Installing from a computer gets around that:

1. Install [ADB](https://developer.android.com/tools/releases/platform-tools) on the computer. On macOS, run `brew install android-platform-tools`.
2. On the phone, turn on **Developer options**, then turn on **USB debugging** in it.
3. Connect the phone and run:

   ```bash
   adb install -r --bypass-low-target-sdk-block ~/Downloads/Thaw-*.apk
   ```

4. Carry on from step 2 above. You can turn USB debugging off again.

### Build it yourself

<details>
<summary>Build it yourself on a Mac</summary>

<br>

You don't need Android Studio. The install script also grants most of the permissions for you.

```bash
git clone https://github.com/mehadi/xiaomi-hyperos-notification-fix.git
cd xiaomi-hyperos-notification-fix
scripts/setup.sh
scripts/build.sh
scripts/install.sh
```

Your build has a different signing key from the release, so uninstall one before installing the other.

</details>

<details>
<summary>Build it yourself on Windows</summary>

<br>

1. Install [Git](https://git-scm.com/download/win) and [Android Studio](https://developer.android.com/studio). Open Android Studio once and finish its setup wizard, which installs the Android SDK and ADB.

2. In PowerShell, download the code and build it. The paths below are Android Studio's defaults, so change them if you installed it somewhere else:

   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
   $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
   git clone https://github.com/mehadi/xiaomi-hyperos-notification-fix.git
   cd xiaomi-hyperos-notification-fix
   .\gradlew.bat assembleDebug
   ```

   The first build needs internet access and takes longer, because Gradle downloads what it needs.

3. Turn on USB debugging, connect the phone, then install from the same PowerShell window:

   ```powershell
   & "$env:ANDROID_HOME\platform-tools\adb.exe" install -r --bypass-low-target-sdk-block app\build\outputs\apk\debug\app-debug.apk
   ```

4. Open Thaw and allow everything marked **Required** under **Permissions**.

Your build has a different signing key from the release, so uninstall one before installing the other. The files in `scripts/` are for macOS and Linux and don't run in PowerShell.

</details>

<details>
<summary>Build with Gradle on macOS or Linux</summary>

<br>

You need JDK 17 or later and the Android SDK.

```bash
./gradlew assembleDebug
scripts/install.sh app/build/outputs/apk/debug/app-debug.apk
```

</details>

## Tested devices

| Device | Model | Software | Region | Status |
|---|---|---|---|---|
| **Xiaomi 18 Pro** | `M610BB` (`hongkong`) | HyperOS `OS4.0.33.0.XFRCNXM`, Android 17 | China | Early testing: Thaw running, push connected |

Using something else? Run `scripts/check.sh` and share the output in an [issue](https://github.com/mehadi/xiaomi-hyperos-notification-fix/issues).

## Under the hood

HyperOS has a list of apps its freezer must leave alone, stored in a system setting called `MILLET_NO_RESTRICT_APP`. China ROMs don't keep Play services on it, and they rebuild the list when apps are installed, updated or removed. Adding Play services by hand therefore doesn't last.

Thaw watches that setting and puts Play services back as soon as it goes missing.

```mermaid
sequenceDiagram
    participant H as HyperOS
    participant L as Exemption list
    participant T as Thaw
    H->>L: Rebuilds the list without Play services
    L-->>T: List changed
    T->>L: Adds Play services back
    T->>L: Reads it back to confirm
```

If a repair fails, Thaw retries, and it notifies you if the problem continues.

### What it can access

| | |
|---|---|
| **Internet** | No permission, so it can't send anything anywhere |
| **System settings** | Changes only the exemption list |
| **Startup** | Starts with the phone and keeps a small background service running |
| **Your app list** | Used on the phone to show the app picker |

## Choosing what to protect

| App | Best option |
|---|---|
| Google Play services | Nothing to do, Thaw always protects it |
| WhatsApp, Slack and other messaging apps | **Settings → Battery → No restrictions** |
| Apps without that battery option | **Add an app** in Thaw |

Each protected app can use more battery, so add only the ones you need.

<details>
<summary>Add or remove apps with ADB</summary>

<br>

```bash
adb shell am start -n me.mehadi.hyperosnotificationfix/.ManageActivity --es add com.google.android.gm
```

```bash
adb shell am start -n me.mehadi.hyperosnotificationfix/.ManageActivity --es remove com.google.android.gm
```

</details>

## When something's off

**Start with the app.** **Protected for now** means a permission is still missing. **Action needed** comes with a button to fix the problem.

**Check the push connection.** Dial `*#*#426#*#*`. Google's diagnostics screen should say **Connected**.

**Run the health check** with the phone connected:

```bash
scripts/check.sh
```

It can list freezes from before you installed Thaw, so look at the times.

## Good to know

- **Thaw targets Android API 22 on purpose.** Newer targets aren't allowed to change this setting. That's why some phones on Android 14 or later refuse the APK unless you install it with ADB.
- **You can hide the always-on notification.** In Thaw, open **Permissions → Always-on notification** and turn it off. Thaw keeps working.
- **A HyperOS update could break it**, because the setting is internal to Xiaomi.
- **Some delays are normal.** Android can hold low-urgency messages while the phone is idle.
- **To uninstall,** remove it like any other app.

## Releasing a new version

1. Raise `versionCode` and `versionName` in [version.properties](version.properties).
2. Add a section for the version to [CHANGELOG.md](CHANGELOG.md), then commit and push.
3. Run `scripts/release.sh`. It builds `Thaw-<version>.apk` and publishes it on GitHub.

Keep a private backup of `debug.keystore`. Without it, new versions can't install over old ones.

## Credits and license

Based on [hyperos-cn-notification-fix](https://github.com/waleed46shah/hyperos-cn-notification-fix) by waleed46shah. Released under the [MIT License](LICENSE).

Not affiliated with Xiaomi or Google. Use at your own risk.
