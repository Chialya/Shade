# Shade – aktueller Projektstatus

**Stand:** 09.12.2026  
**Repository:** `Chialya/Shade`  
**Arbeitsbranch:** `claude/source-modernization`  
**Aktueller HEAD vor dieser Dokumentationsaktualisierung:** `80711651b34289c8927c228227c708e3694761fa` (AP19)  
**Stabiler Ausgangspunkt:** `android17-stable-build60`, Commit `89388647c262fa69e6489c2882caa21555d25b12` – unverändert lassen.

## 1. Aktueller Arbeitsstand
- **AP18 – App-Vorschläge entfernt:** Commit `798fcb0`; CI Build #108 erfolgreich. Nutzer hat die APK installiert und gestartet; kurzer Funktionstest ohne sichtbare Fehler.
- **AP19 – Icon-Pack-Unterstützung entfernt:** Commit `8071165`; CI Build #109 erfolgreich, DSK-Signaturprüfung und Artefakt-Upload erfolgreich. Gerätetests stehen noch aus.
- **Aktueller nächster Arbeitsschritt:** Gerätetests zu AP19 (durch den Nutzer): dynamische Uhr-/Kalender-Icons, normale/adaptive Icons und Icon-Form, App-Info-Dialog, Einstellungen, Drawer-Suche/versteckte Apps/Ordner, Übergang Drawer ↔ Homescreen. Ergebnisse noch nicht bestätigt.
- **AP16** (`Outline.setConvexPath`) bleibt offen, ist aber **nicht** der nächste Schritt.

## 2. Toolchain und CI – unverändert
AGP 9.1.1; Gradle 9.3.1; JDK 17; Compile SDK API 37; Build Tools 36.0.0; minSdk/targetSdk 37; Java; Protobuf Gradle Plugin 0.10.1; R8/D8 9.2.14.

Workflow: `.github/workflows/shade-ci.yml`; Task `assembleShadeCustomUIDebug`; Artefakt `Shade-android17-compat-debug`. DSK-Zertifikats-SHA-256: `76bc7f61a977a22de4a1d93231832674ea04a53fb705420305596655ce10808a`.

AGP-Übergangsflags `android.newDsl=false`, `android.builtInKotlin=false` und `android.enableJetifier=true` bleiben vorerst unverändert.

## 3. Technische Befunde / offene Untersuchungen
- **AP15/AP15a:** Die allgemeine Javac-Deprecation-Meldung stammt aus zahlreichen veralteten Android-API-Verwendungen; eine vollständige Bereinigung ist nicht Ziel. AP15a: acht risikoarme API-Austausche (Build 106). Drei explizite iconloaderlib-Deprecations bleiben: `Outline.setConvexPath`, `PackageInfo.versionCode` (zwei Stellen).
- **AP16 offen (nicht nächster Schritt):** `Outline.setConvexPath(Path)` in `iconloaderlib/.../AdaptiveIconCompat.java:188`, `src/com/android/launcher3/graphics/TriangleShape.java:55` und `src/com/android/launcher3/graphics/FastScrollThumbDrawable.java:45`. Alternativen und visuelle Risiken bewerten; Änderung nur nach separater Freigabe und mit Gerätetest.
- **`PackageInfo.versionCode` offen:** `BaseIconCache` und `IconCacheUpdateHandler` (iconloaderlib-Befund aus AP13/AP15). Cache-Schema-/Kompatibilitätsrisiko beachten; keine Änderung ohne separate Freigabe.
- **Manifest/HOME-Prüfung offen:** APK Build 100 zeigte zwei HOME-Aktivitäten (`com.android.launcher3.Launcher` und `amirz.shade.ShadeLauncher`). Ursache und tatsächliche Auswirkung gezielt untersuchen; keine Aktivität vorsorglich entfernen.
- **AGP-Flags offen:** Übergangsflags separat bewerten; nicht im Rahmen anderer Arbeitspakete ändern.
- **Bekannte Reste nach AP18/AP19 (unbenutzt, bewusst nicht entfernt):**
  - Übersetzungsstrings: `needs_usage_access`, `msg_missing_usage_access` (`res_translations_manual`), `all_apps_prediction_tip`, `all_apps_label` (`res_translations`), `app_info_icon_pack`, `app_info_icon_pack_none` (`shade/res_translations`).
  - Vorhersage-Reste im Kerncode: `SystemShortcut.DismissPrediction`, `ENABLE_PREDICTION_DISMISS`, `dismiss_prediction_label`, `CONTAINER_PREDICTION`, `ALL_APPS_PREDICTION_TIPS`, Javadoc-Verweise in `AppLaunchEventsPlugin`; `quickstep/`-Kopien unberührt.
  - Auf Geräten verbleiben gespeicherte Werte (`pref_predictions`, SharedPreferences der alten Icon-Datenbank).

## 4. Weitere Gerätetests
Noch offen:
1. AP1 – Backup-/Restore-Regeln.
2. AP6b – Accessibility-Dienst, Doppeltipp-Sperre und Recents.
3. AP7a – Widgets und Benutzerprofile.
4. AP15a – gezielte Funktionsprüfung runder Icons, dynamischer Uhr-/Kalender-Icons, Widget-Vorschauen und Rasteränderung.
5. AP19 – siehe Abschnitt 1 (nächster Arbeitsschritt).

Bestätigt: AP18 – kurzer Funktionstest ohne sichtbare Fehler (kein vollständiger Testumfang).

## 5. Bereits bestätigte Meilensteine
- Build 60: stabiler Ausgangspunkt, nicht verändern.
- AP8: Back-Navigation vom Nutzer getestet und bestätigt.
- AP9: R8/D8 9.2.14 und min-api 37; Build 94 erfolgreich, Gerät gestartet.
- AP10/AP11: gezielte Gradle-/Protobuf-Bereinigung; Build 100 erfolgreich und vom Nutzer getestet.
- AP13a: sichere Iconloaderlib-API-Anpassungen; Build 104 erfolgreich und vom Nutzer getestet.
- AP14a: SmaliTask-Import modernisiert; Build 105 erfolgreich und vom Nutzer installiert/gestartet.
- AP15a: acht API-Austausche; Build 106 erfolgreich und vom Nutzer installiert/gestartet.
- AP18: App-Vorschläge entfernt; Build 108 erfolgreich, vom Nutzer installiert, gestartet und kurz getestet.
- AP19: Icon-Pack-Unterstützung entfernt; Build 109 erfolgreich (nur CI, DSK-Signatur, Artefakt-Upload); Gerätetests offen.

## 6. Bekannte CI-Warnungen
- Drei AGP-Übergangsflags in `gradle.properties` sind deprecated und bleiben bis zur separaten Bewertung aktiv.
- Allgemeine Javac-Meldung zu deprecated APIs bleibt bestehen; nicht versuchen, alle Legacy-APIs pauschal zu entfernen.
- Explizite iconloaderlib-Deprecations: `Outline.setConvexPath` und `PackageInfo.versionCode` (zweimal).
- GitHub-Actions-Node.js-Warnungen stammen aus der Actions-Umgebung, nicht aus Shade-Quellcode.

## 7. Regeln zur Statuspflege
Nur bestätigte Änderungen eintragen. Veraltete Aussagen ersetzen, keine chronologische Historie anhängen. Status kurz halten; technische Details nur aufnehmen, wenn sie für kommende Entscheidungen oder Tests benötigt werden.
