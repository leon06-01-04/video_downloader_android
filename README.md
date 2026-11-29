# YT Downloader (Android)

Kleine Android-App zum Herunterladen von YouTube-Videos (MP4) oder nur Audio (MP3 / M4A / Opus).
Basis: [yt-dlp](https://github.com/yt-dlp/yt-dlp) über die Bibliothek
[youtubedl-android](https://github.com/JunkFood02/youtubedl-android) (bringt Python und ffmpeg mit).
Android 10 oder neuer.

## APK bauen

### Weg A: GitHub (kein Android Studio nötig)

1. Auf GitHub ein neues (am besten **privates**) Repository anlegen und den Inhalt dieses Ordners
   hochladen (`git init`, `git add .`, `git commit`, `git push`; der Ordner `.github` muss mit).
2. Im Repository: **Actions → Build APK → Run workflow**.
3. Nach ein paar Minuten unter **Artifacts** `YT-Downloader-debug-apk` herunterladen, entpacken
   und die `app-debug.apk` aufs Handy kopieren.
4. Installieren (Android fragt einmalig nach „Installation aus unbekannten Quellen“ für den Browser
   bzw. Dateimanager).

### Weg B: Android Studio

1. Ordner in Android Studio öffnen und synchronisieren lassen.
2. **Wichtig für YouTube:** Die JavaScript-Laufzeit (`libqjs.so`) wird vom GitHub-Workflow gebaut.
   Lade dort das Artifact `libqjs-jniLibs` herunter und kopiere den Inhalt nach
   `app/src/main/jniLibs/`. Ohne diese Datei meldet die App im Protokoll einen Hinweis und
   YouTube-Downloads schlagen meist fehl.
3. **Build → Build APK(s)**.

## Benutzung

- Link einfügen **oder** in der YouTube-App auf *Teilen → YT Downloader* tippen.
- Video (Qualität wählbar) oder Nur Audio (Format wählbar), dann *Herunterladen*.
- Die Dateien landen in **Downloads/YT-Downloader** (sichtbar in jeder Dateien-App).
- Der Download läuft als Vordergrund-Dienst weiter, wenn die App im Hintergrund ist
  (Benachrichtigung mit Abbrechen-Knopf).
- *yt-dlp aktualisieren* holt die neueste yt-dlp-Version. Die App prüft das auch einmal pro Start.
  Wenn YouTube mal nicht mehr geht, ist das meist der erste Schritt.

## Gut zu wissen

- „Beste“ bevorzugt H.264/AAC (läuft auf jedem Handy), das sind meist bis zu 1080p. 4K-Material
  (VP9/AV1) wird damit nicht geladen.
- Die App enthält nur die 64-Bit-ARM-Version (praktisch alle Handys seit ca. 2018). Für ältere
  32-Bit-Handys oder den Emulator ABI in `app/build.gradle.kts` (`abiFilters`) **und** in
  `.github/workflows/build-apk.yml` (`ABIS`) ergänzen (`armeabi-v7a`, `x86_64`).
- Für den Google Play Store ist die App nicht geeignet (Play verbietet YouTube-Downloader);
  sie ist für die private Installation per APK gedacht. Lade nur Inhalte herunter, die du
  herunterladen darfst; die YouTube-Nutzungsbedingungen erlauben es sonst nicht.
