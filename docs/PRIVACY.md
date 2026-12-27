# Privacy and permissions

Cinema Home works without an account or Internet access. The manifest omits `android.permission.INTERNET` and disables Android app backup. Opening another app hands control to that app.

- **Photos and videos** allow the USB library to read media. Android 8–12 use the older storage permission. Android 13 and later split images and videos. The library reads originals without editing them.
- **All files access** is optional on Android 11 and later. This system permission allows both reading and writing shared storage, including removable drives. Cinema Home opens local videos read-only, including unindexed DVD clips. Disable this permission when it is unnecessary. See [direct USB playback](INSTALL.md#direct-usb-playback).
- **App icons** use installed app artwork and compatible icon-pack resources. The launcher reads local component-to-drawable mappings without launching the pack, downloading artwork or modifying other apps. The chosen style is stored in launcher preferences.
- **Network state and Wi-Fi** supply status labels. Some Android versions require location permission to show the current network name. Cinema Home does not query GPS coordinates.
- **Nearby devices** can show connected Bluetooth audio equipment. Unsupported hardware and denied permissions can leave labels blank.
- **Imported wallpapers** are scaled and saved as local JPEG copies under the app’s files. Remove imported copies in the background menu. **Shuffle a folder** stores the selected folder path and interval locally, reads photos directly and skips subfolders and videos. Stopping shuffle clears the saved path and interval. Home backgrounds are visible to anyone using the TV.
- **History and preferences** stay on the device. They include app order, hidden shortcuts, viewing positions and selected settings. Clearing application data also removes these choices.
- **Memories** requests Android screen protection and keeps its own thumbnail cache in RAM. Anyone with the remote can open the library. Android may maintain a separate system media index.
- **Optional upstream services** include accessibility shortcuts, a notification-listener component and protected settings integration. Normal operation and the supplied installer do not enable these services or grant secure-settings access. The manifest retains the protected permission for optional integrations.
- **Computer installer** stores the previous Home component under `~/.cinema-home/`, keyed to a digest of the device and profile. It uses the local ADB connection only.

If reporting problems, share the Android version, TV model and reproduction steps. Remove personal photos, network names, filenames, device identifiers and debugging credentials from reports.
