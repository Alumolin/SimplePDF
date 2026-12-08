# SimplePDF

**English** · [Русский](README.ru.md)

SimplePDF (Простой PDF) is a small, offline PDF reader for **Android 6.0 and later**. It uses Android's built-in `PdfRenderer`, shows no ads, and requests neither internet access nor broad storage access. The app interface is in Russian.

## Download and install

1. Download [`SimplePDF-1.1.apk`](https://github.com/Alumolin/SimplePDF/raw/refs/heads/main/downloads/SimplePDF-1.1.apk) from this repository.
2. Open the APK on your Android device and confirm the installation. If prompted, allow installs from the browser or file manager you used. You can turn that permission off afterward.
3. Launch **Простой PDF** and tap **Открыть PDF** (Open PDF). You can also open a PDF through **Open with** in your file manager.

If version 1.0 is installed, uninstall it before installing 1.1. This APK uses a new signing certificate.

## Share a PDF snapshot

Zoom in on a drawing, pan to the area you want, and tap **Поделиться снимком** (Share snapshot). Android opens the share sheet with a PNG of the visible PDF area.

![Illustrated demo of sharing a PDF snapshot](docs/share-snapshot.gif)

## Reading

- Use the arrows or swipe horizontally to turn pages. When zoomed in, swipe to pan.
- Pinch or double-tap to zoom.
- The interface follows your device's light or dark theme. PDF page colors stay unchanged.
- Password-protected PDFs are not supported.

## Build from source

Open this repository in Android Studio with JDK 17 and Android SDK 35. Sync Gradle, then build an APK. For the command line, use Gradle 8.9:

```sh
gradle :app:assembleDebug
```

The result is `app/build/outputs/apk/debug/app-debug.apk`.
