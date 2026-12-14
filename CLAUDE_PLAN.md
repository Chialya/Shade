# Shade – Modernisierungsplan (Projektleitung: Claude)

**Zweck:** Gedächtnis für neue Chats. Plan, Fortschritt und aktueller Zustand an einem Ort.
**Seit 10.12.2026** leitet Claude das Projekt (vorher ChatGPT). Maßgeblich sind der Nutzer, diese Datei und `CLAUDE_WISSEN.md` (Technikwissen, Erledigtes). Die alten ChatGPT-Dateien wurden am 10.12.2026 entfernt.

## Ziel
Vollständige Modernisierung von Shade auf Android 17 (API 37) und Abschneiden alter Altlasten. Das Repo bleibt jederzeit baubar, Launcher-Funktionen bleiben erhalten.

## Feste Rahmenbedingungen
- Repo `Chialya/Shade`, einziger Branch `main` (seit 13.12.2026, Standard). Alte Branches als Tags `archiv/q`, `archiv/android17-compat`, `archiv/android17-stable-build60` gesichert.
- Builds nur über GitHub Actions per workflow_dispatch: Testbuild `assembleShadeCustomUIDebug`; mit Schalter `release` `assembleShadeCustomUIRelease` + öffentlicher GitHub-Release `build-<Nummer>`. Version = Build-Nummer (auch versionCode), keine Versionsnummern wie 1.0 (D). Doku-Commits mit `[skip ci]`.
- Vor jeder Arbeit `git fetch` und auf origin fast-forwarden.
- Jede Änderung wird committet und gepusht, nichts bleibt nur lokal liegen.
- Änderungen nur nach Freigabe durch den Nutzer; nach jedem Schritt diese Datei aktualisieren.
- Geschützt: Smartspace (Widget-Host 1027, QsbContainerView, BIND_APPWIDGET), Drawer-Suche inkl. versteckter Apps, angeheftete Shortcuts, Verknüpfungsliste, dynamische Uhr-/Kalender-Icons, Gesten/Animationen, Variantenmanifest-Fix.
- Kotlin-Umstellung: vom Nutzer nach Abschluss der Modernisierung gewünscht (11.12.2026). App-Widgets bleiben (Nutzerentscheid 11.12.2026).
- Kommunikation: Deutsch, knapp, Alltagssprache, beim Thema bleiben. Kleine Änderungen sammeln statt jedes Mal bauen.
- Token sparen: MD-Dateien kurz und aktuell halten, Veraltetes ersetzen statt anhängen, keine Verlaufsgeschichte (die steht im Git-Log). Erledigtes nur als Zeile in `CLAUDE_WISSEN.md`. Arbeitsplatz ohne Restdateien.

## Aktueller Zustand (11.12.2026)
- **Modernisierung abgeschlossen** mit Build #195 (alle Gerätetests durch D bestanden). Jetzt: Kotlin-Umstellung, siehe Abschnitt K.
- Runde 5 (#188–#195): Gesten-Anleitung im Punkte-Design (2 Schritte); Zurück-Pfeil-Kreis (`settings_back_background.xml`); Einstellungen mit Druck-Ripple in Kartenform (`SettingsCardDecoration.applyCardBackground`) und `MaterialSharedAxis.X`-Seitenwechsel; „Aktivität auswählen“ (`CreateShortcut`) als Material-3-Liste mit Suche, Ergebnis per `ShortcutManager.createShortcutResultIntent`; Buchstaben-Scrollen springt direkt (Lücken-Bug weg, Vergrößer-Effekt entfernt, D-Entscheid); Seitenanzeige nur bei mehr als einer echten Seite (vorher Zucken bei Ziehen/neuem Widget); TalkBack-Ansagen über Live-Region; toter INSTALL_SHORTCUT-Broadcast entfernt; App verkleinert (R8 + shrinkResources, `-dontobfuscate`, `debuggable = false` im installierten debug-Build): 18,26 → 7,34 MB. Warnungen 75.
- Gesten (D-Wortlaut, Info-Seite + Bedienungshilfe): Zweimal tippen = Bildschirm aus; nach unten wischen = Benachrichtigungen; schnell nach oben = App-Schublade; kurz nach oben wischen und halten = Übersicht laufender Apps (`FlingAndHoldTouchController`, braucht aktive Startbildschirm-Gesten, geht auch mit 3 Tasten).
- Bekannt, bewusst so: kurzes Haken beim allerersten Durchscrollen der Schublade nach App-Start (erster Aufbau der Symbole; Option später: Vorab-Erzeugen wie neueres AOSP).
- Home-Taste auf Startbildschirm (Zustand NORMAL, nichts offen) öffnet App-Schublade ohne Tastatur (D-Wunsch, `Launcher.onNewIntent`). Gesten-Zeile: Pfeil → Info-Seite, Zahnrad → Freigabe-Anleitung.
- Freigabe-Anleitung (D-Entwurf, genau so umsetzen): `PermissionGuideFragment` mit Schrittkarten, Screenshot `restricted_settings_warning.png`, Knöpfen zu System-Seiten; Punkte zeigen Status beider Schalter. Menüzeilen: Zeile ohne Funktion, nur Zahnrad (rechts, mit Trennstrich) öffnet Unterseite mit eigenem Titel; „Berechtigung fehlt“ (fehlt kräftig rot, fett). Texte erst im Chat abstimmen, Namen in „“ nicht umbrechen; „Shade Launcher 2“ ausschreiben außer beim Bedienungshilfen-Eintrag.
- Benachrichtigungspunkte (#180): Zugriff wird über `NotificationManager.isNotificationListenerAccessGranted` geprüft (versteckte Einstellung `enabled_notification_listeners` lieferte unter Android 17 falsch „An“), Weiterleitung `ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS`. Punkte brauchen beides: System-Schalter „Benachrichtigungspunkt auf App-Symbol“ und Benachrichtigungszugriff (eingeschränkte Einstellung).
- Einstellungen › Allgemein › „Startbildschirm-Gesten“ (`pref_gestures`, #179): Status An/Aus über `GlobalActionService.isRunning()`, öffnet `ACTION_ACCESSIBILITY_SETTINGS`; wenn aus, Anleitung für eingeschränkte Einstellungen. Bedienungshilfe hat intro/summary und Gestenliste.
- Akzent-Auswahl entfernt (#176, Nutzerentscheid 11.12.2026): Farben kommen aus Android (`system_accent1_600`/`_200`, Einstellungen per DynamicColors). Gespeicherter Altwert `pref_theme` wird ignoriert; `theme_*`-Strings ungenutzt.
- App-Name seit #173: „Shade Launcher 2“ (Apps-Liste, `shade_app_name`), Symbol „Shade 2“ (`shade_app_name_short`), Nutzerwunsch 11.12.2026.
- Paketname seit #165: `de.dasuku.shade2` (auch im Debug-Build, kein Suffix), Nutzerentscheid 11.12.2026, für Registrierung im Android-Entwicklerkonto; Java-Pakete `amirz.*` bleiben. Signatur-SHA-256 `76bc7f61…ce10808a` (CN=Chialya).
- Versionsname: `Build <GitHub-Run-Nummer> (<Datum Uhrzeit Europe/Berlin>)` (`32071c8`, `shade/shade.gradle`).
- Toolchain: AGP 9.1.1 (neue DSL, built-in Kotlin), Gradle 9.3.1, JDK 17, Java-Sprachstufe 17, compile/min/targetSdk 37.
- Erledigt (Details in `CLAUDE_WISSEN.md`): Feed, Dock-/Home-Suche, App-Vorschläge, Icon-Packs, HOME-Fix, Android-Versionszweige im Shade-Code, Widgets Stufe 1 + 2a (in #158 zurückgenommen, App-Widgets wieder da), AP16, Kalender-Icon-Fix, PackageManager-Bereinigung, AP20 K1 + W1.

## Offene Punkte
Status: ☐ offen · ◐ in Arbeit · ☑ erledigt

### A. Build-Altlasten (wenig Risiko)
- ☑ A1 Smali-/dex2jar-Strecke, `buildSrc/`, AIDL-Konfiguration entfernt (`efa9e36`, #139).
- ☑ A2 Ungenutzte Flavors/variantFilter, androidTest-Konfiguration, `quickstep/`, `go/`, `SecondaryDisplayLauncher/`, `tests/`, `robolectric_tests/`, `src_ui_overrides/`, `src_flags/`, `prebuilts/quickstep`, AOSP-Builddateien entfernt (`efa9e36`, #139).
- ☑ A3 AGP-Übergangsflags entfernt (Jetifier, newDsl, builtInKotlin); `applicationVariants` → `androidComponents.onVariants` (`847957a`, #161).
- ☑ A4 Java-Sprachstufe 17 (`847957a`, #161).
- ☑ A5 Bibliotheken: androidx.core 1.13.1, RecyclerView 1.4.0, Preference 1.2.1, AppCompat 1.7.0 (#149), kotlin-bom 2.2.10 (Kotlin-Paket 1); Protobuf samt toter Nutzungsstatistik entfernt (`58abbf9`, #150). DynamicAnimation 1.1.0 seit #169.
- ☑ A6 Stub `android.app.Person` entfernt (`efa9e36`, #139).

### B. Code-Altlasten
- ☑ B1 Tote Versionsabfragen in `iconloaderlib` entfernt, ungenutzte `Utilities.ATLEAST_*` weg (`3fec059`, #162).
- ◐ B2 Veraltete API-Aufrufe abbauen. Seit `6e53bb9` (#140) zeigt CI jede Stelle (`-Xlint:deprecation`); Stand #140: 397 Warnungen. Gruppen:
  - ◐ B2a Framework-`Fragment`/`PreferenceFragment`/`DialogFragment` (seit API 28 veraltet) → androidx.fragment/androidx.preference: `SettingsActivity`, `DeveloperOptionsFragment`, `InfoBottomSheet`, `ShadeSettings`, `FragmentWithPreview`, `QsbContainerView`, `NotificationDotsPreference`, `FlagTogglerPrefUi` (~150). Größter Brocken, Smartspace/QSB beachten. Nutzerentscheid 11.12.2026: B2a und C1 einzeln bauen; Einstellungs-Seiten erledigt (`8348811`, #166): `SettingsActivity` = FragmentActivity, `PreferenceFragmentCompat`, androidx-DialogFragment, Menü per MenuProvider, `androidx.fragment` 1.5.4 explizit. Fix `e47137a` (#167): `Shade.SettingsTheme` braucht AppCompat-`alertDialogTheme` (`Shade.SettingsTheme.DialogAlertCompat`), sonst Absturz in Auswahl-Fenstern (#166).
  - ☑ B2a-Rest (mit K8, #211 ✓, Gerätetest ✓): `BaseActivity` = FragmentActivity; `QsbFragment`/`FragmentWithPreview`, Vorschau (`FragmentFactory`) und App-Info-Fenster (`PreferenceFragmentCompat`, `supportFragmentManager`) auf androidx. QSB-Bindung per `registerForActivityResult`; `Launcher.onActivityResult` reicht zuerst an `activityResultRegistry` weiter. `onIdpChanged` ruft `onSaveInstanceState` nicht mehr (hätte Fragments gestoppt).
  - ☑ B2b `AsyncTask` → Launcher-Executors (`b8f2781`, #156).
  - ☑ B2c `new Handler()` → `Handler(Looper.getMainLooper())`; ☑ B2d Parcelables mit Klassenangabe; ☑ B2e MutableInt → Integer-Map, MutableLong → AtomicLong (`c1d6bd3`, #151).
  - ☑ B2f Einzelfälle: sichere 1:1-Fälle (`c5eb1e4`, #157); Systemleisten/WindowInsetsController, Edge-to-edge, WindowMetrics, ProgressDialog, Widget-APIs, Vibration USAGE_TOUCH (`e1fcdf6`, `3ea9b9e`, #160). Ansagen: `announceForAccessibility` ersetzt durch `AccessibilityManagerCompat.announce` (unsichtbare 1-px-Live-Region im DragLayer; Seitenansage über `PagedView.announcePage`, Workspace unterdrückt in ALL_APPS). Bleibt bewusst: `setBoundsInParent`/`getBoundsInParent` in ExploreByTouchHelper-Knoten (androidx verlangt sie), `ACTION_WALLPAPER_CHANGED` (AOSP-Launcher nutzt ihn weiter), Accessibility-Compat (`AccessibilityRecordCompat` usw., zusammen mit B2a), `Drawable.getOpacity` (muss überschrieben bleiben), `QsbContainerView` Bundle.get (Smartspace), `StylusEventHelper.getTouchSlop` (Fallback ohne View), `onBackPressed` (erledigt mit C1).
  - Stand #190: 75 Warnungen (#176: 116; Rest: Fragments → Kotlin, Legacy-Verknüpfungen, von Android verlangte Einzelfälle). Gruppen: ~40 Fragment-Reste (Smartspace, App-Info-Fenster → Kotlin-Schritt), ~50 alte Verknüpfungs-Auswahl (`LauncherActivity`, `EXTRA_SHORTCUT_*`), ~20 Bedienungshilfe-Ansagen/Compat (ersetzbar, u. a. Live-Regionen statt `announceForAccessibility`), Rest Einzelfälle (`getOpacity` muss bleiben, `ACTION_WALLPAPER_CHANGED`).
  - Bleibt bewusst: `EXTRA_SHORTCUT_*` in `InstallShortcutReceiver`/`SessionCommitReceiver` (Ergebnisse alter Verknüpfungs-Apps, gespeicherte Warteschlange). Toter INSTALL_SHORTCUT-Broadcast samt Receiver, Permission und Strings entfernt. `CreateShortcut` modern seit #189.
- ☑ B3 Berechtigungen: SYSTEM_ALERT_WINDOW (`3676552`), READ_EXTERNAL_STORAGE + READ_DEVICE_CONFIG (`3fec059`, #162) entfernt.

- ◐ B4 Einstellungen im Material-3-Design (`1d21cf6`, #169): material 1.14.0, `SettingsActivity` = AppCompatActivity, `Shade.SettingsTheme` = Theme.Material3.DayNight.NoActionBar, Layout `settings_activity.xml` (großer einklappender Titel wie Android-Einstellungen, Kopf in Seitenfarbe, seit #174), DynamicColors (Pixel-Stil = Hintergrundbild, Shade-Stil = Palette aus `shadeColorAccent`), `SwitchPreferenceCompat` + `preference_material_switch.xml`. #170 (`4364b7b`): `EdgeToEdge.enable`, kein Symbol-Einzug, keine Trennlinien, `SettingsCardDecoration` (abgerundete Gruppen). Farben wie Android-Einstellungen (#174): Seite `colorSurfaceContainer`, Karten `colorSurfaceBright`, 2-dp-Fugen. Titel/Menü „Einstellungen“ (`settings_button_text` überschrieben, de/en). #175: Start mit eingeklapptem Titel (`setExpanded(false)`), 6 dp unter letzter Karte. Fragment-Animationen bei Wischgesten (fragment ≥1.7) bewusst nicht, Nutzer hat 3-Tasten-Navigation. Seit #192: Kartenhintergrund pro Eintrag mit Druck-Ripple (`SettingsCardDecoration.applyCardBackground` aus eigenem `onCreateAdapter`), Seitenwechsel mit `MaterialSharedAxis.X` in `startFragment`, `PreferenceHighlighter` zeichnet jetzt über den Einträgen. Hinweis an D: Kartenoptik/Übergänge sind nachgebaut, Googles SettingsLib ist nicht öffentlich.

- ◐ A7 App-Größe: R8 + shrinkResources im debug-Build (der installierten Testversion), `-dontobfuscate` für lesbare Absturzprotokolle, keep-Regeln für `amirz.**`, Fragments und Preferences aus XML (`proguard.flags`). #193: Artefakt-ZIP 7,1 → 3,4 MB (vorher installiert ~18 MB). Installiert 18,26 → 7,34 MB (D). Gründlicher Gerätetest #193 durch D bestanden. #194: `debuggable = false` im debug-Build (Hakler beim ersten Durchscrollen der Schublade nach Start, D); Hakler bleibt (D: normal beim ersten Aufbau); Option später: Vorab-Erzeugen der Schubladen-Symbole wie neueres AOSP. CI unverändert.

### C. Risiken unter Android 17
- ☑ C1 Zurück-Navigation (`1fbb725`, #168): `enableOnBackInvokedCallback="true"`, `Launcher.onBackInvoked` als OnBackInvokedCallback, `ExtendedEditText` meldet per Zurück geschlossene Tastatur über WindowInsetsAnimation an `onBackKey` (Ordnername, leere Suche).
- ☑ C2 Reflection auf versteckte APIs: ☑ `WallpaperManagerCompatVOMR1` nutzt öffentliches `getColorHints()` (API 31). ☑ `ShadeFont` nutzt Font-Ressourcen (`shade/res/font`) + Theme-Overlay `ShadeFontGoogleSans` (nur `android:fontFamily`) statt sSystemFontMap; Layouts ohne eigene sans-serif-Schrift, Medium über `textFontWeight=500`. Keine `?attr`-Schriften in Layouts (Absturz #143). ☑ `StatusBarTouchController` nutzt `GlobalActionService.openNotifications()` statt Reflection, EXPAND_STATUS_BAR entfernt (`f2a5378`, #177; Geste nur bei aktivem Bedienungshilfe-Dienst). Bleibt bewusst: `Utilities.getSystemProperty("sys.boot_completed")` in `isBootCompleted` (kein öffentlicher Ersatz, AOSP identisch; Fehler → Standard „bereit“).
- ☑ C3 Sporadischer Absturz: seit Monaten nicht mehr aufgetreten, gestrichen (Nutzer 11.12.2026). `CrashLogger` bleibt, siehe F7.

### K. Kotlin-Umstellung (Plan mit D abgestimmt 11.12.2026)
1:1-Übersetzung Java → Kotlin, sieht gleich aus. Pro Paket ein Build, nur mit D-Freigabe. Kotlin kommt aus AGP 9 (2.2.10).
- ☑ K1 Paket 1: kotlin-bom 2.2.10, `shade/src`, `shade/src_flags`, `shade/src_ui_overrides` (79 Dateien) übersetzt, Build #198 ✓ (#196/#197: `kotlin.srcDirs` fehlte, `enableEdgeToEdge`), #198 Startabsturz (FeatureFlags als object), #199 Gerätetest ✓. Eingebautes Kotlin kompiliert nur Ordner aus `kotlin.srcDirs` (in `build.gradle`/`shade.gradle` eingetragen).
- ☑ K2 Paket 2: `iconloaderlib`, `src_plugins`, `src_shortcuts_overrides` (29 Dateien) übersetzt, Build #200 ✓ (ohne Rückfrage freigegeben, D 12.12.2026), Gerätetest ✓.
- ☑ K3 Paket 3: `util`, `config`, `logging`, `testing` (55 Dateien) übersetzt, Build #201 ✓, Gerätetest ✓. Angepasst: Kotlin-Importe von Companion-Mitgliedern (`VibratorWrapper.Companion.OVERVIEW_HAPTIC`, `BaseFlags.Companion.QUICKSTEP_SPRINGS`), `PackageUserKey.mPackageName` nullable.
- ☑ K4 Paket 4: `accessibility`, `anim`, `compat`, `dot`, `icons`, `keyboard`, `pageindicators`, `states` (51 Dateien) übersetzt, Build #202 ✓, Gerätetest ✓. Offen (D 12.12.): Seitenanzeige-Strich zuckt trotz Runde-5-Fix gelegentlich (Seitenwechsel, neues Widget); Übersetzung 1:1, also älterer Rest.
- ☑ K5 Paket 5: `graphics`, `notification`, `popup`, `shortcuts` (38 Dateien) übersetzt, Build #203 Startabsturz (`OverviewScrim`: Overview-Panel beim Anlegen noch null, Kotlin-Property war non-null), Fix #204 ✓, Gerätetest ✓. Angepasst: `ThirdPartyDrawableFactory.newIcon` non-null, `ShortcutUtil` nutzt `ShortcutKey.id`, `SmartspaceQsbWidget` `context!!` (Fragment-Kontext jetzt nullable). Nested Klassen aus Java-Oberklassen sind in Kotlin nicht über Unterklassen erreichbar (`BaseDragLayer.LayoutParams` statt `DragLayer.LayoutParams`).
- ☑ K6 Paket 6: `model` (22), `provider` (4), `settings` (7), `touch` (8) = 41 Dateien übersetzt, Build #207 ✓ (#206: `EdgeToEdge` heißt in Kotlin `enableEdgeToEdge()`), Gerätetest ✓. Angepasst: `PortraitStatesTouchController` `!!`, `WorkspaceTouchListener`/`GridSizeMigrationTask` `open`, `PackageItemInfo.packageName` non-null, `LoaderCursor.loadIcon(info, li)` public.
- ☑ K7 Paket 7: `allapps` (20), `dragndrop` (14), `folder` (11) = 45 Dateien übersetzt, Build #209 ✓ (#208: Kotlin-Aufrufer nutzten alte Getter `getShiftRange()`/`getAppsStore()`/`getAnimatedView()`), Gerätetest ✓. Hinweise: `FolderPagedView.isRtl` ersetzt Feld `mIsRtl` (kommt aus `PagedView`); `Folder.mFolderIcon` nullable; `getPageAt()`/`currentCellLayout` nullable.
- ☑ K8 `views` (17), `widget` (20), `qsb` (2) übersetzt + B2a-Rest, Build #211 ✓ (#210: ein Kotlin-Fehler), Gerätetest ✓.
- ☑ K9 Wurzelordner Teil 1 (AbstractFloatingView … LauncherAppState, 36 Dateien) übersetzt, Build #216 ✓, Abstürze #216–#218 behoben, #219 Gerätetest ✓. Lehre: Wo Java null lieferte (Bauteil noch nicht erzeugt, Element ohne Tag), stürzt non-null-Kotlin ab → `ActivityContext.dragLayerOrNull`, `Launcher.isWorkspaceReady`, `BaseRecyclerView.scrollbarOrNull`, `CellLayout.animateChildToPosition` mit `ItemInfo?` (QSB ohne Tag). JVM-Namenskonflikte (Property + gleichnamige Funktion) über private `m…`-Felder lösen.
- ☑ K10 Wurzelordner Teil 2 (35 Dateien, u. a. Workspace, PagedView, LauncherProvider) übersetzt, Build #221, Startabsturz (`Settings.call` darf null liefern) in #222 behoben, Gerätetest ✓. Offen (D 13.12.): Start nach Geräteneustart dauert mehrere Sekunden (untere Symbolreihe baut sich sichtbar auf, App-Schublade kurz nicht aufrufbar), gefühlt langsamer als Shade 2020. Vermutung: Debug-Build ohne Startprofil/Vorkompilierung; in K11 bzw. F10 prüfen.
- ☑ K11 Abschluss: `plugin_core.jar`, `src_plugins`, `PluginManagerWrapper`, `PluginHeaderRow`, Plugin-Teil der Entwickleroptionen und ungenutzte `src_build_config/BuildConfig.java` entfernt; keine Java-Dateien mehr. Build #223 ✓, Gerätetest ✓. Startverzögerung → F10 (Idee: Startprofil/Baseline Profile).
- Regeln Java↔Kotlin: Getter als Kotlin-Property übersetzen (Kotlin-Aufrufer nutzen `.looper` usw.); Java-Parameter, die null sein können, nullable lassen; Companion-Mitglieder in Kotlin nicht über Unterklassen erreichbar (`BaseFlags.X` statt `FeatureFlags.X`). Java-Aufrufe brauchen `@JvmStatic`/`@JvmField`/`const`; erweiterte Klassen `open`; Verschachtelte Fragment-Klassen behalten ihren Namen (XML/Proguard). Lokale Prüfung ohne SDK: kotlinc + javac gegen Robolectric android-all + eigene androidx-Stubs, Fehlerliste mit Stand vorher vergleichen. Werte aus Java-Gettern, die im Konstruktor gespeichert werden, nullable typisieren (Absturz #203). Kein `object` von Java-Klassen, deren Konstruktor wirft (BaseFlags → Absturz #198). Kotlin-`protected` ist nicht paketweit: Zugriff aus Nachbarklassen über `internal`-Brücken (z. B. `BaseIconCache.iconDb`) oder public. Interface-Parameter `List<X>` in Kotlin werden für Java zu `List<? extends X>` → für Java-Implementierer `MutableList` nehmen. Java-Getter `isEmpty()` von Kotlin-Klassen bleibt Funktion. Stubs für Kotlin-Bibliotheken (androidx.activity) nur als Kotlin, sonst täuscht die lokale Prüfung.

### D. Doku
- ☑ D1 ChatGPT-Dateien bereinigt: `CLAUDE_BESTANDSAUFNAHME.md`, `CLAUDE_MODERNISIERUNG.md`, `CLAUDE_STATUS.md` entfernt, Brauchbares in `CLAUDE_WISSEN.md`/`CLAUDE_PLAN.md` übernommen, `CLAUDE.md` neu.
- README komplett neu (`ac0bda7`, #224): veraltete Play-Store/F-Droid-Links und alter Projektname raus, Installation nur über GitHub Releases.

### E. F-Droid-Veröffentlichung
- ☑ Eigene F-Droid-Veröffentlichung von Shade deaktiviert und entfernt (Nutzerentscheid 14.12.2026): `tools/fdroid/` (icon_patch.py, metadata, requirements.txt, update_repo.py) aus `main` gelöscht. Veröffentlichung läuft ausschließlich zentral über `Chialya/FDroid-Repository`.
- Alter `gh-pages`-Branch mit totem F-Droid-Repo (`chialya.github.io/Shade/fdroid/repo/`) soll bereinigt werden (Nutzerentscheid 14.12.2026). Löschen über die verfügbaren Werkzeuge noch nicht möglich, siehe Hinweis unten.
- Release-Ablauf: Shade veröffentlicht dieselbe APK mit Tag `build-<Nummer>` sowohl in `Chialya/Shade` als auch in `Chialya/FDroid-Repository` und sendet `shade-apk-ready`. Das zentrale Repository prüft Paket-ID und App-Signatur und aktualisiert den gemeinsamen F-Droid-Index.
- Benötigtes Secret in Shade: `FDROID_REPO_TOKEN`. Die Repository-Signatur und Indexierung erfolgen ausschließlich zentral in `Chialya/FDroid-Repository`.

## Feature-Ideen (nach der Modernisierung)
- F1 Schriftauswahl über Google Fonts (Downloadable Fonts via Play-Dienste): Auswahl/Suche in den Einstellungen, Nutzer können neue Schriften wählen ohne Neukompilieren. Gewünscht 10.12.2026.
- F2 Neues Raster 5×6 (5 Spalten × 6 Zeilen) als zusätzliche `grid-option` in `shade/res/xml/device_profiles.xml` (vorhanden: 6×6, 5×5, 4×5, 4×4, 3×3) inkl. Eintrag in der Raster-Einstellung; 3×3 entfernen. Ziel-Auswahl: 4×4, 4×5, 5×5, 5×6, 6×6. Gewünscht 10.12.2026.
- F3 Smartspace überarbeiten (offen gehalten): Tippen aufs Datum soll nicht mehr Google Kalender/fremde Apps im Chooser anbieten (`SmartspaceQsbWidget.openCalendar`). Lösung später festlegen, z. B. Tippen abschalten oder feste App. Eigenes Untermenü nur, wenn sinnvoll.
- F4 Wetter im Smartspace aus Quick Weather (`com.ominous.quickweather`, v2.8.7) statt nur Google. Machbarkeit prüfen: Quick Weather hat vermutlich keine Daten-API; möglicher Weg: dessen App-Widget im Smartspace-Bereich hosten (Smartspace-Host 1027 bindet heute fest das Google-Widget). Gewünscht 10.12.2026.
- F5 Musikanzeige im Smartspace (`amirz/unread/media/MediaListener`) zeigt nur Apps, deren Benachrichtigung eine Media-Session trägt (`hasNotification`). NewPipe geht (#151), MX Player nicht. Prüfen: Bedingung lockern (aktive Session reicht). Gemeldet 10.12.2026.
- F6 Farbe der App-Benachrichtigungspunkte wählbar (einfache Farbpalette in den Einstellungen). Heute automatisch aus Symbolfarbe (`BubbleTextView`: `IconPalette.getMutedColor(info.iconColor, 0.54f)`), bei grauen Symbolen kaum sichtbar. Gewünscht 10.12.2026.

- F7 Absturzprotokoll per Schalter in den Einstellungen ein-/ausschaltbar (`CrashLogger` nur bei aktivem Schalter), damit Nutzer bei Problemen einen Bericht erstellen können. Gewünscht 11.12.2026.
- F8 Startbildschirm-Gesten einzeln schaltbar: je ein Schalter für Doppeltippen, nach unten wischen, schnell nach oben wischen, kurz nach oben wischen und halten. Gewünscht 11.12.2026.
- F9 Smartspace-Einstellungen (ergänzt F3–F5): mehr Konfiguration, u. a. Schalter, damit nicht jede E-Mail/Nachricht im Smartspace erscheint. Gewünscht 11.12.2026.
- F10 Nach der Kotlin-Umstellung: Unterbau bereichsweise mit aktuellem AOSP-Launcher3 vergleichen und neuere Techniken übernehmen (keine Extras). Kandidaten: Seitenanzeige (zuckender Strich), App-/Symbol-Laden und Cache, Seiten-/Ordner-Animationen, Widgets, Ziehen und Ablegen. Gewünscht 12.12.2026.
- F11 Beim Start prüfen, ob Berechtigungen fehlen (z. B. Startbildschirm-Gesten nach Cache-Leeren/Beenden erzwingen), und dann eine Benachrichtigung schicken, die zur Freigabe-Anleitung führt. Texte vorher mit D abstimmen. Gewünscht 12.12.2026.
- F12 Eigenständigkeit/Altlasten-Runde nach F10 (D 12.12.2026): Shade Launcher 2 soll nicht mehr auf Launcher3-/Ur-Shade-Altlasten beruhen. AOSP nur Ideenquelle, selbst umsetzen (Konzept „AOSP-Unterbau + Shade-Schablone“ verworfen). Google-Testfunktionen und nie laufenden Code entfernen, Pakete `com.android.launcher3`/`amirz.shade` → `de.dasuku.shade2`. Bleibt: Lizenzhinweise (`NOTICE`, Dateiköpfe), Anpassung an Bildschirmgröße/Querformat.
- F13 Tablet-Ausbau (später, D 12.12.2026): Shade gezielt für Tablets ausbauen.

## Reihenfolge (Vorschlag)
1. ☑ A5 → 2. C2-Rest → 3. ☑ B2b–B2f → 4. ☑ A3, A4 → 5. ☑ B1, B3 → 6. ☑ B2a + C1 → 7. ◐ B4 Material 3. C3 sobald Absturzprotokolle vorliegen.

## Fortschritt
| Datum | Punkt | Commit | Build | Gerätetest |
|---|---|---|---|---|
| 10.12.2026 | Plan angelegt | `ad2fb4c` | – | – |
| 10.12.2026 | D1 Doku bereinigt | `1ed567b` | – | – |
| 10.12.2026 | A1, A2, A6 Aufräumen (559 Dateien) | `efa9e36` | #139 ✓ | ✓ |
| 10.12.2026 | B2 Deprecations sichtbar | `6e53bb9` | #140 ✓ | ✓ |
| 10.12.2026 | C2 getColorHints ohne Reflection | `434ff73` | #141 ✓ | ✓ |
| 10.12.2026 | C2 Schriftart über Font-Ressourcen (#142 war Test, verworfen) | `e8ab8ca` | #143 ✓ | ✗ Absturz |
| 10.12.2026 | Fix Schrift-Absturz (#144 Buildfehler) | `d1bc2bb`, `0179db1` | #145 ✓ | ✗ Absturz |
| 10.12.2026 | CrashLogger (Absturzprotokoll) | `846bdb1` | #146 ✓ | Protokoll geliefert |
| 10.12.2026 | Fix Startabsturz: androidx.core 1.13.1 | `7914ff5` | #147 ✓ | ✓ |
| 10.12.2026 | A5 androidx-Libs (#148 Kotlin-Konflikt) | `ee648d8`, `1782832` | #149 ✓ | ✓ |
| 10.12.2026 | A5 Protobuf + Nutzungsstatistik entfernt | `58abbf9` | #150 ✓ | ✓ |
| 10.12.2026 | B2c–e Handler, Parcelables, MutableInt/Long | `c1d6bd3` | #151 ✓ | ✓ |
| 10.12.2026 | Fix Doppeltippen-Sperren: direkter Dienstaufruf statt Broadcast (#152 Buildfehler) | `32fb236`, `9c9f1a5` | #153 ✓ | ✓ |
| 10.12.2026 | Eigene Namen für die zwei Bedienungshilfe-Dienste | `afcdf3a` | #154 ✓ | ✓ |
| 10.12.2026 | Unsichtbare Home-Taste (GestureService) + SYSTEM_ALERT_WINDOW entfernt | `3676552` | #155 ✓ | ✓ |
| 10.12.2026 | B2b AsyncTask ersetzt | `b8f2781` | #156 ✓ | ✓ |
| 11.12.2026 | B2f sichere Einzelfälle | `c5eb1e4` | #157 ✓ | ✓ |
| 11.12.2026 | App-Widgets wieder aktiviert | `7b7e545` | #158 ✓ | ✓ |
| 11.12.2026 | B2f Teil 2 (#159 ok, Nachbesserung) | `e1fcdf6`, `3ea9b9e` | #160 ✓ | ✓ |
| 11.12.2026 | A3 + A4 neue DSL, Java 17 | `847957a` | #161 ✓ | ✓ |
| 11.12.2026 | B1 + B3, Versionsname mit Build-Nummer | `32071c8`, `3fec059` | #162 ✓ | offen |
| 11.12.2026 | Einstellungen: „Über“ → github.com/Chialya/Shade, Spenden entfernt | `1320114` | #163 ✓ | offen |
| 11.12.2026 | Paketname de.dasuku.shade2 (#164 noch mit .debug) | `7239c6e`, `7b1c450` | #165 ✓ | offen |
| 11.12.2026 | B2a Einstellungen auf androidx | `8348811` | #166 ✓ | ✗ Absturz Auswahl-Fenster |
| 11.12.2026 | Fix B2a: AppCompat-Dialogdesign | `e47137a` | #167 ✓ | ✓ |
| 11.12.2026 | C1 neue Zurück-Geste, Einstellungs-Insets | `1fbb725` | #168 ✓ | ✓ |
| 11.12.2026 | B4 Einstellungen Material 3 | `1d21cf6` | #169 ✓ | ◐ Statusleiste weiß |
| 11.12.2026 | B4 Statusleiste, abgerundete Gruppen | `4364b7b` | #170 ✓ | ◐ Kopf leer, Lücken |
| 11.12.2026 | B4 feste Kopfzeile, Gruppen ohne Lücken | `c489e2e` | #171 ✓ | ◐ Kopf-Farbwechsel |
| 11.12.2026 | B4 Kopfzeile ohne Farbwechsel (liftOnScroll aus) | `fc8d9c7` | #172 ✓ | offen |
| 11.12.2026 | Name Shade Launcher 2/Shade 2, Anleitung Benachrichtigungszugriff | `6c81335` | #173 ✓ | offen |
| 11.12.2026 | B4 wie Android-Einstellungen (Titel, Farben, „Einstellungen“) | `fe63e48` | #174 ✓ | ◐ Startposition, Abstand unten |
| 11.12.2026 | B4 Start eingeklappt, Abstand unten | `78b04bf` | #175 ✓ | ✓ |
| 11.12.2026 | Akzent-Auswahl entfernt, Systemfarben; Abstand unten 6 dp | `46a5825` | #176 ✓ | ✓ |
| 11.12.2026 | C2 Benachrichtigungs-Wischen über Bedienungshilfe | `f2a5378` | #177 ✓ | ✓ |
| 11.12.2026 | Eintrag Startbildschirm-Gesten, Gestenliste in Bedienungshilfe (#178 Buildfehler) | `66319f3`, `6fe28c8` | #179 ✓ | ◐ Benachrichtigungspunkte falsch „An“ |
| 11.12.2026 | Freigabe-Anleitung, Zahnrad-/Info-Unterseiten, halbfette Titel, Home → Schublade | `e364386` | #185 ✓ | offen |
| 11.12.2026 | Fix Status Benachrichtigungszugriff/Gesten über offizielle APIs | `c1a87d2` | #180 ✓ | offen |
| 11.12.2026 | K1 Kotlin-Paket 1 (#196/#197 Buildfehler) | `c8a8fe6`, `d79484a`, `1e6281c` | #198 ✓ | ✗ Startabsturz |
| 12.12.2026 | Fix K1 Startabsturz FeatureFlags | `1665a7e` | #199 ✓ | ✓ |
| 12.12.2026 | K2 Kotlin-Paket 2 | `7581d76` | #200 ✓ | ✓ |
| 12.12.2026 | K3 Kotlin-Paket 3 | `613f49e` | #201 ✓ | ✓ |
| 12.12.2026 | K4 Kotlin-Paket 4 | `26f79ce` | #202 ✓ | ✓ |
| 12.12.2026 | K5 Kotlin-Paket 5 | `731057b`, `3c6ae87` | #204 ✓ | ✓ (#203 Startabsturz behoben) |
| 12.12.2026 | K6 Kotlin-Paket 6 | `12914ce`, `51f3263` | #207 ✓ | ✓ |
| 12.12.2026 | K7 Kotlin-Paket 7 | `4ab7bd1`, `9e55a5a` | #209 ✓ | ✓ |
| 12.12.2026 | K8 Kotlin-Paket 8 + B2a-Rest | `39849fa`, `c741e53` | #211 ✓ | ✓ |
| 13.12.2026 | K9 Kotlin-Paket 9 | `2fbc515` … `699abe3` | #219 ✓ | ✓ |
| 13.12.2026 | K10 Kotlin-Paket 10 | `627cc63` … | #222 ✓ | ✓ |
| 13.12.2026 | K11 Plugin-Gerüst + Java-Rest entfernt | `d646d3e` | #223 ✓ | ✓ |
| 14.12.2026 | E: Eigene F-Droid-Veröffentlichung entfernt (`tools/fdroid/`) | `dfccbe0`, `350d91e`, `6f93e24`, `c77eda2` | – | – |
