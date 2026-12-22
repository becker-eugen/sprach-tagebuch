# Sprach-Tagebuch

Ein Tagebuch für Android, in das du einfach hineinsprichst. Die App schreibt mit, und alles bleibt auf deinem Handy: ohne Konto, ohne Werbung, ohne eigene Server.

![Liste mit Stimmungen, Kalender, Eintrag, Diktat mit Sprachwelle und dunkles Aussehen](docs/vorschau.png)

## Funktionen

- Einträge diktieren oder tippen, durchsuchen, bearbeiten und löschen
- Audio-Memos, Bilder und Links
- Stimmung pro Eintrag und Kalenderansicht
- Verschlüsselte Sicherung mit Passwort (AES-256-GCM), Speicherort frei wählbar
- Export als Textdatei oder Teilen mit einer KI-App, zum Beispiel für eine Zusammenfassung
- Hell und dunkel, vier Farbthemen
- Deutsch, Englisch und Russisch, für App und Diktat getrennt einstellbar

## Datenschutz

Einträge, Bilder und Audio-Memos liegen nur im privaten Speicher der App und werden nicht automatisch in die Cloud gesichert. Die App hat keine Internet-Berechtigung.

Zum Diktieren nutzt sie die Spracherkennung des Handys. Fehlt dort das Offline-Sprachpaket, kann diese Gesprochenes an ihren Anbieter senden, meist Google.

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
