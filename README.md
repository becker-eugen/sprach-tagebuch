# Sprach-Tagebuch

Ein Tagebuch für Android, in das du einfach hineinsprichst. Die App schreibt mit, und alles bleibt auf deinem Handy: ohne Konto, ohne Werbung, ohne eigene Server.

![Startbildschirm, Eintrag, Diktat mit Sprachwelle, Kalender und Einstellungen](docs/vorschau.png)

**[Gebrauchsanweisung](docs/Gebrauchsanweisung.md)** (auch als [PDF](docs/Gebrauchsanweisung.pdf)) · **[App herunterladen](https://github.com/becker-eugen/sprach-tagebuch/releases/latest)**

## Funktionen

- Einträge diktieren oder tippen, durchsuchen, bearbeiten und löschen
- Audio-Memos, Fotos aus Kamera oder Galerie, Videos und Links
- Stimmung pro Eintrag, Kalenderansicht und Stimmungsübersicht pro Monat
- Standort pro Eintrag, nur auf Knopfdruck, mit Ortsname und Karte
- Schlagwörter zum Filtern und Rückblick auf Einträge vom selben Tag
- App-Sperre mit Fingerabdruck, Gesicht oder PIN
- Tägliche Erinnerung und Widget, das sofort ein Diktat startet
- Verschlüsselte Sicherung mit Passwort (AES-256-GCM), Speicherort frei wählbar
- Export als Textdatei oder Teilen mit einer KI-App, zum Beispiel für eine Zusammenfassung, auf Wunsch mit Bildern und Videos
- Tagebuch als PDF mit Bildern, für einen Monat oder ein Jahr
- Hell und dunkel, vier Farbthemen
- App auf Deutsch, Englisch und Russisch; Diktiersprachen frei wählbar, zum Beispiel Französisch

## Datenschutz

Einträge, Bilder, Videos und Audio-Memos liegen nur im privaten Speicher der App, verlassen ihn nur beim Teilen, Exportieren oder Sichern und werden nicht automatisch in die Cloud gesichert. Die App hat keine Internet-Berechtigung.

Zum Diktieren nutzt sie die Spracherkennung des Handys. Fehlt dort das Offline-Sprachpaket, kann diese Gesprochenes an ihren Anbieter senden, meist Google. Fügt man einen Standort hinzu, liefert der Kartendienst des Handys den Ortsnamen und bekommt dafür die Koordinaten.

## Selbst bauen

Voraussetzungen: ein aktuelles Android Studio und ein Gerät ab Android 8.0 (API 26).

1. Projekt klonen und in Android Studio öffnen.
2. Warten, bis Gradle fertig ist, Gerät auswählen und auf „Run“ klicken.

Auf der Kommandozeile:

```
./gradlew assembleDebug        # App bauen
./gradlew testDebugUnitTest    # Tests ausführen
```

## Technik

Kotlin, Jetpack Compose, Room und die Spracherkennung von Android. Die Tests laufen mit Robolectric, also ohne Handy oder Emulator.

Entstanden mit Unterstützung von Claude.

## Lizenz

[MIT](LICENSE): Du darfst den Code frei verwenden, ändern und weitergeben, solange der Lizenztext dabeibleibt.
