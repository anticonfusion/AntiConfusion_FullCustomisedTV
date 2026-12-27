# Build Cinema Home

Use a JDK 17 installation, Android SDK platform 34 and Android build tools 36.0.0. Set `JAVA_HOME` and `ANDROID_HOME`. The Gradle wrapper pins Gradle 8.9 and its checksum. Run these commands in the repository root.

```sh
./gradlew testReleaseUnitTest lintRelease assembleDebug
python3 -m unittest discover -s tests
```

On Windows use `gradlew.bat`. A fresh development machine needs the wrapper, Android SDK, Gradle dependencies and Robolectric Android test jars before an offline build. The installed app never downloads dependencies.

For a fully offline test and build, cache Gradle dependencies and put the following instrumented Android jars in one local directory.

- `android-all-instrumented-12-robolectric-7732740-i7.jar`
- `android-all-instrumented-15-robolectric-12650502-i7.jar`

```sh
./gradlew --offline -PandroidTestJars=/absolute/path/to/jars testReleaseUnitTest lintRelease assembleDebug
```

The debug APK is under `app/build/outputs/apk/debug/`. UI tests render example screens under `app/build/screens/`. Test fixtures contain synthetic apps and media. The optional `java tools/Brand.java` command recreates the launcher badge and TV banner using the included font.

## Signed releases

The release task produces an unsigned APK unless both signing variables are provided. Use a dedicated PKCS12 keystore with alias `cinema-home`. Keep the keystore and passwords outside the checkout and make an encrypted backup. To create your own signing identity for an independent fork, run the following once and follow the password prompt.

```sh
keytool -genkeypair -keystore "$HOME/cinema-home.p12" -storetype PKCS12 -alias cinema-home -keyalg RSA -keysize 3072 -validity 15000
```

Set `CINEMA_KEYSTORE` to the absolute keystore path and `CINEMA_PASSWORD` through a local secret manager or secure prompt. The key and store passwords must match. Increment the version code and name in `app/build.gradle` for an update.

```sh
./gradlew --offline assembleRelease
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
aapt dump permissions app/build/outputs/apk/release/app-release.apk
```

Verify that no Internet permission exists. Copy the signed output to a release staging folder as `Cinema-Home.apk`. Generate its SHA-256 file with `shasum -a 256 Cinema-Home.apk > Cinema-Home.apk.sha256`. Attach both and `cinema.py` to the release. Keep generated packages out of the source history.

The original beta signer’s SHA-256 certificate fingerprint is `356f55b1e0998bd5a2bdd563bcf11a2861b5d693d230ebd4e748ab24d9d1bd4f`.
