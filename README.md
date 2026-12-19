# AR ZONE Android App

An Android WebView app for https://www.arzone.shop.

## Build APK
Pushes to `main` trigger the GitHub Actions workflow at `.github/workflows/build-apk.yml`.
Open **Actions → Build AR ZONE APK** and download the `AR-ZONE-debug-APK` artifact after the run completes.

## Local build
Open this project in Android Studio, let Gradle sync, then run the `app` configuration or use:
```bash
gradle assembleDebug
```

Package: `shop.arzone.app`
App name: `AR ZONE`
