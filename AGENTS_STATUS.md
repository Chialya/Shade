# Shade – Status

Ziel, aktueller Zustand, offene Punkte. Historie im Git-Log.

## Ziel
Vollständige Modernisierung von Shade auf Android 17 (API 37) und Abschneiden alter Altlasten. Das Repo bleibt jederzeit baubar, Launcher-Funktionen bleiben erhalten.

## Aktueller Zustand
- **Modernisierung und Kotlin-Umstellung abgeschlossen** (Gerätetest ✓). Keine Java-Dateien mehr. Toolchain: AGP 9.1.1, Gradle 9.3.1, JDK 17, Java-Sprachstufe 17, compile/min/targetSdk 37.
- Paketname `de.dasuku.shade2` (auch Debug, kein Suffix); App-Name „Shade Launcher 2“ / „Shade 2“. Akzentfarbe aus Android-Systemfarben.
- Einstellungen im Material-3-Design; Auswahllisten (Form, Schrift, Gitter) und Wartefenster als Material-3-Fenster (noch nicht gebaut). Offen: alte Fenster im Launcher selbst (verwaiste Symbole, Widget-Größe), da dort kein Material-Thema aktiv.
- App-Größe reduziert (installiert 18,26 → 7,34 MB).
- F-Droid-Veröffentlichung läuft zentral über `Chialya/FDroid-Repository` (Details `AGENTS_CI.md`).
- CI wie Calculator-inator: Build-Workflow nur manuell, separater Commit-Check (baut nichts, erhöht Build-Nummer nicht), Gradle-Caching. Details `AGENTS_CI.md`.
- Offen (F10, nur nach D-Freigabe): zuckende Seitenanzeige / Haken beim ersten Scrollen; langsamer Start nach Geräteneustart.
- Baseline-Profil (`src/main/baseline-prof.txt`, handgeschrieben, ungemessen) + profileinstaller gegen langsamen Kaltstart; Wirkung nach Gerätetest bewerten.

- README: Deutsch (`README.md`) als Standard, Englisch (`README.en.md`); Titel als normale Überschrift mit App-Logo davor (kein gestalteter Schriftzug, D). F-Droid-Texte Deutsch und Englisch in `fastlane/`.

## Offene Punkte
- Alter `gh-pages`-Branch mit totem F-Droid-Repo soll bereinigt werden (Nutzerentscheid 14.12.2026, Löschen über verfügbare Werkzeuge noch nicht möglich).

## Feature-Ideen (nach der Modernisierung)
- F1 Schriftauswahl über Google Fonts (Downloadable Fonts).
- App-Namen (Einstellungen › Stil): Schalter „zweizeilig in der Schublade“ (Standard aus) und „auf dem Startbildschirm anzeigen“ (Standard an); Änderung löst Neustart des Launchers aus (`ShadeLauncher.labelState`) – im Code, wartet auf Build/Test.
- F2 Raster: 3×3, 4×4, 4×5, 5×5, 5×6, 6×6, 6×7 (Spalten × Zeilen), Auswahl nur mit Zahlen („4 mal 5“); 5×6/6×7 im Code, wartet auf Build/Test.
- F3 Smartspace: Tippen aufs Datum soll nicht mehr den App-Chooser öffnen.
- F4 Wetter im Smartspace aus Quick Weather statt nur Google (Machbarkeit offen).
- F5 Musikanzeige im Smartspace: Bedingung lockern (aktive Media-Session reicht, nicht nur `hasNotification`).
- F6 Farbe der App-Benachrichtigungspunkte: Einstellungen › Stil, Auswahlliste (Automatisch = Icon-Farbe, Standard; Schwarz, Grau #888888, Weiß, Rot, Gelb, Grün, Cyan, Blau, Magenta) – im Code, wartet auf Build/Test. Gesten-Schalter (Doppeltippen, Wischen runter, Wischen+Halten; Standard an) auf der Gesten-Infoseite – im Code, wartet auf Build/Test.
- F7 Absturzprotokoll per Schalter ein-/ausschaltbar.
- F8 Startbildschirm-Gesten einzeln schaltbar.
- F9 Mehr Smartspace-Einstellungen (ergänzt F3–F5).
- F10 Google-Techniken gezielt übernehmen (AOSP-Vergleich 18.12.2026, Reihenfolge D): (2) App-Schublade vorab vorbereiten: im Code (`AllAppsContainerView.prefillIconPool`, Icon-Zeilen im Leerlauf in den Zwischenspeicher der Haupt-Liste), wartet auf Build/Test; (1) Widget-Anmeldung `startListening`/`stopListening` läuft auf Hilfs-Thread (`LauncherAppWidgetHost.kt`, danach Neuaufbau zurückgestellter Widgets), im Code, wartet auf Build/Test; Smartspace 1027 unberührt; (4) Live-Vorschau in der Widget-Liste: im Code (`WidgetCell.ensurePreview`, `getWidgetPreview` im Hintergrund, Bild einmal gerendert, Fallback festes Vorschaubild), wartet auf Build/Test; (5) Hintergrund-Unschärfe: Android erlaubt Apps das Lesen des Hintergrundbilds nicht (getDrawable → SecurityException, nur READ_WALLPAPER_INTERNAL/MANAGE_EXTERNAL_STORAGE). Lösung seit Build 254: Einstellungen › Stil › Hintergrundbild, Bild per Dateiauswahl, Shade rechnet einmal unscharf (Regler 0–100 %, 10er-Schritte) und setzt es als System-Hintergrund (`WallpaperBlur.kt`); Original privat in filesDir; fremder Bildwechsel per `getWallpaperId` erkannt (Regler aus). Wartet auf Gerätetest; (6) Archivierte Apps: Android liefert ein eigenes Wolken-Symbol im Icon (D reicht das, kein eigenes Badge); nicht-adaptive Archiv-Icons werden in `LauncherActivityCachingLogic` randlos gefüllt, im Code, wartet auf Build/Test. Themen-Icons: nein (D). Umsetzung nur nach D-Freigabe, pro Punkt frischer Thread.
- F11 Beim Start fehlende Berechtigungen erkennen und per Benachrichtigung zur Freigabe-Anleitung führen.
- F12 Eigenständigkeit/Altlasten-Runde nach F10: keine Abhängigkeit mehr von Launcher3-/Ur-Shade-Code, Pakete `com.android.launcher3`/`amirz.shade` → `de.dasuku.shade2`. Lizenzhinweise bleiben.
- F13 Tablet-Ausbau (später).
