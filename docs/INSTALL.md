# Installation and recovery

The [beta release](https://github.com/anticonfusion/AntiConfusion_FullCustomisedTV/releases/tag/v1.0.0-beta.3) includes the signed APK, its SHA-256 checksum, and an optional Python installer. No account or Internet connection is required on the TV.

![First start on a simulated Android TV](images/setup.png)

## Install with a USB drive

1. Put `Cinema-Home.apk` on a USB drive and open it using a file manager on the TV.
2. If the TV prompts, allow installs from that file manager for this installation. Turn that permission back off afterward.
3. Open Cinema Home from Apps and test it with your remote. If your TV offers a launcher choice, use **Just once** during testing.
4. To use Cinema Home as your launcher, open **Gear → Launcher settings → Choose default home** and select Cinema Home. Keep the factory launcher enabled. Test the Home button from another app.

## Open USB media

Create folders named `Movies` and `Memories` at the top level of the USB drive. Put films in Movies and photo or video albums in Memories. Connect the drive, allow photo and video access under **Gear → Optional permissions**, then press **Down** from the last row of apps. Choose **Movies** or **Memories** and press **OK**. Press **Up** on the chooser to return to Home. See the [remote controls](../README.md) for zoom, rotation, panning and playback.

## Install from a computer

This method works with Python 3.9+ and Android SDK Platform Tools on macOS, Linux or Windows. Use `py -3` in place of `python3` on Windows if needed. Download these three files from the same release into one folder.

- `cinema.py`
- `Cinema-Home.apk`
- `Cinema-Home.apk.sha256`

Enable debugging temporarily, connect your TV using its supported USB or wireless debugging method, and approve the computer on the TV. Open a terminal in the download folder.

```sh
adb devices
python3 cinema.py check
python3 cinema.py install
```

If several devices are connected, add `--serial DEVICE_ID` to **each** Python command. Use the exact identifier in `adb devices`. The installer checks the device type and SDK, compares the local APK with its checksum, remembers the current Home component when available, installs for the current user and opens Cinema Home. It never disables another launcher or grants privileged permissions.

To open the optional system chooser after testing, run `python3 cinema.py choose-home`. Disable debugging and revoke temporary authorizations when finished. You can use the app offline.

## Return to the previous launcher

Open **Gear → Launcher settings → Choose default home** and select your old launcher. If you used the installer, you can also reconnect the same computer and TV profile and run the following.

```sh
python3 cinema.py restore
```

This restores the previous Home choice when Android permits it. If the saved component is unavailable, the installer tries the system chooser. It leaves Cinema Home and its settings installed. On restricted firmware use the manufacturer’s Settings menu. Confirm the original Home works before removing Cinema Home through the TV’s Apps settings.

## Updates and troubleshooting

- **Update** by installing a newer signed APK over the existing one. A separately built APK signed with another key cannot update the release. Avoid uninstalling until you have restored the previous Home and accounted for local settings.
- **Missing drive** — Check the TV can read the drive, check folder capitalization, and grant access to the relevant media types. Selected-photo access may expose only part of a collection.
- **Blank picture or silent video** — Try a smaller JPEG or an H.264/AAC MP4 to distinguish file support from storage access. HEIC previews can take a few seconds. The library indexes up to 2,000 movies and examines up to 20,000 entries per scan.
- **Shuffle a folder** — Go to **Gear → Choose a background → Shuffle a folder**. Select a USB drive or TV storage, browse to your photos, select **Use this folder**, then choose a time interval. Back goes up a level. Directly contained photos appear in random order without copying them. If the drive is disconnected, the launcher falls back to its background at the next change and retries. Select **Stop shuffling** in the same menu to restore your previous background.
- **Empty DVD folder** — Some TVs classify DVD VOB files as generic data, so Android may hide them from media apps. IFO files contain navigation information. See [direct USB playback](#direct-usb-playback).
- **No wallpaper picker** — Put JPEG, PNG or WebP files of at most 10 MiB each in `Wallpapers/` on USB. Open **Gear → Choose a background → Import from USB**. The local picker accepts files up to 24 MiB. Up to 100 imported backgrounds are listed.
- **Missing Wi-Fi or audio name** — Check optional permissions. Some firmware hides the Wi-Fi name when location services are off. Bluetooth labels refer to audio devices.
- **Home button opens the stock screen** — Use Cinema Home as an ordinary app if the firmware does not expose a Home chooser. Avoid disabling stock TV packages.

## Direct USB playback

Try regular media access first. Some Android TVs hide .VOB videos that they classify as generic files. On Android 11 and later, **Gear → Optional permissions → DVD videos · All files access** explains how to enable or revoke direct access. This is a broad Android permission allowing the app to read and write shared storage. Use it only when necessary. The player opens the originals read-only without renaming, converting or copying them.

If the TV has no settings screen for this permission, an owner with an authorized ADB connection can explicitly enable it for Cinema Home. Replace TV_SERIAL with the intended device from `adb devices`.

```sh
adb -s TV_SERIAL shell cmd appops set --uid com.anticonfusion.cinemahome MANAGE_EXTERNAL_STORAGE allow
```

To revoke access and restore the system default, run

```sh
adb -s TV_SERIAL shell cmd appops set --uid com.anticonfusion.cinemahome MANAGE_EXTERNAL_STORAGE default
```

Reopen Movies or Memories after changing access. Each readable .VOB appears as a separate clip. Playback depends on the TV's codecs. DVD menus, IFO navigation and encrypted discs are unsupported.

## App icons

Go to **Gear → App icons**. Select **Cinema Dark · Automatic** to style existing and future apps. It uses an Android monochrome layer when available and adapts older icons to the dark tiles. Some detailed icons retain grayscale artwork. **Original app icons** restores the defaults.

Installed packs that advertise a supported Android launcher theme and supply an `appfilter.xml` in resources or assets appear automatically in this menu. Cinema Home looks for the exact activity first, then the app package. Unmatched apps keep their own icons. Reopen this menu after installing a pack. These preferences only affect Cinema Home.
