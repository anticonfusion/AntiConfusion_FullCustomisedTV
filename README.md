# Cinema Home

A remote-friendly, offline launcher for Android TV and Google TV. Choose your apps, play movies and browse photos from a USB drive without creating an account.

**[Download the signed beta](https://github.com/anticonfusion/AntiConfusion_FullCustomisedTV/releases/tag/v1.0.0-beta.3)** · [Installation and rollback](docs/INSTALL.md) · [Build and test](docs/BUILD.md) · [Privacy](docs/PRIVACY.md)

![Home with the Amber lake background, clock and five example apps](docs/images/home.png)

## Try it on your TV

1. Download **Cinema-Home.apk** from the release and open it with the TV’s file manager. If the TV has no file manager, use the [computer installer](docs/INSTALL.md).
2. Open **Cinema Home** from Apps. Choose **Go to Home** to skip permissions, or grant only the features you want.
3. Try the remote, Settings and USB playback before choosing **Gear → Launcher settings → Choose default home**. Keep your original launcher enabled. Some TVs only allow Cinema Home to run as an app.

## Make it yours

| From the gear on Home | What you can do |
| --- | --- |
| Show or hide apps | Press OK to change which apps appear. Newly installed TV apps appear automatically. |
| Reorder apps | Pick up a tile with OK, move it with the arrows, and press Back to place it. Press Back again to finish. |
| Choose a background | Select a landscape, import images or shuffle a photo folder on USB or TV storage. |
| App icons | Keep the originals, automatically adapt new and existing app icons to Cinema Dark, or choose a compatible icon pack installed on the TV. |
| Optional permissions | Enable USB media, the current Wi-Fi name or the connected Bluetooth audio name independently. |
| Launcher settings | Adjust the clock, motion and layout. Rows center automatically and fit up to five apps. |
| TV settings | Open the device’s settings. |

![Cinema Home settings with the background row focused](docs/images/settings.png)

## Movies and Memories

Use a removable drive your TV can read. Put these folders at the top level and keep the capitalization.

```text
Movies/
  Family film.mp4
  Documentaries/
Memories/
  Holiday/
    Sunset.HEIC
    Portrait.jpg
    Lake.mp4
Wallpapers/
  Landscape.jpg
```

Press **Down** from the last app row, then choose **Movies** or **Memories**. **Up** on the two-card chooser returns to Home. **Gear → Choose a background → Shuffle a folder** plays a random sequence of photos from a folder you choose every 1, 5, 15 or 30 minutes while Home is visible. Subfolders and videos are excluded. Use the same menu to stop and restore your previous background.

For unindexed DVD video files, see [direct USB playback](docs/INSTALL.md#direct-usb-playback).

**Wallpapers** is optional. Import its pictures through the gear. Copies you import as backgrounds will be visible to everyone on Home.

![The USB library with Movies and Memories](docs/images/library.png)

| On the remote | In a full-screen photo |
| --- | --- |
| Up at normal size | Zoom to 150% |
| Down at normal size | Rotate 90° clockwise |
| Arrows while zoomed | Move by 10% of the viewport, stopping at the edges |
| OK while zoomed | Continue through 200%, 300%, 400% and back to fit |
| Back while zoomed | Fit the same photo and keep its rotation |
| Left or right at normal size | Previous or next photo |
| Back at normal size | Return to the gallery |

Photo filenames stay centered below the preview and full-screen view. Zoom and rotation are temporary. In full-screen video, OK toggles playback and the left and right arrows seek by ten seconds.

## Compatibility

- The APK targets Android TV and Google TV running Android 8.0 or later. The manufacturer must allow sideloading. Home replacement, remote shortcuts, storage access, Wi-Fi names and codecs depend on the firmware.
- Android 10 and later can use an additional HEVC decoding path if the system HEIC reader fails. It displays the primary still image. Unusual image profiles, very large images and unsupported codecs may fail.
- Some Android boxes have no TV app catalogue. Use **Show or hide apps** to add ordinary Android apps that support a remote. The optional installer checks for Android TV features.
- Fire TV Home replacement is outside this beta’s support. Samsung Tizen, LG webOS, Roku OS and VIDAA cannot run this Android APK natively.
- Tested on a Sony BRAVIA running Android TV 12 and in simulated Android 12 and 15 environments at 720p, 1080p and 4K. The screenshots use fictional app fixtures. Other TV models and third-party icon packs still need device testing.

## Offline operation

The APK has no Internet permission, advertising SDK, analytics or update service. Installed apps keep their own permissions and may need a connection. [See data storage and permissions](docs/PRIVACY.md).

## Credits

Cinema Home is an independent adaptation of [CleanYourTV](https://github.com/Gathin23/cleanyourtv) by Gathin. It retains the [MIT license](LICENSE), [Outfit font license](FONT-LICENSE-OFL.txt) and [Fluent Emoji notices](ICONS-LICENSE-FLUENT-EMOJI.txt). Installed apps supply their own icons.
