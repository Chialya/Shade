# Shade – aktueller Projektstatus

**Stand:** 09.12.2026  
**Repository:** `Chialya/Shade`  
**Arbeitsbranch:** `claude/source-modernization`  
**Aktueller Code-HEAD:** `6ac3efd1f3eaa7f68a41c687d18e2dc9750697c9` (Build #121; diese Datei ist eine reine Statusaktualisierung)  
**Stabiler Ausgangspunkt:** `android17-stable-build60`, Commit `89388647c262fa69e6489c2882caa21555d25b12` – unverändert lassen.

## 1. Aktueller Arbeitsstand
- **AP18 – App-Vorschläge entfernt:** Commit `798fcb0`; CI Build #108 erfolgreich. Nutzer hat die APK installiert und gestartet; kurzer Funktionstest ohne sichtbare Fehler.
- **AP19 – Icon-Pack-Unterstützung entfernt:** Commit `8071165`; CI Build #109 erfolgreich. Die anschließenden Builds #110–#113 beheben den separaten HOME-Startfehler und entfernen Feed-/Dock-Suchfunktionen. Der Nutzer hat Build #110 als Standard-Launcher sowie Builds #112 und #113 auf dem Gerät getestet und den Betrieb bestätigt. Build #113 ist der aktuelle bestätigte Gerätestand.
- **HOME-Fix – Standard-Launcher-Absturz:** Commit `9802ca4`; CI Build #110 erfolgreich (DSK-Signatur, Artefakt-Upload). Ursache: Das debug/release-Build-Type-Manifest (`AndroidManifest.xml`) brachte `com.android.launcher3.Launcher` als zweite HOME-Aktivität ein; das `tools:node="remove"` im Flavor-Manifest greift wegen niedrigerer Merge-Priorität nicht (seit AGP-4.2-Umstieg, `06558944b`). Als Standard-Launcher startete Android diese Basisklasse ohne `ShadeStyle.override` → Absturz in `onCreate` (unaufgelöstes `?shadeColorAccent`). Korrektur: Variantenmanifest `shade/AndroidManifest-variant.xml` für `shadeCustomUIDebug`/`shadeCustomUIRelease` (Eintrag in `shade/shade.gradle`); AOSP/l3go unverändert. Nutzerprüfung: Shade wurde mit Build #110 erfolgreich als Standard-Launcher gestartet. Die Release-Variante wurde nicht separat gebaut.
- **Feed-Funktion entfernt:** Commit `452f7a2`; CI Build #112 erfolgreich (DSK-Signatur, Artefakt-Upload). Entfernt: LauncherClient/Overlay (`shade/smali`, `ShadeLauncherOverlay`, `amirz/aidlbridge`, `shade/aidl`), Feed-Einstellung, `FeedProviderPrefSetter`, Feed-/Minus-One-Preferences samt Neustart-Auslöser, Overlay-Farb- und Device-Profile-Listener in `ShadeLauncherCallbacks`, `WINDOW_OVERLAY`-Query. Ersetzt den Feed-Vergleich-Fix (Build #111). Nutzer hat Build #112 installiert/getestet und den Betrieb bestätigt. Reste: übersetzte Strings `feed_provider`; Smali-Build-Pipeline (`shade/smali.gradle`, `buildSrc`) läuft jetzt ohne Eingaben; auf Geräten bleiben `pref_feed_provider`/`pref_enable_minus_one` gespeichert.
- **Dock-Websuche/Home-Tasten-Suche entfernt:** Commit `377a3f2`; CI Build #113 erfolgreich (DSK-Signatur, Artefakt-Upload). Entfernt: `DockSearch`, `DockSearchPrefSetter`, `AllAppsQsb.HotseatQsbFragment`, `search_wrapper_view` samt Mess-/Sichtbarkeitslogik, Einstellung `pref_dock_search`, Neustart-Auslöser, `ReloadingListPreference`/`OnResumePreferenceCallback`; `HOTSEAT_WIDGET` fest `false` (Shade-`FeatureFlags`); Home-Taste öffnet nicht mehr Drawer + Suche. Vorschläge Option a: `DismissPrediction`, `ENABLE_PREDICTION_DISMISS`, `dismiss_prediction_label`, Shade-`ALL_APPS_PREDICTION_TIPS` entfernt; `CONTAINER_PREDICTION` bleibt. Erhalten: Drawer-Suche, versteckte Apps, Smartspace/QSB-Infrastruktur, Übergänge. Gerätetest offen. Reste: übersetzte Strings `dock_search`, gespeicherter Wert `pref_dock_search`, `quickstep/`-Kopien.
- **AP20:** Suche nach der ursprünglichen Aufgabenbeschreibung abgeschlossen, ohne Fund. AP20 ist nicht umgesetzt; keine AP20-Definition erfinden.
- **AP17-Restanalyse – abgeschlossen (rein lesend, Build #113 als Basis):**
  - Claude hat die tatsächlich für `shadeCustomUIDebug` kompilierten Quellpfade geprüft: `src`, `src_plugins`, `shade/src`, `shade/src_flags`, `src_shortcuts_overrides`, `shade/src_backport`, `shade/src_ui_overrides`, `iconloaderlib`. `quickstep/` und `go/` sind für diese Variante nicht relevant.
  - **Widgets:** App-Widgets, Smartspace und Dock-Suche sind getrennte Systeme. Smartspace nutzt einen eigenen Host (ID 1027), darf nicht durch Änderungen am allgemeinen Widget-Host beschädigt werden. Dock-Suche ist bereits in Build #113 entfernt.
  - **Nicht pauschal entfernbar:** `QsbContainerView` (Smartspace und Drawer-Suche), `QsbWidgetHostView`/ `NavigableAppWidgetHostView`, `AppWidgetResizeFrame.getWidgetSizeRanges` (Smartspace-Aufruf), `WidgetsBottomSheet`/`BaseWidgetSheet` (Shade-App-Info-Sheet), Shortcut-Anheftung über `AddItemActivity`/`ShadeAddItemActivity`, Legacy-`CREATE_SHORTCUT`-Pfad und `OptionsPopupView`.
  - **Widget-Einstiegsentfernung** wäre möglich, ist aber nicht freigegeben. Vorher ist die Entscheidung zu Legacy-Shortcuts nötig. Datenbankeinträge `ITEM_TYPE_APPWIDGET`/`ITEM_TYPE_CUSTOM_APPWIDGET` und gebundene Widget-IDs müssten sauber behandelt werden. Smartspace-Host 1027 darf nicht gelöscht werden. `GO_DISABLE_WIDGETS` ist kein geeigneter Schalter, da `ShortcutUtil.isActive` damit auch Deep Shortcuts und App-Info-Einstiege ausblenden würde.
  - **Android-Versionen:** 134 Fundstellen wurden bewertet. Versionszweige unter API 37 sind Kandidaten für Bereinigung. Sicherer kleiner Start laut Analyse: Fabriken von `LauncherAppsCompat` und `UserManagerCompat` auf die jeweils höchste Implementierung umstellen, toten `ShortcutConfigActivityVL`-Pfad entfernen und eindeutig tote Bedingungen (K2) bereinigen. Gemeinsame Basisklassen nicht allein wegen ihrer Versionssuffixe löschen.
  - Fremd-App-`targetSdk`-Vergleiche, numerische `SDK_INT`-Werte, `@TargetApi`/`@RequiresApi`-Annotationen und versionsspezifische Ressourcen sind keine vorrangigen Bereinigungskandidaten.
  - **Noch keine Codeänderung, kein Commit und kein Build.** Die Analyse liefert Optionen, aber keine Umsetzungsfreigabe.
- **Android-Versionszweige bereinigt (ohne AP-Nummer):** Commit `e8a2df0`; CI Build #116 erfolgreich (DSK-Signatur, Artefakt-Upload, keine neuen Warnungen). Builds #114/#115 waren reine Status-Commits ohne `[skip ci]`. Gerätetest offen (Abschnitt 4). Genau 15 Dateien:
  - `LauncherAppsCompat`/`UserManagerCompat`: Fabrik erzeugt direkt `LauncherAppsCompatVQ` bzw. `UserManagerCompatVP` (unter API 37 schon bisher immer der Fall).
  - `LauncherAppsCompatVL`: toter `getCustomShortcutActivityList()` entfernt (von `VO` überschrieben), Klasse `abstract`; bleibt Basisklasse von `VO`/`VQ`. `ShortcutConfigActivityInfoVL` entfernt; `ShortcutConfigActivityInfoVO` bleibt (Legacy-Shortcuts).
  - `UserManagerCompatVNMr1` (Basisklasse bleibt): `isDemoUser()` ohne Versionsabfrage.
  - Tote Negativbedingungen entfernt: `DeepShortcutManager` (`query`, `hasHostPermission`), `SessionCommitReceiver` (`onReceive`, `applyDefaultUserPrefs`), `PackageUpdatedTask` (Vor-O-Arbeitsprofil-Icon), `NotificationDotsPreference` (Klick-Listener, Dialogtitel), `RestoreDbTask`, `DragView.setItemInfo`, `IconShape.init`, `LauncherRootView.setDisallowBackGesture`, `FloatingIconView.getOffsetForIconBounds`, `ShadeSettings` (Vor-P-Block, toter `else`-Zweig der Icon-Form-Einstellung).
  - Unverändert: Widgets, Smartspace/QSB, Drawer-Suche, `iconloaderlib`, `AppWidgetManagerCompat*`, `ATLEAST_*`-Konstanten und positive Abfragen, Fremd-App-`targetSdk`-Vergleiche, numerische `SDK_INT`-Werte, `@TargetApi`, `-vNN`-Ressourcen, alle Basisklassen.
- **Android-Versionszweige Teil 2 – positive `ATLEAST_*`-Abfragen (ohne AP-Nummer), 28 Dateien:** Commit `092b3ef`; CI Build #117 erfolgreich (DSK-Signatur, Artefakt-Upload, keine neuen Warnungen). Gerätetest offen (Abschnitt 4). Abfragen, die unter API 37 immer wahr sind, aufgelöst; tote `else`-Zweige entfernt; dadurch ungenutzte Importe entfernt.
  - Kern: `PagedView`, `LauncherRootView` (Insets), `AppInfo` (nur Geräteabfrage; `targetSdk`-Vergleich bleibt), `Utilities` (`areAnimationsEnabled`; ungenutzte Konstanten `ATLEAST_OREO_MR1`/`ATLEAST_NOUGAT_MR1` entfernt), `SystemUiController`, `Themes` (Nachtmodus statt toter Vor-Q-Theme-Einstellung; `KEY_DEVICE_THEME` bleibt), `ItemClickHandler`, `RecyclerViewFastScroller`, `AbstractStateChangeTouchController`, `FloatingIconView:402`, `NotificationListener`, `NotificationInfo`, `BaseDragLayer`, `SettingsActivity`, `AccessibilityManagerCompat`, `PackageInstallerCompat`, `PackageInstallerCompatVL`, `DragController`, `AllAppsContainerView` (Navigationsleisten-Insets), `AlphabeticalAppsList` (Arbeitsprofil-Fußzeile).
  - Shade: `BarView`, `HapticFeedback` (nur noch `VibratorWrapper`), `NotificationList`, `ShadeSettings`, dynamische Icons `ThirdPartyIconProvider`, `ThirdPartyIconUtils`, `ThirdPartyDrawableFactory`, `AutoUpdateClock` (Verhalten unverändert).
  - **Bewusst offen (nicht geändert):** `MetadataExtractor:51` (`PackageInfo.versionCode`); `iconloaderlib`. Konstanten `ATLEAST_Q/P/OREO` bleiben, solange diese Stellen sie nutzen.
  - Nicht als Bereinigung vorgesehen: Fremd-App-`targetSdk`-Vergleiche, numerische `SDK_INT`-Werte, `@TargetApi`, `-vNN`-Ressourcen, `@bool/atleast_p`. Kompatibilitäts-Basisklassen (`LauncherAppsCompatVL`/`VO`, `UserManagerCompatVNMr1`) zusammenzulegen wäre ein Architektur-Refactoring und ist nicht vorgesehen.
- **Android-Versionszweige Teil 3 – Widget-Kompatibilität (ohne AP-Nummer), 5 Dateien:** Commit `97422b7`; CI Build #118 erfolgreich (keine neuen Warnungen); Gerätetest offen (Abschnitt 4). `AppWidgetManagerCompat` (Fabrik erzeugt direkt `AppWidgetManagerCompatVO`; `VL` bleibt Basisklasse), `AppWidgetResizeFrame.onLayout` (Gesten-Ausschlussbereiche immer), `LauncherAppWidgetProviderInfo.getWidgetFeatures`, `LauncherAppWidgetHostView` (Executor, helle Hintergründe), `PackageUpdatedTask` (Widget-Modell bei `OP_ADD`). Widget-Funktion, Smartspace-Host 1027, QSB, Drawer-Suche und App-Verknüpfungen unverändert.
- **Android-Versionszweige Teil 4 – Drawer-Suche (ohne AP-Nummer), 2 Dateien:** Commit `8efb8e5`; CI Build #119 erfolgreich (keine neuen Warnungen); Gerätetest offen (Abschnitt 4). `AllAppsQsb` (Eckenradius der Suchleiste ohne `ATLEAST_Q`-Abfrage, ungenutzter `Utilities`-Import entfernt), `AllAppsSearchBackground.createBitmap` (direkt Hardware-Bitmap, totes `return pill;` entfernt). Verhalten unverändert.
- **Android-Versionszweige Teil 5 – App-Verknüpfungen (ohne AP-Nummer), 3 Dateien:** Commit `3857544`; CI Build #120 erfolgreich (keine neuen Warnungen); Gerätetest offen (Abschnitt 4). `Launcher.completeAddShortcut` (Pin-Anfrage direkt ausgewertet; Legacy-`CREATE_SHORTCUT`-Fallback bei `info == null` unverändert), `PopupContainerWithArrow.populateAndShow` (`setAccessibilityPaneTitle` ohne API-Abfrage; `@TargetApi` und `Build`-Import bleiben), `NotificationKeyData.fromNotification` (direkt `getShortcutId()`). Verhalten unverändert.
- **Original-Icons statt erzwungener Rundung (Entscheidung 09.12.2026):** Commit `6ac3efd`; CI Build #121 erfolgreich (keine neuen Warnungen); Gerätetest offen (Abschnitt 4). `IconShapeOverride` setzt keine Icon-Maske mehr (adaptive Icons behalten die Systemform, `apply()` nur noch `ShadeRestarter.cancelRestart`; `curveTheme()` liefert `R.style.Curvature`); Einstellung „Icon-Form“ (`pref_override_icon_shape`) samt Handlern entfernt; `ShadeStyle.overrideShape` ohne API-Abfrage; `ThirdPartyIconProvider` erbt von `IconProvider` statt `RoundIconProvider` (kein `roundIcon` mehr), `RoundIconProvider.java` gelöscht; einmalige Icon-Cache-Invalidierung über Marker in `getSystemStateForPackage`. Dynamische Uhr-/Kalender-Icons unverändert. Reste: Strings/Arrays `icon_shape_override_*`, Styles `Curvature_*`, gespeicherter Wert `pref_override_icon_shape`; Verkleinerung nicht-adaptiver Icons in `iconloaderlib` unverändert.
- **Nächster offener AP17-Punkt:** Widget-Entfernung (vorher Entscheidung zu Legacy-Shortcuts nötig). Separat: `MetadataExtractor:51` (nur zusammen mit `PackageInfo.versionCode`), `iconloaderlib`/AP16.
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
5. Build #116 (Versionszweige) – App installieren/aktualisieren/deinstallieren inkl. „Symbol zum Startbildschirm hinzufügen“; Langdruck-Menü mit Deep Shortcuts und App-Info-Sheet; Benachrichtigungspunkte-Einstellung samt Hinweisdialog; Drag & Drop; Shade-Einstellungen mit Icon-Form; Arbeitsprofil pausieren/fortsetzen (falls vorhanden); App-Start-/Schließ-Übergang; Zurück-Geste auf dem Homescreen.
6. Build #117 (Versionszweige Teil 2) – Homescreen-Seitenwechsel und Bedienungshilfen-Seitenaktionen; Hell/Dunkel-Umschaltung des Systems (Launcher-Theme folgt Nachtmodus); Statusleisten-/Navigationsleisten-Farben; Drawer-Fast-Scroller und Zurück-Geste am Rand; Navigationsleisten-Abstand im Drawer; Arbeitsprofil-Fußzeile; Benachrichtigungspunkte; Platzhalter-Icon antippen während Installation; Drag & Drop inkl. Deep Press; Gestenleiste/Haptik (AP6b); dynamische Uhr-/Kalender-Icons; Einstellungen ohne Theme-Eintrag.
7. Build #118 (Widget-Versionszweige) – Widget hinzufügen (Auswahl und App-Langdruck), Größe ändern mit Rand-Gesten, Widget auf hellem Hintergrund, neue App mit Widgets installieren und im Langdruck-Menü prüfen; Smartspace unverändert.
8. Build #119 (Drawer-Suche) – Drawer öffnen, Form/Farbe/Eckenradius der Suchleiste, Suche und versteckte Apps.
9. Build #120 (App-Verknüpfungen) – Chrome „Zum Startbildschirm“, Legacy-Shortcut („Verknüpfung zu beliebiger Aktivität“), App-Langdruck-Menü auch mit TalkBack, Benachrichtigungspunkt an einem Shortcut.
10. Build #121 (Original-Icons) – Icons in Drawer, Homescreen, Dock und Ordnern in App-eigener bzw. System-Form (keine Kreise mehr), auch nach Update ohne App-Neuinstallation; Uhr-/Kalender-Icons dynamisch; Einstellungen ohne „Icon-Form“; Ordner-Vorschau, App-Start-/Schließ-Übergang.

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
