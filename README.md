# Muadhin

An Android app for adhaan and iqaamah times in Doha, Qatar: a countdown, full-screen reminders you can snooze, and Home Screen widgets.

**[Download the latest version](https://github.com/ammarabdulaziz/muadhin-releases/releases/latest/download/Muadhin.apk)** (Android 8 or newer). Releases live in [muadhin-releases](https://github.com/ammarabdulaziz/muadhin-releases), and the app updates itself from there.

## Build

Plain Java with no Gradle and no libraries. It needs a JDK and the Android SDK with platform 36 and build tools 36.0.0.

```sh
KEYSTORE_PROPERTIES=/path/to/keystore.properties ./build.sh
```

The properties file holds `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. The script runs the tests, then writes a signed APK to `out/`. An APK signed with your own key can't update the official one, so uninstall that first.

`release.sh` publishes a version and only works for the owner.

## Credits

- Prayer times: [Aladhan](https://aladhan.com/prayer-times-api), Qatar calculation method
- Voices: recordings shared on Wikimedia Commons. "Voice, large mosque" was recorded by ejaz215, freesound.org, CC BY 3.0
- Other tones: Android Open Source Project, Apache License 2.0
- Fonts: Figtree and Sora, SIL Open Font License (texts in `res/raw`)

## License

The code is under the [MIT License](LICENSE). The sounds and fonts keep their own licenses, listed under Credits.
