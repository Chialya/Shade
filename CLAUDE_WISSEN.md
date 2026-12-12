# Shade – Projektwissen und Erledigtes

Ergänzung zu `CLAUDE_PLAN.md`: technisches Wissen, das für künftige Entscheidungen nötig ist, und Kurzliste der erledigten Arbeiten. Ältere ausführliche Berichte (ChatGPT-Zeit) sind nur noch in der Git-Historie (bis Commit `ad2fb4c`: `CLAUDE_STATUS.md`, `CLAUDE_BESTANDSAUFNAHME.md`, `CLAUDE_MODERNISIERUNG.md`).

## Build und CI
- Einzige Variante: Flavors `shade` + `customUI`. Quellen: `src`, `src_plugins`, `shade/src`, `shade/src_flags`, `src_shortcuts_overrides`, `shade/src_ui_overrides`, `iconloaderlib` (`src`, `src_full_lib`).
- CI installiert `platforms;android-37.0` und verlinkt es als `platforms/android-37` – funktioniert, nicht beiläufig ändern.
- R8/D8 9.2.14 über Top-Level-`settings.gradle`. Kein Protobuf mehr (seit `58abbf9`).
- Signatur: DSK-Schlüssel über Secrets (`DSK_SIGNING`, Alias `synocourier`), Zertifikats-SHA-256 `76bc7f61a977a22de4a1d93231832674ea04a53fb705420305596655ce10808a`. Secrets nie auslesen oder ausgeben. App-ID (`amirz.shade`, Debug `.debug`), Signing und CI-Workflow nur mit ausdrücklicher Freigabe ändern.
- Stabiler Rückfallpunkt: Tag/Branch `android17-stable-build60` (`8938864`).
- Erfolg erst melden, wenn der CI-Lauf genau dieses Commits grün ist. Buildnummer per `gh api .../actions/runs` ermitteln.
- Javac zeigt Deprecations in App und `iconloaderlib` einzeln (`-Xlint:deprecation`); Zählung: `grep -c 'warning: \[deprecation\]'` im CI-Log.

## Architektur-Wissen
- **HOME-Fix (#110):** Das Build-Type-Manifest brachte `com.android.launcher3.Launcher` als zweite HOME-Aktivität ein → Absturz als Standard-Launcher. Lösung: `shade/AndroidManifest-variant.xml` für `shadeCustomUIDebug/Release` (in `shade/shade.gradle`). Nicht entfernen.
- **Widget-Hosts:** 1024 = Homescreen-Widgets (seit `7b7e545` wieder aktiv; Custom-/Plugin-Widgets und Widget-Restore aus Backups bleiben entfernt); 1026 = AOSP-Suchwidget (in Shade nicht genutzt); 1027 = Smartspace (eigener `QsbWidgetHost`, Bindung über `BIND_APPWIDGET`). Änderungen an 1024 dürfen 1027 nie berühren.
- **Muss bleiben:** `QsbContainerView`, `QsbWidgetHostView`, `NavigableAppWidgetHostView`, `AppWidgetResizeFrame.getWidgetSizeRanges` (Smartspace), `WidgetsBottomSheet`/`BaseWidgetSheet` (App-Info-Sheet), Pin-Shortcut-Pfad (`AddItemActivity`, `WidgetCell`, `WidgetPreviewLoader`, `PendingAddShortcutInfo`), `OptionsPopupView`, `WidgetsFullSheet` (Widget- und Verknüpfungsliste).
- `GO_DISABLE_WIDGETS` ist kein geeigneter Schalter (blendet auch Deep Shortcuts aus).
- Legacy-Shortcuts (`CREATE_SHORTCUT`) sind nur über die Verknüpfungsliste erreichbar.
- Kompatibilitäts-Basisklassen (`LauncherAppsCompatVL/VO`, `UserManagerCompatVNMr1`, `AppWidgetManagerCompatVL`) sind abstrakte Zwischenklassen; Zusammenlegen wäre Refactoring.
- **Kalender-Icon:** `ThirdPartyIconProvider.getSystemStateForPackage` hängt für den Kalender den aktuellen Tag an, sonst bleibt nach verpasstem `DATE_CHANGED` das Icon vom Vortag im Cache.
- Schriftart: `ShadeFont` legt bei Google Sans das Overlay `ShadeFontGoogleSans` (nur `android:fontFamily`) auf, auch in `ShadeLauncher.setTheme`. Keine `?attr/...`-Referenzen für Schriften in Layouts: in Kontexten ohne Overlay (Smartspace/QSB, Rastervorschau) unaufgelöst → Absturz (#143).
- androidx.core ≥1.2 nötig für Font-Familien (1.1.0 nutzt blockierte Reflection, Absturz #143–#146 in `DoubleShadowTextView`/AppCompat). Versionen in `gradle.properties` (`ANDROIDX_*`); `kotlin-bom` in `build.gradle` gegen doppelte kotlin-stdlib-Klassen.
- Absturzprotokolle: `CrashLogger` (in `ShadeLauncher`) → Downloads/`shade-crash-*.txt`.
- Doppeltippen-Sperren/Recents: `GlobalActionService` (Bedienungshilfe, läuft im Launcher-Prozess) wird direkt über statische Methoden aufgerufen (`lockScreen`, `openRecents`); Broadcast-Weg kam unter Android 17 nicht an. Nutzer muss „Eingeschränkte Einstellungen zulassen“ und den Dienst einschalten. Einziger Bedienungshilfe-Eintrag „Shade 2: Startbildschirm-Gesten“ (Sperren, Recents, seit C2-Fix auch Benachrichtigungen per Wischen; Home-Tasten-Dienst entfernt, #155). Das „Kurzbefehl“-Untermenü baut Android selbst ein.
- Eingeschränkte Einstellungen (Benachrichtigungszugriff, Bedienungshilfe) bei Installation per Dateimanager: Das Drei-Punkte-Menü „Eingeschränkte Einstellungen zulassen“ in der App-Info erscheint erst, nachdem Android das Einschalten einmal blockiert hat (vermutlich nur zeitlich begrenzt), egal ob die App-Info aus Shade oder aus den Android-Einstellungen geöffnet wird. Normale Apps können nicht abfragen, ob es freigegeben ist.
- Theme folgt dem System-Nachtmodus (seit #117/#137, keine eigene Einstellung mehr).
- Predictive Back seit `1fbb725` (#168) an: Launcher nutzt OnBackInvokedCallback, nicht `onBackPressed`; `onKeyPreIme` KEYCODE_BACK kommt nicht mehr, wenn die Tastatur offen ist (Ersatz in `ExtendedEditText`).

## Bekannte harmlose Reste
- Ungenutzte Übersetzungsstrings: `feed_provider`, `dock_search`, `needs_usage_access`, `msg_missing_usage_access`, `all_apps_prediction_tip`, `all_apps_label`, `app_info_icon_pack(_none)`, `device_theme_*`.
- Auf Geräten gespeicherte Altwerte: `pref_feed_provider`, `pref_enable_minus_one`, `pref_dock_search`, `pref_predictions`, `pref_device_theme`.
- `CONTAINER_PREDICTION` bewusst erhalten.
- Kleinere Warnungen: `iconloaderlib` (`getDrawableForDensity`, `GET_UNINSTALLED_PACKAGES`), fehlender Standardwert einer `folder_name`-Ressource.

## Erledigt (Kurzliste)
| Thema | Commit | Build |
|---|---|---|
| Toolchain AGP 9.1.1 / Gradle 9.3.1 / SDK 37, R8 9.2.14, Gradle-Warnungen (AP4a–AP11) | div. | #72–#100 |
| AP13a/AP14a/AP15a API-Anpassungen | div. | #104–#106 |
| AP18 App-Vorschläge entfernt | `798fcb0` | #108 |
| AP19 Icon-Packs entfernt | `8071165` | #109 |
| HOME-Fix | `9802ca4` | #110 |
| Feed entfernt | `452f7a2` | #112 |
| Dock-/Home-Suche entfernt | `377a3f2` | #113 |
| Android-Versionszweige Teil 1–6 | `e8a2df0` … `0a84eed` | #116–#122 |
| Icon-Form: Original-Icons zurückgenommen | `bd45e1f` | #122 |
| MetadataExtractor | `66abed6` | #123 |
| Widgets Stufe 1 + UI-Reste | `4014a1d`, `884db38` | #124–#125 |
| Widgets Stufe 2a | `2f62942`, `479483f` | #126–#127 |
| Widgets wieder aktiviert (Nutzerwunsch; nur die Dock-Suchleiste sollte weg) | `7b7e545` | #158 |
| AP16 iconloaderlib-Deprecations | `a4e3255` | #128 |
| Kalender-Icon-Fix | `9a68e79` | #129 |
| PackageManager-Bereinigung | `c1f2f10`, `26cffe8` | #132 |
| AP20 K1 Device-Theme entfernt | `8ef5535` | #137 |
| AP20 W1 AppWidgetManagerCompatVL | `772b95e` | #138 |
| Aufräumen A1/A2/A6 (Smali, Varianten, Person-Stub) | `efa9e36` | #139 |
| B2 Deprecations sichtbar; C2 getColorHints, Schriftart | `6e53bb9`, `434ff73`, `e8ab8ca`, `0179db1`, `846bdb1`, `7914ff5` | #140–#147 |
| A5 androidx-Bibliotheken | `ee648d8`, `1782832` | #149 |
| A5 Protobuf-nano + tote Nutzungsstatistik (UserEventDispatcher, StatsLogManager, dumpsys --proto) entfernt | `58abbf9` | #150 |
| B2f sichere 1:1-Ersetzungen (31 Dateien) | `c5eb1e4` | #157 |
| B2b AsyncTask → Executors (THREAD_POOL/MODEL/MAIN) | `b8f2781` | #156 |
| B2c–e Handler mit Looper, typsichere Parcelables, MutableInt/Long ersetzt | `c1d6bd3` | #151 |

Gerätetests bestätigt bis #156 (#142–#146, #148 verworfen).
- Kotlin-Prüfung ohne Build (Container ohne Android-SDK, Google-Maven gesperrt): kotlinc 2.2.10 (GitHub-Release) + Robolectric `android-all` (Maven Central) als android.jar + selbstgeschriebene androidx/material-Stubs + generierte R/BuildConfig; alle Quellordner zusammen kompilieren. Danach javac über die Java-Quellen mit den Kotlin-Klassen im Klassenpfad und Fehler mit dem Stand vorher vergleichen (nur neue Fehler zählen).
