# Shade – Projektwissen und Erledigtes

Ergänzung zu `AGENTS_STATUS.md`: technisches Wissen, das für künftige Entscheidungen nötig ist, und Kurzliste der erledigten Arbeiten. CI/Signatur/Release siehe `AGENTS_CI.md`. Ältere ausführliche Berichte (ChatGPT-Zeit) sind nur noch in der Git-Historie (bis Commit `ad2fb4c`: `CLAUDE_STATUS.md`, `CLAUDE_BESTANDSAUFNAHME.md`, `CLAUDE_MODERNISIERUNG.md`).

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

## Kotlin-Umstellung (abgeschlossen, Build #223)
Regeln Java↔Kotlin: Getter als Kotlin-Property übersetzen (Kotlin-Aufrufer nutzen `.looper` usw.); Java-Parameter, die null sein können, nullable lassen; Companion-Mitglieder in Kotlin nicht über Unterklassen erreichbar (`BaseFlags.X` statt `FeatureFlags.X`). Java-Aufrufe brauchen `@JvmStatic`/`@JvmField`/`const`; erweiterte Klassen `open`; Verschachtelte Fragment-Klassen behalten ihren Namen (XML/Proguard). Lokale Prüfung ohne SDK: kotlinc + javac gegen Robolectric android-all + eigene androidx-Stubs, Fehlerliste mit Stand vorher vergleichen. Werte aus Java-Gettern, die im Konstruktor gespeichert werden, nullable typisieren (Absturz #203). Kein `object` von Java-Klassen, deren Konstruktor wirft (BaseFlags → Absturz #198). Kotlin-`protected` ist nicht paketweit: Zugriff aus Nachbarklassen über `internal`-Brücken (z. B. `BaseIconCache.iconDb`) oder public. Interface-Parameter `List<X>` in Kotlin werden für Java zu `List<? extends X>` → für Java-Implementierer `MutableList` nehmen. Java-Getter `isEmpty()` von Kotlin-Klassen bleibt Funktion. Stubs für Kotlin-Bibliotheken (androidx.activity) nur als Kotlin, sonst täuscht die lokale Prüfung.
Nested Klassen aus Java-Oberklassen sind in Kotlin nicht über Unterklassen erreichbar (`BaseDragLayer.LayoutParams` statt `DragLayer.LayoutParams`). JVM-Namenskonflikte (Property + gleichnamige Funktion) über private `m…`-Felder lösen.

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
| Widgets wieder aktiviert (Nutzerwunsch) | `7b7e545` | #158 |
| AP20 K1 Device-Theme entfernt | `8ef5535` | #137 |
| Aufräumen A1/A2/A6 (Smali, Varianten, Person-Stub) | `efa9e36` | #139 |
| A5 androidx-Bibliotheken | `ee648d8`, `1782832` | #149 |
| A5 Protobuf-nano + tote Nutzungsstatistik entfernt | `58abbf9` | #150 |
| B4 Einstellungen Material 3 (Design, Karten, Übergänge) | div. | #169–#192 |
| A7 App-Größe (R8 + shrinkResources im debug-Build) | div. | #193–#194 |
| K1–K11 Kotlin-Umstellung komplett abgeschlossen | div. | #198–#223 |

Gerätetests bestätigt bis #223.
