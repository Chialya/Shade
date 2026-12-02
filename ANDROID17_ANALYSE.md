# Shade – Android-17-Analyse

Ergänzt `ANDROID17_MODERNISIERUNG.md`. Stand: 2026-12-02, Branch `android17-compat`, Commit `6293fcc`.
**Es wurden keine Programmdateien geändert.** Dieses Dokument enthält nur Befunde und Empfehlungen.

---

## 1. Kurzfazit

- **Android 17 selbst ist für Shade kein Hauptproblem.** Die meisten Android-17-Änderungen greifen erst bei `targetSdk 37`. Shade zielt weit darunter.
- **Hauptprobleme sind das Alter des Projekts:** nicht reproduzierbare Build-Kette, ein Smali-Backport von System-Klassen und Accessibility-Funktionen.
- **Einzige belegte Android-17-Neuerung mit echtem Einfluss:** Der Advanced-Protection-Modus sperrt `AccessibilityService` für alle Apps, die keine Accessibility-Tools sind. Launcher zählen ausdrücklich nicht dazu. Betroffen: `GestureService` und `GlobalActionService`.
- **Ausgeliefert wird nur die Variante `shadeCustomUI`** (Release-APK heißt `Launcher3-shade-customUI-release.apk`). Quickstep, Go, AOSP-Varianten, Tests und `SecondaryDisplayLauncher` sind für Shade Ballast.
- **Größtes Laufzeitrisiko:** der Smali-Backport `android.app.prediction.*` (siehe P1-1).
- **Größtes Projektrisiko:** Der Build ist mit heutigen Werkzeugen sehr wahrscheinlich nicht lauffähig, und `targetSdk` ist widersprüchlich (siehe P0).

## 2. Methode und Grenzen

**Geprüft:**
- Quellcode und Build-Dateien des Branches (geklont und gelesen).
- Das öffentliche Release-APK von `amirzaidi/Shade` (Version 2020-09-01, `minSdk 24`, `targetSdk 29`). Alle Referenzen auf `android.*`, `com.android.internal.*` und `dalvik.*` wurden gegen das öffentliche Android-SDK (API 36) abgeglichen.
- Android-Dokumentation zu Android 17 (siehe Quellen am Ende).

**Nicht geprüft / Einschränkungen:**
- **Kein Build und kein Gerätetest.** Hier gab es kein Android-SDK. Alle Laufzeitaussagen sind deshalb Einschätzungen, keine Messungen.
- Das APK ist älter als der Branch. Es hat z. B. noch kein `QUERY_ALL_PACKAGES`. Der Scan zeigt den Code-Stand von 2020, nicht den Branch-HEAD.
- Abgleich nur gegen SDK **API 36**, nicht 37. Die offizielle Hidden-API-Liste (`hiddenapi-flags.csv`) war hier nicht abrufbar. Ob eine Nicht-SDK-Stelle unter Android 17 *blockiert* ist, muss auf dem Gerät geprüft werden (Abschnitt 6).
- Nicht analysiert: Widgets, Google-Feed bzw. Bridge-Overlay (`amirz.aidlbridge`), Notification-Dots, Icon-Packs.

## 3. Befunde

### P0 – Build und Targeting (ohne Lösung kein Test möglich)

| # | Befund | Beleg | Empfehlung |
|---|---|---|---|
| 1 | Build-Kette veraltet | AGP 3.3.3, `buildTools 28.0.3`, `compileSdk android-30`, kein Gradle-Wrapper, `jcenter()`, `lintOptions`/`dexOptions`, `JavaExec.main`, `variantFilter` | Wrapper anlegen. Auf AGP 8.x mit JDK 17 und passender Gradle-Version heben (Kompatibilitätstabelle vorher prüfen). `namespace` setzen, `buildFeatures { aidl true; buildConfig true }`, `android.nonTransitiveRClass=false` zunächst beibehalten. `jcenter()` entfernen. |
| 2 | `-Xbootclasspath/p:` mit `prebuilts/libs/framework.jar` | `build.gradle`, `allprojects` | Unter JDK 17 voraussichtlich nicht nutzbar (nicht verifiziert). Ersetzen. Der Scan zeigt, dass nur 12 Nicht-SDK-Referenzen existieren und alle aus dem Smali-Backport stammen (siehe P1-1). Nach dessen Umbau wird `framework.jar` (27 MB Binärdatei) vermutlich komplett überflüssig. |
| 3 | `targetSdk` widersprüchlich | Gradle: `33`. Manifeste: `29`. Release-APK 2020: `29`. Laut AGP-Regel gewinnt Gradle. | Effektiven Wert nach dem ersten Build mit `aapt2 dump badging` prüfen. **Empfehlung: Stufe 1 mit `targetSdk 29` bauen** (entspricht dem laufenden Release), danach gestuft anheben. Ein pauschaler Sprung auf 34/36 würde u. a. Edge-to-Edge, Receiver-Flags und Predictive-Back auslösen. |
| 4 | Protobuf-Kette alt | `protoc 3.0.0-alpha-3`, Plugin `0.8.9`, Nano-Generator | Nano-Java **einmalig generieren und einchecken**. Das entfernt Plugin und alten `protoc` aus dem Build (der `alpha-3` ist nur für x86-64 verfügbar). |
| 5 | AndroidX `1.0.0-beta01`, Jetifier an | `gradle.properties` | Auf stabile AndroidX-Versionen heben (RecyclerView, Preference, DynamicAnimation). Danach Jetifier entfernen. |
| 6 | Smali-/dex2jar-Buildschritt | `shade/smali.gradle`, `buildSrc/dex2jar` (alte asm/antlr-JARs) | Wird mit P1-1 überflüssig. |

### P1 – Laufzeitrisiken

**P1-1: Smali-Backport `android.app.prediction.*`** (28 Klassen im Release-APK)
- Die Klassen haben **dieselben Namen wie System-Klassen**. Zur Laufzeit hat bei Namensgleichheit vermutlich die Plattform-Klasse Vorrang. Dann greift Shade auf Nicht-SDK-Klassen zu (nicht auf Gerät verifiziert).
- `ShadeTracker` (über `app_launch_tracker_class`) nutzt davon nur Datenklassen: `AppTarget`, `AppTargetId`, `AppTargetEvent`, `AppPredictor.Callback`. Der System-Dienst wird in Shade **nicht** verwendet. `PredictionAppTracker` ist nur in `quickstep/res` eingebunden.
- **Alle 12 Nicht-SDK-Referenzen des APK stammen aus diesem Backport:** `ServiceManager.getService`, `ParceledListSlice`, `CloseGuard`, `UserHandle.of/getIdentifier`, `Preconditions.checkNotNull`.
- **Umbau:** eigene, reine Java-Datenklassen in einem eigenen Paket (z. B. `amirz.shade.appprediction.model`). Betroffen sind nur 3 Java-Dateien: `ShadeTracker`, `PredictionUiStateManager`, `PredictionAppTracker`. `PredictionAppTracker` für Shade löschen. Danach `shade/smali`, `smali.gradle`, `buildSrc/dex2jar` und `prebuilts/libs/framework.jar` entfernen.

**P1-2: Accessibility-Dienste unter Android 17**
- `amirz.gesture.GestureService` (Home-Button-Overlay, `TYPE_ACCESSIBILITY_OVERLAY`) und `amirz.shade.services.GlobalActionService` (Doppeltipp zum Sperren, Recents).
- Android 17: Bei aktivem Advanced Protection werden Accessibility-Rechte von Nicht-Accessibility-Tools automatisch entzogen und können nicht erteilt werden. Zusätzlich blockiert Android seit längerem das Aktivieren von Accessibility-Diensten bei Sideload-Apps (eingeschränkte Einstellungen).
- **Empfehlung:**
  - `isAccessibilityTool` **nicht** setzen (Shade ist keines).
  - Beide Funktionen als optional behandeln und sauber ausfallen lassen (kein Crash, keine Wiederholschleife).
  - Zustand per `AdvancedProtectionManager` erkennen und in den Einstellungen erklären.
  - `canRetrieveWindowContent="true"` und `flagRetrieveInteractiveWindows` in `gesture_service_config.xml` prüfen und wenn möglich entfernen.
  - README um den Hinweis „eingeschränkte Einstellungen erlauben“ ergänzen.

**P1-3: Reflection auf Nicht-SDK-Stellen** (alle in `try/catch`, also eher stiller Funktionsverlust als Absturz)

| Stelle | Wirkung | Empfehlung |
|---|---|---|
| `ShadeFont`: `Typeface.sSystemFontMap` (`setAccessible`) | Systemweiter Schrift-Austausch ist auf neuen Android-Versionen voraussichtlich wirkungslos. Zusätzlich gilt ab `targetSdk 37` ein Änderungsverbot für `static final`-Felder. | Reflection entfernen. `ShadeFont.getTypeface()` (Asset-Schrift pro View) existiert bereits und ist SDK-konform. |
| `StatusBarTouchController`: `StatusBarManager.expandNotificationsPanel` | Wischgeste für Benachrichtigungen kann ausfallen. | Fallback über `GlobalActionService` (`GLOBAL_ACTION_NOTIFICATIONS`), sofern Accessibility verfügbar ist. |
| `WallpaperManagerCompatVOMR1`: `WallpaperColors.getColorHints` | In SDK 36 öffentlich. Reflection unnötig. | Direkter Aufruf mit `SDK_INT`-Prüfung. |
| `Utilities.getSystemProperty` (`SystemProperties`) | Fängt Fehler, Fallback ist Standardwert. | Nur für `isBootCompleted`. Durch `UserManager.isUserUnlocked()` ersetzen oder entfernen. |

**P1-4: App-Speicherlimits (Android 17, gilt für alle Apps)**
- Android 17 begrenzt den Speicher pro App nach Gesamt-RAM. Betroffene Prozesse enden mit `REASON_OTHER` und `MemoryLimiter:AnonSwap`.
- Ein Launcher mit Icon-Cache, Widgets und Hintergrundbildern ist dafür ein plausibler Kandidat. `largeHeap` ist nur ab `sw720dp` aktiv. Nur testen, keine Änderung nötig, solange kein Problem auftritt.

### P2 – Aufräumen und kleine Punkte

- **Manifest `exported`:** In der Shade-Variante sind alle Komponenten mit Intent-Filter explizit `exported` gesetzt. Kein Handlungsbedarf. (Das Basis-Manifest der AOSP-Variante hat es bei `Launcher` nicht, wird aber für Shade per `tools:node="remove"` entfernt.)
- **PendingIntents:** Beide gefundenen (`ShadeRestarter`, `FirstScreenBroadcast`) nutzen bereits `FLAG_IMMUTABLE`. Kein Handlungsbedarf.
- **`READ_DEVICE_CONFIG`:** Signatur-Berechtigung, wird nie erteilt, `DeviceConfig` wird nicht genutzt. Entfernen.
- **`READ_EXTERNAL_STORAGE`:** Wird nur im Pfad für alte Android-Versionen (`WallpaperManagerCompatVL`) gebraucht. Vor dem Entfernen testen.
- **Backup:** Es gibt nur `fullBackupContent`. Ab `targetSdk 31` zusätzlich `dataExtractionRules` anlegen (erst bei Anhebung von `targetSdk`).
- **`registerReceiver` ohne Export-Flag:** Ab `targetSdk 34` Pflicht für Nicht-System-Broadcasts (u. a. `DeveloperOptionsFragment`). Erst relevant bei Anhebung.
- **`QUERY_ALL_PACKAGES` und `<queries>`:** Ab `targetSdk 30` nötig. Bei Stufe 1 (`targetSdk 29`) wirkungslos, aber unschädlich.

## 4. Entfernen oder umbauen: Entscheidungsliste

Alles hier ist für die Shade-Variante **voraussichtlich ungenutzt**. Vor dem Löschen jeweils per Build bestätigen.

| Komponente | Aktion | Risiko |
|---|---|---|
| `shade/smali`, `smali.gradle`, `buildSrc/dex2jar` | Durch Java-Datenklassen ersetzen (P1-1) | mittel |
| `prebuilts/libs/framework.jar` | Nach P1-1 entfernen | mittel |
| `quickstep/`, `go/`, `prebuilts/quickstep` | Entfernen, zusammen mit den Flavors `aosp`, `l3go`, `withQuickstep*`, `withoutQuickstep`. Shade enthielt Quickstep nie (`customUI`). | niedrig |
| `SecondaryDisplayLauncher/`, `tests/`, `robolectric_tests/`, alte `androidTest`-Abhängigkeiten | Entfernen | niedrig |
| `Android.bp`, `Android.mk`, `CleanSpec.mk`, `OWNERS`, `PREUPLOAD.cfg`, `fill_screens.py`, `print_db.py` | Entfernen (AOSP- bzw. Hilfsdateien) | niedrig |
| Top-Level `src_ui_overrides/`, `src_flags/` | Prüfen, ob nur von entfernten Flavors genutzt | niedrig |
| `NOTICE`, Lizenzköpfe | **Behalten** | – |

Hinweis zur Regel „Keine Entfernung von Quickstep“ im ersten Dokument: Das betrifft keine Shade-Funktion, weil das Release nie Quickstep enthielt. Die Regel sollte entsprechend präzisiert werden.

## 5. Empfohlene Reihenfolge

1. **Referenz-Build** mit alter Toolchain versuchen oder Fehler dokumentieren. Parallel `targetSdk` klären.
2. **Build-Kette modernisieren** (P0-1, 4, 5) mit `targetSdk 29`, bis ein APK entsteht. Danach ein Test-APK auf Android 17.
3. **Smali-Backport durch Java ersetzen** (P1-1), danach `framework.jar` und Boot-Classpath entfernen.
4. **Reflection bereinigen** (P1-3) und `READ_DEVICE_CONFIG` entfernen.
5. **Accessibility sauber degradieren** (P1-2).
6. **Ballast löschen** (Abschnitt 4).
7. **Erst danach** `targetSdk` stufenweise anheben (33, dann 34 und höher) mit eigener Checkliste.

## 6. Test-Checkliste Android 17

```bash
adb install -r app-shade-customUI-debug.apk
adb shell dumpsys package amirz.shade | grep -E "targetSdk|versionName"
adb logcat -s hiddenapi:* AndroidRuntime:E | grep -i -E "shade|hiddenapi"
adb shell am memory-limiter status
```

- In `ShadeProcessInitializer` testweise `StrictMode.VmPolicy.Builder().detectNonSdkApiUsage()` aktivieren. Das liefert die verbindliche Liste der blockierten Nicht-SDK-Zugriffe.
- Funktionen: Standard-Launcher setzen, Neustart, Homescreen/Drawer, Ordner, Widgets (hinzufügen und wiederherstellen), Shortcuts (Pin-Dialog), Notification-Dots, Icon-Packs, App-Vorschläge, Hintergrund und Farben, Gesten, Doppeltipp, Feed-Overlay, Backup/Restore.
- Zusätzlich mit aktiviertem Advanced Protection und mit Sideload-Installation testen (Accessibility-Verhalten).

## 7. Offene Punkte

- Ist `targetSdk 33` im Branch gewollt oder ein Nebeneffekt? Wann und von wem wurde er gesetzt?
- Welche Android-Versionen sollen unterstützt werden? Aktuell `minSdk 24`.
- Verteilung: nur Sideload/GitHub oder auch Play Store? Der Play Store verlangt aktuelle `targetSdk`-Werte, Sideload nicht.

## Quellen

- Android 17: [Verhaltensänderungen für alle Apps](https://developer.android.com/about/versions/17/behavior-changes-all)
- Android 17: [Verhaltensänderungen bei `targetSdk 17`](https://developer.android.com/about/versions/17/behavior-changes-17)
- Android 17: [Migrationsleitfaden](https://developer.android.com/about/versions/17/migration)
- Android 16: [Nicht-SDK-Listen](https://developer.android.com/about/versions/16/changes/non-sdk-16)
- Android 17 Advanced Protection und Accessibility: [The Hacker News (03/2026)](https://thehackernews.com/2026/03/android-17-blocks-non-accessibility.html) und [The Hacker News (10/2026)](https://thehackernews.com/2026/10/android-17-advanced-protection-locks.html)
