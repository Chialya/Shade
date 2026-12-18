# Shade – Projektwissen und Erledigtes

Technisches Wissen für künftige Entscheidungen. CI/Signatur/Release siehe `AGENTS_CI.md`.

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

## Erledigt
- Modernisierung (AGP 9.1.1, Gradle 9.3.1, SDK 37), Altlasten-Entfernung (Vorschläge, Icon-Packs, Feed, Suche, Versionszweige, Protobuf), Material-3-Einstellungen, App-Größe, Kotlin-Umstellung (keine Java-Dateien mehr). Details und Commits im Git-Log. Gerätetests bestätigt bis #223.
