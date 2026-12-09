# Shade – aktueller Projektstatus

**Stand:** 09.12.2026  
**Repository:** `Chialya/Shade`  
**Arbeitsbranch:** `claude/source-modernization`  
**Aktueller Code-HEAD:** `377a3f2c2235d667fc7cd6fc2a66ae302ca098b8` (Build #113; diese Datei ist eine reine Statusaktualisierung)  
**Stabiler Ausgangspunkt:** `android17-stable-build60`, Commit `89388647c262fa69e6489c2882caa21555d25b12` – unverändert lassen.

## 1. Aktueller Arbeitsstand
- **AP18 – App-Vorschläge entfernt:** Commit `798fcb0`; CI Build #108 erfolgreich. Nutzer hat die APK installiert und gestartet; kurzer Funktionstest ohne sichtbare Fehler.
- **AP19 – Icon-Pack-Unterstützung entfernt:** Commit `8071165`; CI Build #109 erfolgreich. Die anschließenden Builds #110–#113 beheben den separaten HOME-Startfehler und entfernen Feed-/Dock-Suchfunktionen. Der Nutzer hat Build #110 als Standard-Launcher sowie Builds #112 und #113 auf dem Gerät getestet und den Betrieb bestätigt. Build #113 ist der aktuelle bestätigte Gerätestand.
- **HOME-Fix – Standard-Launcher-Absturz:** Commit `9802ca4`; CI Build #110 erfolgreich (DSK-Signatur, Artefakt-Upload). Ursache: Das debug/release-Build-Type-Manifest (`AndroidManifest.xml`) brachte `com.android.launcher3.Launcher` als zweite HOME-Aktivität ein; das `tools:node="remove"` im Flavor-Manifest greift wegen niedrigerer Merge-Priorität nicht (seit AGP-4.2-Umstieg, `06558944b`). Als Standard-Launcher startete Android diese Basisklasse ohne `ShadeStyle.override` → Absturz in `onCreate` (unaufgelöstes `?shadeColorAccent`). Korrektur: Variantenmanifest `shade/AndroidManifest-variant.xml` für `shadeCustomUIDebug`/`shadeCustomUIRelease` (Eintrag in `shade/shade.gradle`); AOSP/l3go unverändert. Nutzerprüfung: Shade wurde mit Build #110 erfolgreich als Standard-Launcher gestartet. Die Release-Variante wurde nicht separat gebaut.
- **Feed-Funktion entfernt:** Commit `452f7a2`; CI Build #112 erfolgreich (DSK-Signatur, Artefakt-Upload). Entfernt: LauncherClient/Overlay (`shade/smali`, `ShadeLauncherOverlay`, `amirz/aidlbridge`, `shade/aidl`), Feed-Einstellung, `FeedProviderPrefSetter`, Feed-/Minus-One-Preferences samt Neustart-Auslöser, Overlay-Farb- und Device-Profile-Listener in `ShadeLauncherCallbacks`, `WINDOW_OVERLAY`-Query. Ersetzt den Feed-Vergleich-Fix (Build #111). Nutzer hat Build #112 installiert/getestet und den Betrieb bestätigt. Reste: übersetzte Strings `feed_provider`; Smali-Build-Pipeline (`shade/smali.gradle`, `buildSrc`) läuft jetzt ohne Eingaben; auf Geräten bleiben `pref_feed_provider`/`pref_enable_minus_one` gespeichert.
- **Dock-Websuche/Home-Tasten-Suche entfernt:** Commit `377a3f2`; CI Build #113 erfolgreich (DSK-Signatur, Artefakt-Upload). Entfernt: `DockSearch`, `DockSearchPrefSetter`, `AllAppsQsb.HotseatQsbFragment`, `search_wrapper_view` samt Mess-/Sichtbarkeitslogik, Einstellung `pref_dock_search`, Neustart-Auslöser, `ReloadingListPreference`/`OnResumePreferenceCallback`; `HOTSEAT_WIDGET` fest `false` (Shade-`FeatureFlags`); Home-Taste öffnet nicht mehr Drawer + Suche. Vorschläge Option a: `DismissPrediction`, `ENABLE_PREDICTION_DISMISS`, `dismiss_prediction_label`, Shade-`ALL_APPS_PREDICTION_TIPS` entfernt; `CONTAINER_PREDICTION` bleibt. Erhalten: Drawer-Suche, versteckte Apps, Smartspace/QSB-Infrastruktur, Übergänge. Gerätetest offen. Reste: übersetzte Strings `dock_search`, gespeicherter Wert `pref_dock_search`, `quickstep/`-Kopien.
- **AP20 – Suche nach ursprünglicher Aufgabenbeschreibung abgeschlossen:** Claude erhielt den Auftrag, die ursprüngliche AP20-Definition zu finden und AP20 nur bei eindeutigem Fund umzusetzen. Claude prüfte CLAUDE_STATUS.md, CLAUDE_MODERNISIERUNG.md, CLAUDE_BESTANDSAUFNAHME.md, CLAUDE.md, README.md, Remote-Branches, Commit-Nachrichten und eigene Projektnotizen. Kein AP20-Treffer. CHATGPT_ONLY_ARBEITSKONTEXT.md wurde gemäß Vorgabe nicht gelesen. Claude hat folgerichtig nichts geändert und keinen Build gestartet. Widgets/API-37-Kompatibilitätscode wurden nur als offene Punkte der AP17-Strategie erwähnt, nicht als AP20 festgelegt.
- **AP20-Aufgabenbeschreibung:** weiterhin nicht wiederhergestellt. Keine eigenständige Interpretation oder Umsetzung, bis die ursprüngliche Definition aus dem ChatGPT-Verlauf gefunden und dokumentiert ist.
- **AP20:** Die Suche nach der ursprünglichen Aufgabenbeschreibung wurde abgeschlossen und blieb erfolglos. AP20 ist nicht umgesetzt; keine AP20-Definition erfinden.
- **Nächste Arbeitsrichtung aus den offenen AP17-Themen:** Android-App-Widgets und nicht mehr benötigte Android-Version-Kompatibilitätszweige prüfen. Erste Code-Inventur durch ChatGPT (Build #113):
  - Shade deaktiviert mit `HOTSEAT_WIDGET = false` nur das Dock/Hotseat-Such-Widget. Die Android-App-Widget-Infrastruktur (`AppWidgetManagerCompat`, Widget-Host, Widget-Auswahl/Bottom Sheets, Modell und Ressourcen) ist weiterhin vorhanden.
  - `GO_DISABLE_WIDGETS = true` liegt in der Go-FeatureFlags-Variante und deaktiviert nicht automatisch Widgets in Shade.
  - Bei minSdk 37 sind die in `Utilities` abgefragten Mindestversionen P/O/Q auf allen unterstützten Geräten erfüllt. Ältere Auswahlpfade in `AppWidgetManagerCompat`, `LauncherAppsCompat`, `AccessibilityManagerCompat`, `PackageInstallerCompat` und `UserManagerCompat` sind Kandidaten für Vereinfachung; gemeinsame Basisklassen/Vererbung müssen vorher geprüft werden.
  - Noch keine Codeänderung. Nächster Claude-Auftrag: rein lesende Abhängigkeits-/Aufrufstellenanalyse dieser beiden Themen, keine Commits und kein Build. Danach Umfang festlegen.
- **AP16** (`Outline.setConvexPath`) bleibt offen; derzeit keine neue Priorisierung.

## 2. Toolchain und CI – unverändert
AGP 9.1.1; Gradle 9.3.1; JDK 17; Compile SDK API 37; Build Tools 36.0.0; minSdk/targetSdk 37; Java; Protobuf Gradle Plugin 0.10.1; R8/D8 9.2.14.

Workflow: `.github/workflows/shade-ci.yml`; Task `assembleShadeCustomUIDebug`; Artefakt `Shade-android17-compat-debug`. DSK-Zertifikats-SHA-256: `76bc7f61a977a22de4a1d93231832674ea04a53fb705420305596655ce10808a`.

AGP-Übergangsflags `android.newDsl=false`, `android.builtInKotlin=false` und `android.enableJetifier=true` bleiben vorerst unverändert.

## 3. Technische Befunde / offene Untersuchungen
- **AP15/AP15a:** Die allgemeine Javac-Deprecation-Meldung stammt aus zahlreichen veralteten Android-API-Verwendungen; eine vollständige Bereinigung ist nicht Ziel. AP15a: acht risikoarme API-Austausche (Build 106). Drei explizite iconloaderlib-Deprecations bleiben: `Outline.setConvexPath`, `PackageInfo.versionCode` (zwei Stellen).
- **AP16 offen (nicht nächster Schritt):** `Outline.setConvexPath(Path)` in `iconloaderlib/.../AdaptiveIconCompat.java:188`, `src/com/android/launcher3/graphics/TriangleShape.java:55` und `src/com/android/launcher3/graphics/FastScrollThumbDrawable.java:45`. Alternativen und visuelle Risiken bewerten; Änderung nur nach separater Freigabe und mit Gerätetest.
- **`PackageInfo.versionCode` offen:** `BaseIconCache` und `IconCacheUpdateHandler` (iconloaderlib-Befund aus AP13/AP15). Cache-Schema-/Kompatibilitätsrisiko beachten; keine Änderung ohne separate Freigabe.
- **Manifest/HOME:** Doppelte HOME-Aktivität durch Build #110 adressiert; Nutzer hat Shade anschließend als Standard-Launcher erfolgreich gestartet.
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

Bestätigt: AP18 – kurzer Funktionstest ohne sichtbare Fehler. AP19/HOME-/Feed-/Dock-Funktionsstand: Build #110 als Standard-Launcher sowie Builds #112 und #113 vom Nutzer getestet und bestätigt.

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
- HOME-Fix: Build 110 erfolgreich (nur CI, DSK-Signatur, Artefakt-Upload); Manifest-/Geräteprüfung offen.

## 6. Bekannte CI-Warnungen
- Drei AGP-Übergangsflags in `gradle.properties` sind deprecated und bleiben bis zur separaten Bewertung aktiv.
- Allgemeine Javac-Meldung zu deprecated APIs bleibt bestehen; nicht versuchen, alle Legacy-APIs pauschal zu entfernen.
- Explizite iconloaderlib-Deprecations: `Outline.setConvexPath` und `PackageInfo.versionCode` (zweimal).
- GitHub-Actions-Node.js-Warnungen stammen aus der Actions-Umgebung, nicht aus Shade-Quellcode.

## 7. Regeln zur Statuspflege
Nur bestätigte Änderungen eintragen. Veraltete Aussagen ersetzen, keine chronologische Historie anhängen. Status kurz halten; technische Details nur aufnehmen, wenn sie für kommende Entscheidungen oder Tests benötigt werden.
