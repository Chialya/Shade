# Shade – Modernisierungsplan (Projektleitung: Claude)

**Zweck:** Gedächtnis für neue Chats. Ziel, aktueller Zustand und offene Punkte. Fortschritt/Historie steht im Git-Log. Rahmenbedingungen siehe `AGENTS_REGELN.md`, Technikwissen siehe `AGENTS_WISSEN.md`, CI/Signatur/Release siehe `AGENTS_CI.md`.
**Seit 10.12.2026** leitet Claude das Projekt (vorher ChatGPT).

## Ziel
Vollständige Modernisierung von Shade auf Android 17 (API 37) und Abschneiden alter Altlasten. Das Repo bleibt jederzeit baubar, Launcher-Funktionen bleiben erhalten.

## Aktueller Zustand (15.12.2026)
- **Modernisierung und Kotlin-Umstellung abgeschlossen** (Build #223, Gerätetest ✓). Keine Java-Dateien mehr. Toolchain: AGP 9.1.1, Gradle 9.3.1, JDK 17, Java-Sprachstufe 17, compile/min/targetSdk 37.
- Paketname `de.dasuku.shade2` (auch Debug, kein Suffix); App-Name „Shade Launcher 2“ / „Shade 2“. Akzentfarbe aus Android-Systemfarben.
- B4 Einstellungen im Material-3-Design abgeschlossen (siehe `AGENTS_WISSEN.md`).
- A7 App-Größe reduziert (installiert 18,26 → 7,34 MB), Gerätetest bestanden (#193).
- F-Droid-Veröffentlichung läuft zentral über `Chialya/FDroid-Repository` (siehe Abschnitt E, Details in `AGENTS_CI.md`). Eigene Veröffentlichung entfernt.
- CI wie Calculator-inator: Build-Workflow nur manuell, separater Commit-Check (baut nichts, erhöht Build-Nummer nicht), Gradle-Caching. Details `AGENTS_CI.md`.
- Offen/bekannt (unverändert, kein Fix geplant ohne D-Freigabe): kurzes Haken beim ersten Durchscrollen der Schublade nach App-Start; Start nach Geräteneustart fühlt sich langsamer an als Shade 2020 (siehe F10).

## Offene Punkte
Status: ☐ offen · ◐ in Arbeit · ☑ erledigt

### A–D (Build-Altlasten, Code-Altlasten, Android-17-Risiken, Doku)
Alle Punkte A1–A7, B1–B4, C1–C3, D1 abgeschlossen (☑). Details und Commits in der Git-Historie bzw. `AGENTS_WISSEN.md`.

### E. F-Droid-Veröffentlichung
- ☑ Eigene F-Droid-Veröffentlichung entfernt (Nutzerentscheid 14.12.2026), läuft zentral über `Chialya/FDroid-Repository`. Details in `AGENTS_CI.md`.
- ☐ Alter `gh-pages`-Branch mit totem F-Droid-Repo soll noch bereinigt werden (Nutzerentscheid 14.12.2026, Löschen über verfügbare Werkzeuge noch nicht möglich).

### K. Kotlin-Umstellung
- ☑ K1–K11 abgeschlossen (Build #223, Gerätetest ✓). Details, Commits und Übersetzungsregeln in `AGENTS_WISSEN.md`.

## Feature-Ideen (nach der Modernisierung)
- F1 Schriftauswahl über Google Fonts (Downloadable Fonts).
- F2 Neues Raster 5×6 zusätzlich zu 6×6/5×5/4×5/4×4; 3×3 entfernen.
- F3 Smartspace: Tippen aufs Datum soll nicht mehr den App-Chooser öffnen.
- F4 Wetter im Smartspace aus Quick Weather statt nur Google (Machbarkeit offen).
- F5 Musikanzeige im Smartspace: Bedingung lockern (aktive Media-Session reicht, nicht nur `hasNotification`).
- F6 Farbe der App-Benachrichtigungspunkte wählbar.
- F7 Absturzprotokoll per Schalter ein-/ausschaltbar.
- F8 Startbildschirm-Gesten einzeln schaltbar.
- F9 Mehr Smartspace-Einstellungen (ergänzt F3–F5).
- F10 Unterbau bereichsweise mit aktuellem AOSP-Launcher3 vergleichen (Seitenanzeige, Icon-Cache, Animationen, Widgets, Drag&Drop); auch Startverzögerung nach Neustart prüfen.
- F11 Beim Start fehlende Berechtigungen erkennen und per Benachrichtigung zur Freigabe-Anleitung führen.
- F12 Eigenständigkeit/Altlasten-Runde nach F10: keine Abhängigkeit mehr von Launcher3-/Ur-Shade-Code, Pakete `com.android.launcher3`/`amirz.shade` → `de.dasuku.shade2`. Lizenzhinweise bleiben.
- F13 Tablet-Ausbau (später).
