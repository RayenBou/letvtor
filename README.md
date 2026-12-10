# leTVtor

**English** · [Français](README.fr.md)

An Android TV app to watch French TV channels live and on catch-up, from a single grid driven by the remote.

- **Live:** 26 French DTT channels on one screen, with the current program for each.
- **Catch-up:** france.tv, M6+, TF1+, RMC+ and Arte in one place, with a search that tolerates typos.
- **Lightweight:** about 3 MB, built for modest Android TV boxes (tested on a Xiaomi Mi Box).

> **Unofficial personal project.** leTVtor is not affiliated with any channel or platform (France Télévisions, Arte, M6 / M6+, TF1 / TF1+, RMC / RMC+, Dailymotion, Novo 19). It does not host, rebroadcast or decrypt any content itself: it plays the streams published by the official services, using Android's own player and DRM module. Channels that need an account use **your own credentials**, which stay on the device. Names and logos belong to their owners; logos are loaded from Wikimedia Commons and are not shipped with the code. For personal use in France, in line with each service's terms of use.

## Channels

| Group | Channels | Access |
|---|---|---|
| France TV | France 2, 3, 4, 5, France Info, LCP | free |
| Arte, Novo 19 | Arte, Novo 19 | free |
| Dailymotion | Public Sénat, CNews, CStar, T18, L'Équipe | free |
| M6+ | M6, W9, 6ter, Gulli | M6+ account |
| TF1+ | TF1, TMC, TFX, LCI, TF1 Séries Films | TF1+ account |
| RMC+ | BFM TV, RMC Story, RMC Découverte, RMC Life | RMC+ account |

Streams are geo-restricted by the broadcasters: you need a French internet connection.

---

## Install

You need:

- an **Android TV / Google TV** device running Android 7 or later (Mi Box, Chromecast with Google TV, Nvidia Shield, TV with Android TV built in…);
- the **APK** from the [Releases page](https://github.com/RayenBou/letvtor/releases/latest) (`letvtor-x.y.z.apk`).

The app is not on the Play Store. Pick **one** of the two methods below.

### Method A: from the TV, with the Downloader app (no computer)

1. On the TV, open the **Play Store**, search for **Downloader** (by AFTVnews) and install it.
2. Allow it to install apps: **Settings → Apps → Security & restrictions → Unknown sources**, enable **Downloader**.
   (On Google TV: **Settings → System → About**, click **Android TV OS build** 7 times to unlock developer mode, then **Settings → Apps → Security & restrictions → Unknown sources**.)
3. Open **Downloader**, type the APK address from the Releases page, for example:
   `https://github.com/RayenBou/letvtor/releases/download/v1.4.1/letvtor-1.4.1.apk`
4. When the download ends, choose **Install**, then **Open**.

### Method B: from a computer, with adb

1. **Enable developer mode on the TV:** **Settings → System (or Device Preferences) → About**, click **Build** (or **Android TV OS build**) 7 times.
2. **Enable debugging:** **Settings → System → Developer options**, turn on **USB debugging** (and **Network debugging** if listed).
3. **Find the TV's IP address:** **Settings → Network & Internet →** your network. Write it down, e.g. `192.168.1.20`.
4. **Install adb on your computer:**
   - Windows / macOS / Linux: download the [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools) and unzip it;
   - or: `brew install android-platform-tools` (macOS), `sudo apt install adb` (Debian/Ubuntu).
5. **Connect and install** (in a terminal, from the folder holding the APK):
   ```bash
   adb connect 192.168.1.20:5555
   adb install -r letvtor-1.4.1.apk
   ```
   The first time, the TV asks **"Allow USB debugging?"**: tick **Always allow from this computer** and confirm, then run `adb connect` again.

### First launch

1. Open **leTVtor** from the TV's app list.
2. Free channels play right away. Channels with a padlock need an account: select one, or go to **⚙ Settings → Accounts**, and sign in with your **M6+**, **TF1+** or **RMC+** account.
3. Credentials are kept on the TV only. **Settings → Reset credentials** removes them.

### Update

Download the new APK and install it the same way: settings and accounts are kept. With adb: `adb install -r letvtor-x.y.z.apk`.

---

## Using the app

| Where | Key | Action |
|---|---|---|
| Grid | arrows, OK | pick a channel, watch it |
| Grid | Back | return to the channel playing behind the grid |
| Grid | hold Back 3 s | quit the app |
| Player | left / right, Channel + / − | switch channel |
| Player | down | show the progress bar (left / right to seek on catch-up) |
| Player | OK | show the controls: audio language, subtitles, quality, picture size |
| Player | Back | back to the grid; playback keeps running behind it |
| Error screen | OK | retry |

- **Replay** (top right of the grid): every catch-up catalogue on one page, a search field that tolerates typos, then programs, seasons and episodes.
- **⚙ Settings:** accounts, **Hide news channels**, **Logs** (what happened, useful when something breaks).

## Troubleshooting

| Problem | What to do |
|---|---|
| `adb` shows `unauthorized` | Accept the debugging prompt on the TV, then `adb connect` again. |
| `INSTALL_FAILED_INSUFFICIENT_STORAGE` | Free some space: `adb shell pm trim-caches 1000M`, then install again. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | The installed copy was signed with another key: uninstall it first (accounts will be lost). |
| A channel shows "Impossible de lire…" | Press OK to retry. If it keeps failing, open **Settings → Logs**: broadcasters change their APIs without notice, please [open an issue](https://github.com/RayenBou/letvtor/issues) with the log lines. |
| Padlock on a channel you have an account for | Sign in again from **Settings → Accounts**. |
| No logos on the Replay page | They load from the internet; the service name is shown instead until then. |

---

## Build from source

Requirements: JDK 17 and the Android SDK (platform 35). Point to the SDK in `local.properties`:

```properties
sdk.dir=/path/to/android-sdk
```

```bash
./gradlew :app:assembleRelease                 # APK in app/build/outputs/apk/release/
./build.sh release patch                       # same, and bumps the version (+0.0.1)
TV_DEVICE=192.168.1.20:5555 ./build.sh release none install   # build, install and launch on the TV
./gradlew :app:testDebugUnitTest               # offline tests
./gradlew :app:testDebugUnitTest -Plive=true   # + real calls to the providers' APIs
```

To sign with your own key, copy `keystore.properties.example` to `keystore.properties` and fill it in. Without it, release builds use the standard Android debug key. Always keep the same key: a build signed with a different key cannot be installed over the existing one.

### Developer documentation (French)

| File | Topic |
|---|---|
| [`CLAUDE.md`](CLAUDE.md) | the essentials: commands, code map, rules not to break |
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | structure, model, channel lifecycle, re-login |
| [`docs/PROVIDERS.md`](docs/PROVIDERS.md) | each provider's API: login, live, catch-up, search, pitfalls |
| [`docs/PLAYER.md`](docs/PLAYER.md) | Media3 player, DRM, tunnelled playback, safeguards for Amlogic boxes |
| [`docs/UI.md`](docs/UI.md) | navigation, remote, screens |
| [`docs/DEV.md`](docs/DEV.md) | build, tests, device, emulator |
| [`docs/HISTORIQUE.md`](docs/HISTORIQUE.md) | project history, bugs met, what is verified or not |

## Credits

Integrations were cross-checked against the Kodi add-on [Catch-up TV & More](https://github.com/Catch-up-TV-and-More/plugin.video.catchuptvandmore).

## License

[GPL-3.0](LICENSE)
