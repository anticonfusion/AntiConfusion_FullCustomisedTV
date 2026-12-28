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

## Change, test and deploy

Start with a clean working tree on main. Pull with `git pull --ff-only`, make the changes and increment both version fields in `app/build.gradle`. Update the release links in README.md and docs/INSTALL.md. Use the same signing key for every update.

Run these commands from the repository root with the signing variables and Android SDK tools configured as above. On an offline machine add the offline flags described above.

```sh
./gradlew testReleaseUnitTest lintRelease assembleRelease
python3 -m unittest discover -s tests
apk=app/build/outputs/apk/release/app-release.apk
apksigner verify --print-certs "$apk"
adb devices -l
```

Confirm the signer and the TV model. Replace TV_SERIAL with the exact identifier in the device list. Connect using `adb connect HOST:PORT` first if the TV uses network debugging. Keep local addresses out of commits.

```sh
adb -s TV_SERIAL install --user 0 -r "$apk"
adb -s TV_SERIAL shell am start -W -n com.anticonfusion.cinemahome/.MainActivity
adb -s TV_SERIAL shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
```

Check the changed feature, remote navigation and Home from another app. Test USB playback when changing media handling. Use the [recovery guide](INSTALL.md) if Home stops working. A debug build normally has a different signer. Never uninstall the active launcher to work around a signature failure.

## Push and release

Refresh affected screenshots from `app/build/screens/` using synthetic fixtures. Review every staged file, including newly added files. Git ignores only untracked files. If credentials entered history, revoke them and clean the history before publishing.

```sh
git status --short
git add -p
# Use git add with the exact paths of any new source or documentation files.
git diff --cached --check
git diff --cached
git commit -m "Describe the tested change"
git status --short
```

Continue only with a clean tree and the APK built from that exact change. Replace the example tag with the version from app/build.gradle. Confirm the destination with `git remote -v`. The following commands use GitHub CLI and macOS shasum.

```sh
tag=v1.0.0-beta.5
stage=$(mktemp -d)
cp "$apk" "$stage/Cinema-Home.apk"
(cd "$stage" && shasum -a 256 Cinema-Home.apk > Cinema-Home.apk.sha256 && shasum -a 256 -c Cinema-Home.apk.sha256)
git tag -a "$tag" -m "Cinema Home $tag"
git push --atomic origin main "refs/tags/$tag"
gh release create "$tag" --verify-tag --prerelease --generate-notes "$stage/Cinema-Home.apk" "$stage/Cinema-Home.apk.sha256" cinema.py
gh release view "$tag" --json url,assets
```

Compare the uploaded APK digest with the local SHA-256 file. Disable TV debugging when finished. Keep the signing key, password and local device records outside the repository.
