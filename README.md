# EasyMedicineTracker

Android-App, um die Einnahme und Anwendung von Medikamenten mit einem Tippen festzuhalten.

- **Startseite** mit allen Medikamenten. Ein Tipp auf den Kreis erfasst eine Einnahme sofort, mit „Rückgängig“. Ist er gefüllt, ist für heute alles erledigt.
- **Widget** mit demselben Kreis für jedes Medikament. Eine Minute lang lässt sich die Einnahme dort zurücknehmen.
- **Medikationsplan** mit festen Zeiten (frei wählbare Uhrzeiten) oder bei Bedarf, z. B. „Morgens und abends: 2 Sprühstöße pro Nasenloch“. Er ist optional: Ohne Plan zeigt die App nur, wann du das Medikament zuletzt genommen hast.
- **Erinnerungen**, solange eine geplante Einnahme nicht erfasst ist.
- **Verlauf** zum Nachsehen, Korrigieren und Löschen.
- **CSV-Backup** in Google Drive, lesbar in Google Tabellen und Excel.

Alle Daten liegen auf dem Gerät. Die App hat keine Internetberechtigung; das Backup läuft über die Android-Dateiauswahl, den Upload übernimmt die Drive-App.

Voraussetzung: Android 17 (API 37).

## Installation über Obtainium

**App hinzufügen** → `https://github.com/blu2b/EasyMedicineTracker`. Für Vorabversionen (z. B. `0.1.0-alpha`) in den App-Einstellungen in Obtainium **Vorabversionen einbeziehen** aktivieren.

## Backup einrichten

1. In der App **Backup › Datei in Google Drive anlegen**.
2. In der Dateiauswahl über das Menü links oben **Drive** wählen und speichern.

Danach überschreibt die App diese Datei nach jeder Änderung. Fotos sind nicht enthalten. **Aus CSV wiederherstellen** ersetzt den Stand in der App durch den aus der Datei.

Die CSV enthält eine Zeile pro Einnahme (neueste oben), darunter Medikamente und Pläne; die Spalte `Art` unterscheidet sie. Die ID-Spalten werden für die Wiederherstellung gebraucht.

## Welche Planzeit zählt?

Der Kreis auf der Startseite, „Medikation jetzt“ und „Anderer Zeitpunkt“ erledigen die nächstgelegene offene Planzeit, höchstens sechs Stunden entfernt. Liegt keine so nah, gilt die Einnahme als zusätzlich.

## Einmalig: Signaturschlüssel anlegen

Das APK muss immer mit demselben Schlüssel signiert sein, sonst lassen sich Updates nicht installieren. **Keystore und Passwörter sicher aufbewahren – ohne sie sind keine Updates mehr möglich.**

Linux/macOS:

```bash
keytool -genkeypair -v -keystore emt-release.jks -alias emt \
  -keyalg RSA -keysize 4096 -validity 36500
base64 -w0 emt-release.jks > keystore.b64   # macOS: base64 -i emt-release.jks -o keystore.b64
```

Windows (Eingabeaufforderung), der zweite Befehl legt den Inhalt für `EMT_KEYSTORE_BASE64` direkt in die Zwischenablage:

```bat
keytool -genkeypair -v -keystore emt-release.jks -alias emt -keyalg RSA -keysize 4096 -validity 36500
powershell -NoProfile -Command "[Convert]::ToBase64String([IO.File]::ReadAllBytes('emt-release.jks')) | Set-Clipboard"
```

Im Repository unter **Settings › Secrets and variables › Actions › New repository secret** anlegen:

| Secret | Inhalt |
|---|---|
| `EMT_KEYSTORE_BASE64` | Inhalt von `keystore.b64` bzw. der Zwischenablage |
| `EMT_KEYSTORE_PASSWORD` | Keystore-Passwort |
| `EMT_KEY_ALIAS` | `emt` |
| `EMT_KEY_PASSWORD` | Schlüssel-Passwort (bei PKCS12 identisch mit dem Keystore-Passwort) |

Danach `keystore.b64` löschen, falls angelegt.

## Neue Version veröffentlichen

In `release/VERSION` die neue Version eintragen, optional einen Text in `release/NOTES.md`, und auf `main` bringen. Der Workflow testet, baut das signierte APK und legt Tag und Release an (Vorabversion, wenn die Version einen Bindestrich enthält). Alternativ auf GitHub ein Release mit neuem Tag `v1.2.3` veröffentlichen.

## Entwicklung

```bash
./gradlew :app:testDebugUnitTest   # Unit-Tests
./gradlew :app:assembleDebug       # Debug-APK (eigene App-ID)
```

Benötigt JDK 21 und Android SDK Platform 37.2.

| Paket | Inhalt |
|---|---|
| `data` | Room-Datenbank, `Repository` (alle Änderungen), Einstellungen, Fotos |
| `logic` | Planzeiten, Erinnerungszeitpunkte, Texte (ohne Android, getestet) |
| `backup` | CSV-Format, Schreiben und Lesen der Backup-Datei |
| `reminder` | Wecker und Mitteilungen |
| `ui` | Jetpack Compose (Material 3) |
| `widget` | Startbildschirm-Widget (Glance) |
