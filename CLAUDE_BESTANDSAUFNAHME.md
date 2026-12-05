# Shade – Bestandsaufnahme zur Quelltextmodernisierung

Stand: 2026-12-05 (erstmals 2026-12-02) · Branch `claude/source-modernization` · Basis `89388647c` (Build 60)
Auftrag: `CLAUDE_MODERNISIERUNG.md`, Abschnitt 3 und 4.

## Aktualisierung 2026-12-03 (bitte zuerst lesen)

### a) Status der Arbeitspakete

| AP | Status |
|---|---|
| **AP1** Backup-Regeln Android 12+ | **Umgesetzt**, Commit `45d6620`. Drei Dateien, +16 Zeilen: neue `res/xml/data_extraction_rules.xml` (gleiche Einträge wie `backupscheme.xml`, je für `cloud-backup` und `device-transfer`), je eine Zeile `android:dataExtractionRules` in `AndroidManifest-common.xml` und `shade/AndroidManifest.xml`. **CI:** erfolgreich, der Commit ist in Build #72 enthalten. **Gerätetest offen** (Backup auf Android 12+). Die Manifeste `AndroidManifest.xml`, `go/` und `quickstep/` habe ich nicht angefasst. Sie sollen das Attribut über das Main-Manifest erben (`build.gradle:119`). Das ist eine Annahme aus der Konfiguration. |
| **AP6** SDK-Umstellung | **Umgesetzt**, Commit `a9eb892` (nur `build.gradle` und `iconloaderlib/build.gradle`, +6 −6 Zeilen). `minSdkVersion` und `targetSdkVersion` jetzt überall 37: `defaultConfig` (24/33 → 37/37), die Flavors `withQuickstep` und `withQuickstepIconRecents` (`minSdk` 28 → 37) und `IconLoader` (24/29 → 37/37). Die `uses-sdk`-Altwerte in den Manifesten sind unverändert (AGP ignoriert sie, Bereinigung in AP3). **CI:** erfolgreich, enthalten in Build #76; dass `targetSdk 37` baut, ist damit belegt. **Gerätetest offen.** |
| **AP6b** | **Umgesetzt**, Commit `f233832`. Eine Zeile: `GlobalActionService.java:53` registriert `mSleepReceiver` jetzt mit `Context.RECEIVER_NOT_EXPORTED`. Diff geprüft, keine Nebenänderung. **CI:** erfolgreich, enthalten in Build #80. **Gerätetest offen** (Accessibility-Dienst aktivieren, Doppeltipp-Sperre und Recents). |
| **AP7a** | **Umgesetzt**, Commits `5241665` bis `c3b3782`: `fullBackupContent` aus den drei Manifesten entfernt, `res/xml/backupscheme.xml` gelöscht, beide Quellkopien von `WallpaperManagerCompatVL` entfernt, beide Factories auf `WallpaperManagerCompatVOMR1` umgestellt und den Manifest-Service `ColorExtractionService` entfernt. **CI-Build erfolgreich (Build 72); Gerätetest teilweise erfolgt. Widgets und Benutzerprofile noch offen.** |
| AP2, AP3, AP7b, AP7c | Nicht begonnen, keine Freigabe. AP4: nur AP4a umgesetzt (siehe unten), Jetifier offen. **AP5:** in Bearbeitung, Ergebnis im Abschnitt AP5 am Ende. |

### b) Verbindliche, zuletzt bestätigte Vorgabe des Nutzers (2026-12-03)

- **minSdk 37 und targetSdk 37.** Android 17 (API 37) ist die Mindestversion. Android 16 und ältere Versionen werden ausdrücklich nicht mehr unterstützt.
- **compileSdk 37** bleibt bestehen. Alle App-Varianten des Forks müssen die Mindestversion 37 erhalten; keine Quickstep-/Go-/AOSP-Variante darf weiterhin ältere Android-Versionen unterstützen.
- Diese Entscheidung ersetzt die zwischenzeitliche Überlegung `minSdk 36` vollständig und überholt die ursprünglichen Werte `minSdk 24` / `targetSdk 33`.
- Die Änderung von `minSdk` und `targetSdk` auf 37 war ausdrücklich freigegeben und ist als eng begrenztes Paket umgesetzt (AP6, Commit `a9eb892`). Der CI-Build ist erfolgreich (Build #76); der Gerätetest ist offen.
- Die Verteilung bleibt vorerst Sideload (kein Play Store).

### c) Folgen der Zielversion `targetSdk 37`

- `targetSdk` wird direkt auf 37 gesetzt; ein Zwischenstopp bei 36 ist nicht vorgesehen.
- Die Änderungen für targetSdk 36 bleiben relevant, soweit sie auch bei targetSdk 37 gelten. Zusätzlich müssen die Android-17-spezifischen Verhaltensänderungen geprüft werden.
- Bei `targetSdk 36` greifen laut [Behavior changes: apps targeting Android 16](https://developer.android.com/about/versions/16/behavior-changes-16):
  - **Edge-to-Edge** erzwungen, das Opt-out `windowOptOutEdgeToEdgeEnforcement` ist wirkungslos. Der Launcher selbst dürfte klarkommen, die Einstellungsscreens (`ShadeSettings`) müssen geprüft werden. Das kann das Design sichtbar berühren.
  - **Predictive Back** standardmäßig an: `onBackPressed()` wird nicht mehr aufgerufen, `KEYCODE_BACK` nicht mehr verteilt. `onBackPressed()` kommt 14-mal in den Shade-Quellen vor (u. a. `Launcher.java`, `Folder.java`, `ShadeLauncherCallbacks.java`, `ShadeSettings.java`). `enableOnBackInvokedCallback` ist in keinem Manifest gesetzt. Entweder auf `OnBackInvokedCallback` umbauen oder vorübergehend `android:enableOnBackInvokedCallback="false"` setzen.
  - **Große Bildschirme (smallest width ≥ 600 dp):** `screenOrientation`, `resizeableActivity` und Seitenverhältnis-Vorgaben werden ignoriert. Kann u. a. die Rotationssperre des Launchers auf Tablets und Foldables betreffen (nicht geprüft).
  - `elegantTextHeight` wird ignoriert, die geänderte Ausführung von `scheduleAtFixedRate` ist vermutlich unkritisch.
- Zusätzlich greifen die Änderungen von `targetSdk 34` und `35` (z. B. Export-Flags für `registerReceiver`; Prüfung der Aufrufstellen in Abschnitt 6 und Befund A2). **Die Regeln selbst habe ich nicht im Wortlaut gegen die Dokumentation geprüft**, sondern aus dem Gedächtnis. Vor der Umsetzung nachprüfen.
- Für `targetSdk 37` (Android 17) gelten weitere Änderungen ([Behavior changes: apps targeting Android 17](https://developer.android.com/about/versions/17/behavior-changes-17)). Sie sind noch nicht im Detail bewertet.

### d) Umfang der Kompatibilitäts-Altlasten unterhalb API 37 (gezählt im Quelltext der Shade-Quellen)

- **59** Stellen mit `SDK_INT` bzw. `VERSION_CODES` in 25 Dateien (u. a. `Utilities.java` 6, `BaseIconFactory.java` 6, `FloatingIconView.java` 3)
- **81** Nutzungen der `ATLEAST_*`-Konstanten (definiert in `Utilities.java:100-111`)
- **44** `@TargetApi`/`@RequiresApi`
- **Compat-Klassen:** `LauncherAppsCompatVL/VO/VQ`, `UserManagerCompatVNMr1/VP`, `AppWidgetManagerCompatVL/VO`, `PackageInstallerCompatVL` sowie `WallpaperManagerCompatVL` und `WallpaperManagerCompatVOMR1`. Mit `WallpaperManagerCompatVL` entfällt auch der Manifest-Service `ColorExtractionService`.
- **16 versionierte Ressourcenordner:** u. a. `res/values-v22/v26/v28/v29`, `res/drawable-v24/v26/v28`, `res/animator-v23`, `res/color-v24`, `shade/res/values-v22/v23/v26/v28/v29`, `iconloaderlib/res/drawable-v26`. Dazu das Bool `atleast_p` (`shade/res/values*/bools.xml`).
- **`minSdk`-Stellen:** `build.gradle:29` (28 in den Flavors Zeile 94 und 100) und `iconloaderlib/build.gradle:10`.
- **Backup:** `backupscheme.xml` und `fullBackupContent` werden bei `minSdk 37` überflüssig und können entfallen (Android 12+ liest nur `data_extraction_rules.xml`).
- Die Quickstep-/Go-/AOSP-Flavors haben eigene `minSdk`-Werte. Alle Varianten müssen auf `minSdk 37` angehoben werden; Android 16 und älter sind kein Unterstützungsziel.

## 0. Grenzen dieser Prüfung

- **Lokaler Build nicht möglich.** In der Claude-Arbeitsumgebung fehlen das Android-SDK 37 und Zugriff auf Google-Maven. CI-Builds und deren Protokolle wurden später über den GitHub-Zugriff geprüft; siehe AP5 am Ende.
- **Gradle-Deprecations:** Die Jobprotokolle von Build #80 und #81 wurden inzwischen ausgewertet. Sichtbar ist die Sammelmeldung zur Gradle-10-Kompatibilität, aber keine Einzelwarnung, da `--warning-mode all` fehlt. Die Einzelursachen bleiben offen (siehe Abschnitt 5 und AP5 am Ende).
- **Statische Prüfung:** Quelltext, Manifeste, Gradle-Dateien, Diff `6293fcc..89388647c` und ein Klassenabgleich aller `android.*`-Imports der Shade-Source-Sets gegen das öffentliche SDK 36 (SDK 37 lag mir nicht vor).
- **CI-Hinweis (historischer Stand):** Der Workflow wurde inzwischen so verwendet, dass Builds für `claude/source-modernization` vorliegen. Er baut weiterhin ausschließlich `assembleShadeCustomUIDebug`; die in AP5 dokumentierten Runs #80 und #81 wurden ausgewertet.

## 1. Nachweislich fehlerhaft oder inkompatibel

**Keine zur Laufzeit nachweislich kaputte Stelle gefunden** (Build 60 baut und installiert, aber ohne `targetSdk 37`). Ob etwas zur Laufzeit unter Android 17 bricht, ist ohne Gerätetest nicht belegbar (siehe Abschnitt 4).

Eine Abweichung zwischen Absicht und tatsächlichem Verhalten (A1) und ein zu erwartender Absturz bei `targetSdk 37` (A2) sind belegt bzw. abgeleitet:

| ID | Befund | Beleg | Risiko | Kleinste Korrektur | Seiteneffekt | Nachweis | Prio |
|---|---|---|---|---|---|---|---|
| A1 | **[AP1 umgesetzt, `45d6620`, CI grün (#72), Gerätetest offen]** **Backup-Regeln greifen auf Android 12+ nicht.** Das Manifest nutzt nur `android:fullBackupContent`. Bei `targetSdk 33` verwendet Android 12+ stattdessen `android:dataExtractionRules`. Ist es nicht gesetzt, gilt die Standard-Sicherung der gesamten App-Daten. | `shade/AndroidManifest.xml:64-66`, `AndroidManifest-common.xml:73-75`, `res/xml/backupscheme.xml` (nur `launcher.db`, Prefs, `downgrade_schema.json`), kein `dataExtractionRules` im Repo. Dokumentation: [developer.android.com/identity/data/autobackup](https://developer.android.com/identity/data/autobackup) | mittel: Icon-Cache-DB und weitere Dateien landen im Backup, der Umfang entspricht nicht der Absicht von `LauncherBackupAgent` | Neue Datei `res/xml/data_extraction_rules.xml` mit denselben `include`-Einträgen für `cloud-backup` und `device-transfer`, Attribut im Manifest ergänzen | Ändert den Backup-Umfang auf Android 12+ (Absicht von Upstream wird wiederhergestellt) | Gerät: `adb shell bmgr`-Lauf bzw. Geräteübertragung, plus CI-Build | mittel |
| A2 | **Absturz bei `targetSdk 37` (aus Dokumentation abgeleitet, nicht auf dem Gerät belegt).** `GlobalActionService` registriert einen Receiver für die **eigenen** Aktionen `SLEEP` und `RECENTS` ohne Export-Flag. Ab `targetSdk 34` verlangt Android bei Nicht-System-Broadcasts `RECEIVER_EXPORTED` oder `RECEIVER_NOT_EXPORTED`, sonst `SecurityException`. | `shade/src/amirz/shade/services/GlobalActionService.java:46-47, 53` (`registerReceiver(mSleepReceiver, mSleepFilter, PERM, new Handler())`). Absender ist die App selbst: `shade/src/amirz/shade/sleep/WorkspaceSleepListener.java:42` (`sendBroadcast(new Intent(SLEEP), PERM)`). | hoch, sobald der Accessibility-Dienst startet (Doppeltipp-Sperren, Recents). Der Dienst ist nur aktiv, wenn der Nutzer ihn eingeschaltet hat. | Flag `Context.RECEIVER_NOT_EXPORTED` als fünften Parameter ergänzen. Die Berechtigung `PERM` bleibt. | Keine, da nur die eigene App sendet. Ein Fremdabsender wäre damit ausgeschlossen, war aber durch `PERM` (Signatur) ohnehin nicht möglich. | CI-Build; Gerät: Dienst aktivieren, Doppeltipp-Sperre auslösen | **hoch — [AP6b umgesetzt, `f233832`, CI grün (#80), Gerätetest offen]** |

## 2. Technisch veraltet, aktuell funktionsfähig

| ID | Befund und Beleg | Risiko bei Nichtänderung | Kleinste Korrektur | Seiteneffekt / Nachweis | Prio |
|---|---|---|---|---|---|
| B1 | **Alte Variant-/DSL-Reste.** `build.gradle:19-20` (`compileSdkVersion`, `buildToolsVersion`), `build.gradle:65` und `iconloaderlib/build.gradle:24` (`lintOptions`), `shade/shade.gradle:50` (`dexOptions`, wirkungslos), `shade/shade.gradle:5-13` (`applicationVariants.all` mit `versionNameOverride`/`versionCodeOverride`), `gradle.properties:9-10` (`android.newDsl=false`) | AGP/Gradle-Zukunftsversionen können diese APIs entfernen. Heute kein Fehler. | In einem Paket nur die einfachen Ersetzungen: `lint {}`, `compileSdk`, `dexOptions` entfernen. Die `applicationVariants`-Migration getrennt und erst nach Freigabe. | Build muss grün bleiben; Nachweis: CI-Debug-Build | niedrig |
| B2 | **Smali-Task-Verdrahtung nur für Debug.** `shade/smali.gradle:17` hängt die Abhängigkeit hart an `extractIncludeShadeCustomUIDebugProto`. Release und weitere Varianten sind nicht abgedeckt. Zusätzlich laufen `mkdirs`/`eachDirRecurse` und dynamische Task-Namen zur Konfigurationszeit (`smali.gradle:3-5, 30-34`). | **Die Release-Variante wurde nie gebaut** (CI baut nur Debug), also ist unklar, ob sie mit der gleichen Task-Validierung scheitert. Das ist eine Vermutung, kein Nachweis. | `tasks.matching { it.name.startsWith('extractInclude') && it.name.endsWith('Proto') }` statt festem Namen | Nachweis nur mit CI-Lauf von `assembleShadeCustomUIRelease`. Dafür ist eine Workflow-Änderung nötig (eigene Freigabe). | mittel |
| B3 | **`SmaliTask`** (`buildSrc/src/main/java/smali/SmaliTask.java`) löst Dateien schon im Setter auf (`getInputs().files(source.getFiles()...)`), `buildSrc` nutzt Guava 24.1 und Smali 2.2.5 | Mögliche Gradle-10-Warnungen. Ohne Log nicht belegbar. | Erst nach Auswertung des Logs entscheiden | – | offen |
| B4 | **Binärblöcke im Build.** `buildSrc/dex2jar/*.jar` (u. a. `*-2.1-SNAPSHOT`, `asm-debug-all-5.0.3`, `dx-23.0.0`) werden nur gebraucht, um die 31 Smali-Dateien des Google-Overlay-Clients (`shade/smali/com/google/android/libraries/gsa/launcherclient`) in ein JAR zu wandeln | Wartungs- und Lieferkettenrisiko des Builds, kein Laufzeitrisiko | Optional: Smali in Java-Quelltext überführen und die Kette entfernen. Aufwand hoch, nur bei Bedarf. | Feed-Funktion müsste auf dem Gerät getestet werden | niedrig |
| B5 | **Jetifier vermutlich überflüssig.** `gradle.properties:3` (`enableJetifier=true`). In `prebuilts/libs/*.jar` und den Java-Quellen gibt es keine `android.support`-Referenzen (ein Treffer in `ContrastColorUtil.java:38` ist nur ein Kommentar). Alle Abhängigkeiten sind AndroidX. Nur `androidTest`-Abhängigkeiten (`build.gradle:201-203`) nutzen die alte Support-Bibliothek und werden nicht gebaut. | Zusätzlicher Build-Schritt, mögliche Warnungen | `enableJetifier` entfernen | Nachweis: CI-Debug-Build grün | niedrig |
| B6 | **Irreführende Manifest-Altlasten.** `uses-sdk … targetSdkVersion=29` in `AndroidManifest.xml:23` und `shade/AndroidManifest.xml:23`; `package=` in `shade/AndroidManifest.xml:22` und `iconloaderlib/AndroidManifest.xml:19`. AGP ignoriert diese Werte, der Namespace kommt aus Gradle. Effektiv gilt `targetSdk 33` (`build.gradle:30`). | Verwirrung, mögliche Warnungen | Attribute entfernen | Nachweis: Merged-Manifest der Debug-APK vor und nach identisch (`aapt2 dump badging`) | niedrig |
| B7 | **Ungenutzte Berechtigungen.** `READ_DEVICE_CONFIG` (`AndroidManifest-common.xml:48`, Signaturberechtigung, `DeviceConfig` wird im Code nicht verwendet). `SYSTEM_ALERT_WINDOW` (`shade/AndroidManifest.xml:40`): Im Code gibt es weder `canDrawOverlays` noch `TYPE_APPLICATION_OVERLAY`. `BarView.java:76` nutzt `TYPE_ACCESSIBILITY_OVERLAY`, das keine Overlay-Berechtigung braucht. | Unnötige Rechte in der App-Info | Beide entfernen | Nachweis: Gerätetest Gesten-Overlay; ich habe die Overlay-Funktion nicht auf dem Gerät geprüft | niedrig |

## 3. Optionale Verbesserungen ohne unmittelbaren Handlungsbedarf

- **AndroidX-Versionen.** RecyclerView, Preference und Core stehen auf `1.1.0`, `DynamicAnimation` auf `1.0.0` (`gradle.properties:12-13`). Der Pin auf `1.0.0` wurde vergeben, als `compileSdk` noch 30 war. Heute (`compileSdk 37`) wäre die Begründung hinfällig. Ein nachgewiesener Fehler liegt nicht vor, daher **keine Aktualisierung vorgeschlagen**.
- **`PROTOBUF_DEPENDENCY`** (`gradle.properties:18`) wird nirgends referenziert (nur Definition). Entfernbar, folgenlos.
- **`protoc 3.0.0-alpha-3`** (`build.gradle:210`): Der Artefakt existiert nur für x86-64. In der CI (Ubuntu x86-64) funktioniert er. Lokale Builds auf ARM wären betroffen.
- **Tests.** `tests/` und `robolectric_tests/` gehören nicht zur Shade-Variante und laufen in keiner CI. Die `androidTest`-Abhängigkeiten (`build.gradle:197-204`) sind veraltet, aber ungenutzt. Es gibt damit **keine automatische Testabdeckung**. Sinnvolle erste Tests: die Modellklassen `amirz/shade/appprediction/model/*` (reine Java-Klassen). Das erfordert eine Workflow-Änderung (eigene Freigabe).
- **Prozesslebenszeit-Receiver.** `CustomClock.java:35`, `DynamicClock.java:54,57`, `DateChangeReceiver.java:33` registrieren Receiver ohne Abmeldung. Die Besitzer sind prozessweite Singletons (`DrawableFactory.INSTANCE`, `getApplicationContext()` in `DrawableFactory.java:101`). Es ist kein Leck, nur ein Hinweis.

## 4. Laufzeitfragen, offen bis zum Gerätetest

Alle folgenden Stellen sind abgefangen. Es drohen stiller Funktionsverlust, kein Absturz. Ob sie unter Android 17 noch funktionieren, ist **nicht verifiziert**.

| Stelle | Ist-Zustand | Vorschlag |
|---|---|---|
| `shade/src/amirz/shade/ShadeFont.java:27-28` (`Typeface.sSystemFontMap`, `setAccessible`) | Nicht-SDK-Feld, Ausnahme wird gefangen | Gerätetest mit `StrictMode.detectNonSdkApiUsage()`. Nur bei Fehlverhalten ändern. |
| `src/com/android/launcher3/Utilities.java:406-407` (`SystemProperties.get`) | Fallback auf Standardwert | wie oben |
| `StatusBarTouchController.java:67-69` (`StatusBarManager.expandNotificationsPanel`) | ChatGPT hat bereits abgesichert: Geste wird nicht konsumiert, wenn die Methode fehlt (Diff gelesen, in Ordnung) | Gerätetest der Statusleisten-Geste |
| `WallpaperManagerCompatVOMR1.java:42` (`WallpaperColors.getColorHints`) | Reflection. Die Methode ist in der öffentlichen SDK-36-Schnittstelle vorhanden. | Optional: direkter Aufruf mit `SDK_INT`-Prüfung. Klein, aber nur wenn Reflection auf dem Gerät scheitert. |
| `GestureService` und `GlobalActionService` (`shade/AndroidManifest.xml:151,165`) | Im Code gibt es keinerlei Behandlung für Einschränkungen (Suche nach `AdvancedProtection` ergab keine Treffer). Laut Android-17-Berichten werden Accessibility-Rechte von Nicht-Accessibility-Tools bei Advanced Protection entzogen ([The Hacker News, 03/2026](https://thehackernews.com/2026/03/android-17-blocks-non-accessibility.html)). | Gerätetest mit und ohne Advanced Protection. Bei Problemen ein Hinweis in den Einstellungen. Kein `isAccessibilityTool` setzen. |
| `ShadeTracker`/`AppTarget` (Ersatz der Smali-Klassen durch ChatGPT, `amirz/shade/appprediction/model/*`) | Diff geprüft: Verhalten entspricht dem früheren Gebrauch. `AppTarget.getShortcutInfo()` liefert immer `null`, der Zweig in `PredictionUiStateManager.java:236` ist damit tot, aber harmlos. `Builder.build()` wirft bei fehlendem `className`; alle drei Aufrufer setzen es (`ShadeTracker.java:136,166,177`). | Keine Änderung nötig |

## 5. Gradle-Deprecation-Warnungen (Auftragspunkt 2)

In den vollständigen Jobprotokollen von Build #80 und #81 ist die Gradle-Sammelmeldung sichtbar: „Deprecated Gradle features were used in this build, making it incompatible with Gradle 10.“ Der Workflow startet Gradle 9.3.1 jedoch ohne `--warning-mode all`; konkrete Fundstellen und ihre Herkunft bleiben deshalb offen. Die Protokolle und alle weiteren Warnungen sind im Abschnitt AP5 am Ende dokumentiert. Eine Workflow-Änderung zur Aktivierung von `--warning-mode all` ist weiterhin gesondert freizugeben.

## 6. Geprüft und in Ordnung (keine Änderung)

- **Kein Netzwerkzugriff:** Weder `INTERNET`-Berechtigung noch Netzwerkcode in den Shade-Quellen und Manifesten.
- **Exportierte Komponenten:** Alle Komponenten mit Intent-Filter haben ein explizites `android:exported`. Die Accessibility-Dienste und der `NotificationListener` sind mit `BIND_*`-Berechtigungen abgesichert. `InstallShortcutReceiver` verlangt eine Berechtigung. `TestInformationProvider` ist `enabled="false"` (`AndroidManifest-common.xml:188-194`).
- **`SessionCommitReceiver`** (`AndroidManifest-common.xml:95-97`) ist ohne Berechtigung exportiert. Er prüft Action, Session-Daten und `INSTALL_REASON_USER` (`SessionCommitReceiver.java`). Das ist Upstream-Verhalten, der Schaden wäre nur ein zusätzliches Symbol für eine installierte App. **Nicht ändern.**
- **PendingIntents** (`ShadeRestarter`, `FirstScreenBroadcast`) nutzen `FLAG_IMMUTABLE`.
- **Nicht-SDK-Imports:** Der Abgleich aller `android.*`-Imports der Shade-Quellen gegen das öffentliche SDK **36** (SDK 37 lag mir nicht vor) ergibt **0 Treffer**. Das ist eine Prüfung auf Klassenebene. Hidden-API-Methoden auf öffentlichen Klassen erfasst sie nicht.
- **Receiver-Flags (`RECEIVER_EXPORTED/NOT_EXPORTED`) bei `targetSdk 37` geprüft:** Alle `registerReceiver`-Aufrufe in `src`, `shade/src`, `shade/src_ui_overrides`, `iconloaderlib` hören ausschließlich auf System-Broadcasts (u. a. `ACTION_SCREEN_OFF`, `ACTION_USER_PRESENT`, `ACTION_CONFIGURATION_CHANGED`, `ACTION_WALLPAPER_CHANGED`, `ACTION_TIME_TICK`, `ACTION_DATE_CHANGED`, `ACTION_PACKAGE_*`, `ACTION_MANAGED_PROFILE_*`, `ACTION_BATTERY_CHANGED`). Dafür ist kein Flag nötig. `DeveloperOptionsFragment.java:85-86` ist damit unkritisch. **Ausnahme: A2 (`GlobalActionService`).** Der Zweig mit der eigenen Aktion `force-reload-launcher` in `LauncherAppState.java:96` ist wegen `IS_DOGFOOD_BUILD = false` (`BaseFlags.java:58`) tot. Ich habe die Dokumentation zu den Android-14-Receiver-Regeln nicht im Wortlaut nachgelesen, die Einschätzung stammt aus meinem Wissen.

## 7. Korrektur zu meiner früheren Analyse (`ANDROID17_ANALYSE.md`)

Ich hatte empfohlen, Quickstep, Go, AOSP-Varianten, Tests und `SecondaryDisplayLauncher` zu löschen. **Diese Empfehlung ziehe ich zurück.** Der Auftrag schützt ausdrücklich die modulare Quickstep-Struktur und die bestehenden Build-Varianten (`CLAUDE_MODERNISIERUNG.md`, Abschnitt 6). Sie bleiben unangetastet. Ebenso entfallen meine Vorschläge zu `targetSdk 29` und zur `applicationId`, die zum damaligen Stand gehörten. Die damaligen Vorgaben (minSdk 24, targetSdk 33) und die zwischenzeitliche Überlegung minSdk 36 sind durch die endgültige Vorgabe minSdk 37 / targetSdk 37 überholt (siehe Aktualisierung oben). Debug-Suffix und DSK-Signatur bleiben unverändert.

## 8. Vorschlag: priorisierte Arbeitspakete (zur Freigabe)

| AP | Inhalt | Dateien | Prio | Status / Nachweis |
|---|---|---|---|---|
| **AP1** | Backup-Regeln für Android 12+ (A1) | `shade/AndroidManifest.xml`, `AndroidManifest-common.xml`, `res/xml/data_extraction_rules.xml` | mittel | **Umgesetzt** (`45d6620`), CI grün (#72), Gerätetest offen |
| **AP6** *(umgesetzt, `a9eb892`, CI grün #76, Gerätetest offen)* | `minSdk` für alle Varianten und `targetSdk` auf 37 anheben. Dabei notwendige API-37-Anpassungen gezielt prüfen: Predictive Back, Edge-to-Edge, Receiver-Flags und Verhalten auf großen Bildschirmen. Keine unnötigen Refactorings anhängen. | `build.gradle`, `iconloaderlib/build.gradle`, Flavor-Konfigurationen, Manifeste, Back-Behandlung, Settings-Screens | **hoch, riskant** | CI-Build erfolgreich (#76); Gerätetest auf Android 17 offen |
| **AP6b** *(umgesetzt, `f233832`, CI grün #80, Gerätetest offen)* | Befund A2: `Context.RECEIVER_NOT_EXPORTED` in `GlobalActionService.registerReceiver` ergänzen | `shade/src/amirz/shade/services/GlobalActionService.java:53` | **hoch** (Absturz bei aktivem Dienst) | CI grün (#80); Gerät: Dienst aktivieren, Doppeltipp-Sperre testen |
| **AP7a** *(umgesetzt)* | Backup-Altlast (`backupscheme.xml`, `fullBackupContent`) entfernen. `WallpaperManagerCompatVL` samt Manifest-Service entfernen und Factories auf API 27+ vereinfachen | `res/xml/backupscheme.xml`, Manifeste, `src/.../compat/*`, `shade/src_ui_overrides/.../dynamicui/*` | mittel | CI-Build, danach Gerätetest (Widgets, Benutzerprofile, Wallpaper-Farben) |
| **AP7b** *(neu)* | `ATLEAST_*`-Konstanten und `SDK_INT`-Zweige auflösen (81 + 59 Stellen), `@TargetApi`/`@RequiresApi` entfernen | `Utilities.java` und die in Abschnitt d genannten Dateien | mittel | CI-Build nach jeder Teilmenge |
| **AP7c** *(neu)* | Versionierte Ressourcenordner (`values-v22` bis `-v29` usw.) in die Standardordner zusammenführen, Bool `atleast_p` entfernen | `res/*-v*`, `shade/res/*-v*`, `iconloaderlib/res/drawable-v26` | niedrig, aber viele Dateien | CI-Build; `aapt2` meldet Duplikate sofort |
| **AP2** | Proto-Task-Abhängigkeit variantenunabhängig machen (B2) | `shade/smali.gradle:17` | mittel | Braucht Release-Build in CI (Workflow-Freigabe) |
| **AP3** | Manifest-Hygiene ohne Verhaltensänderung: `uses-sdk`/`package`, `READ_DEVICE_CONFIG`, `SYSTEM_ALERT_WINDOW` (B6, B7) | `AndroidManifest.xml`, `shade/AndroidManifest.xml`, `AndroidManifest-common.xml`, `iconloaderlib/AndroidManifest.xml` | niedrig | Merged-Manifest-Vergleich; Gesten-Overlay auf dem Gerät |
| **AP4** *(AP4a abgeschlossen: `f819cc2` + Korrektur `c3745f4`, CI #80 erfolgreich)* | Einfache DSL-Ersetzungen und Jetifier (B1, B5). **AP4a umgesetzt:** `lint {}` statt `lintOptions` (beide Dateien), `dexOptions` entfernt. **`compileSdk` wurde zurückgenommen** (siehe Abschnitt AP4a). Jetifier-Entfernung und alles Weitere sind **nicht** Teil von AP4a und weiter offen. | `build.gradle`, `iconloaderlib/build.gradle`, `shade/shade.gradle`, `gradle.properties` | niedrig | CI #80 erfolgreich, siehe Abschnitt AP4a am Ende |
| **AP5** | Gradle-Warnungen auswerten und Toolchain-/Manifestwarnungen dokumentieren | CI-Joblogs #80/#81 | – | **Teilweise ausgewertet:** Gradle-Einzelwarnungen bleiben ohne `--warning-mode all` offen; D8/API-37-Warnung, Manifest- und Ressourcenwarnung dokumentiert (siehe AP5 am Ende). Keine Code-/Workflowänderung. |
| **AP9** | D8 / Android API 37-Kompatibilität untersuchen (61 D8-Warnungen pro Build) | nur Dokumentation | mittel | **Untersucht (2026-12-05), nur Dokumentation.** D8-Version ungeklärt; kleinste Korrektur empfohlen, **keine Freigabe zur Umsetzung**. Siehe Abschnitt AP9 am Ende. |

Stand: AP1, AP6, AP6b, AP7a, AP8 und AP4a sind abgeschlossen (CI grün: #72, #76, #80). AP5 ist teilweise ausgewertet; AP9 (D8/API 37, reine Untersuchung) ist dokumentiert, für eine Umsetzung liegt keine Freigabe vor. Offen sind die Gerätetests für AP1, AP6 und AP6b sowie die Pakete AP2, AP3, AP4 (Jetifier), AP7b und AP7c, jeweils nur mit Einzelfreigabe und einem CI-Lauf dazwischen. Ich kann lokal nicht bauen, daher ist jeder Schritt klein zu halten.

Die Laufzeitfragen (Abschnitt 4) brauchen zuerst einen Gerätetest und erzeugen nur bei konkretem Fehlverhalten ein Arbeitspaket.

### Offene Entscheidungen (vom Nutzer bzw. der Bewertung)

### Noch offene technische Entscheidungen

1. **Predictive Back:** Der temporäre Manifest-Opt-out ist mit AP8 umgesetzt und getestet. Eine vollständige Migration auf `OnBackInvokedCallback` ist nicht Teil des bisherigen Umfangs.
2. **Edge-to-Edge:** Falls Einstellungsscreens sichtbar verschoben werden, ist eine Designänderung separat freizugeben. Keine vorsorgliche optische Änderung.

**AP1, AP6 und AP6b sind umgesetzt, die CI-Builds sind grün (#72, #76, #80); die Gerätetests stehen aus.** **Nächster Schritt:** Gerätetests durch den Nutzer und Abschluss von AP5; danach Einzelfreigaben. Für alle weiteren Pakete bleibt die Einzel-Freigabe erforderlich.

### Nachprüfung nach AP6b (2026-12-04): weitere hoch priorisierte, unmittelbar relevante Befunde?

Geprüft wurden nur die bereits in Abschnitt 1 und 4 dokumentierten Stellen, keine neue Vollsuche (gemäß Abschnitt 8.2 des Auftrags).

- **Kein weiterer Absturzkandidat mit „hoch" neben A2 dokumentiert.** Abschnitt 4 (Reflection, Accessibility-Advanced-Protection, Smali-Ersatz) listet ausschließlich Stellen mit stillem Funktionsverlust als Ist-Zustand, keine mit belegter `SecurityException`- oder Crash-Erwartung wie A2.
- **Edge-to-Edge und Predictive Back (Abschnitt c)** bleiben die einzigen weiteren Android-17-Pflichtverhalten mit Absturz- bzw. Bedienbarkeitsrisiko (14× `onBackPressed()`, kein `enableOnBackInvokedCallback` gesetzt). Das ist bereits als eigenständiges, größeres Arbeitspaket (nicht AP6b) dokumentiert und noch nicht freigegeben. **Vorschlag, nicht umgesetzt:** dafür ein eigenes AP mit minimaler Maßnahme (`android:enableOnBackInvokedCallback="false"` in den drei Manifesten) anlegen, bevor ein vollständiger `OnBackInvokedCallback`-Umbau angegangen wird.
- **A1 (Backup-Regeln)** ist funktional bereits umgesetzt (AP1), aber ebenso wie A2 zum Zeitpunkt dieser Prüfung nur durch Quelltextprüfung belegt (inzwischen CI grün, Gerätetest offen).
- Kein weiterer `registerReceiver`-Fund mit eigener Action und fehlendem Flag identifiziert; die Prüfung in Abschnitt 6 (alle Aufrufe in `src`, `shade/src`, `shade/src_ui_overrides`, `iconloaderlib`) bleibt gültig.

**Ergebnis:** Kein weiteres hoch priorisiertes, unmittelbar freizugebendes Einzeilen-Paket wie AP6b gefunden. Die damals vorgeschlagenen Schritte (Predictive-Back-Opt-out, AP7a) wurden inzwischen umgesetzt (AP8, AP7a, siehe unten).


### AP7a umgesetzt (2026-12-04)

- `AndroidManifest.xml`, `AndroidManifest-common.xml`, `shade/AndroidManifest.xml`: `android:fullBackupContent` entfernt; `android:dataExtractionRules` bleibt erhalten.
- `res/xml/backupscheme.xml` gelöscht.
- `WallpaperManagerCompatVL.java` in beiden Quellpfaden gelöscht; beide `WallpaperManagerCompat`-Factories instanziieren jetzt direkt `WallpaperManagerCompatVOMR1`, da `minSdk 37` gilt.
- Manifest-Service `ColorExtractionService` entfernt.
- Commits: `5241665`, `bc82f52`, `15ae905`, `4863693`, `6cda4f3`, `1111e22`, `46f5586`, `c3b3782`.
- CI-Build erfolgreich (Build 72); App-Start und Einstellungen auf dem Gerät bestätigt. Widgets und Benutzerprofile noch offen; Wallpaper-Farbtest entfällt.


### AP7a Verifikation (2026-12-04, Build 72)

- **CI:** erfolgreich für Commit `7391712d6394489433379933e47ec8d5e6058b9a`; Workflow #72, Run ID `47285458651`. Build, Signaturprüfung und Artifact-Upload waren erfolgreich.
- **Artifact:** `Shade-android17-compat-debug`, ID `15816702935`, SHA-256 `8d77d731944829a0be753e96184985047249226749d045689c964693e3ee4c41`.
- **Gerät:** Nutzer hat Build 72 installiert und bestätigt, dass die App startet und die Einstellungen funktionieren.
- **Noch nicht auf dem Gerät geprüft:** Widgets und Benutzerprofile. Diese beiden Punkte bleiben offen.
- **Wallpaper-Farbtest entfällt:** Eine sichtbare Wallpaper-Farbüberblendung ist kein Ziel der Modernisierung. Das ursprüngliche Erscheinungsbild der App-Auswahl und des Übergangs soll erhalten bleiben; keine zusätzlichen Farbverläufe oder Effekte einbauen.
- **Status:** AP7a ist umgesetzt und der CI-Build ist erfolgreich. Die begrenzte Geräteprüfung ist teilweise erfolgt; Widgets und Benutzerprofile sind noch nicht verifiziert.


### AP8 – Predictive-Back-Übergangslösung (2026-12-04)

- **Befund:** Shade verwendet weiterhin eigene `onBackPressed()`-Logik, unter anderem in `src/com/android/launcher3/Launcher.java`, `src/com/android/launcher3/folder/Folder.java` und `shade/src/amirz/shade/ShadeSettings.java`.
- **Risiko:** Bei targetSdk 36+ auf Android 16+ wird `onBackPressed()` nicht mehr aufgerufen; die bisherige Zurück-Logik könnte dadurch ausfallen.
- **Kleinste Korrektur:** In `shade/AndroidManifest.xml` auf Anwendungsebene `android:enableOnBackInvokedCallback="false"` gesetzt (Commit `1242764`). Das erhält vorerst die bisherige Zurück-Behandlung und deaktiviert die neue Systemanimation. Keine Änderungen an Java-Klassen oder anderen App-Varianten.
- **Begründung:** Android Developers dokumentiert diesen Opt-out ausdrücklich als temporäre Lösung, bis die App auf die unterstützten Back-APIs migriert ist.
- **Seiteneffekt:** Predictive-Back-Systemanimationen sind für die Shade-App deaktiviert. Die bestehende App-eigene Zurück-Logik soll dadurch weiter aufgerufen werden.
- **Nachweis:** CI-Build #76 und Gerätetest in drei Szenarien erfolgreich (siehe folgenden Abschnitt).


### AP8 – Verifikation abgeschlossen (2026-12-04, Build 76)

- **CI:** Build #76 erfolgreich für Dokumentations-Commit `b8173c1befe39c0bd22346e10d392ef0e1d929b1`; Run ID `47297891720`.
- **Code:** Manifest-Opt-out `android:enableOnBackInvokedCallback="false"` in `shade/AndroidManifest.xml`, Code-Commit `12427646dbfe1f9ac97649a658cd4b691b79026d`.
- **Gerätetest:** Nutzer hat alle drei Fälle unter Android 17 geprüft:
  1. Zurück-Navigation aus einem Einstellungs-Untermenü.
  2. App-Drawer mit Zurück schließen.
  3. App-Ordner mit Zurück schließen.
- **Ergebnis:** Zurück-Button funktioniert in allen drei Szenarien; keine Auffälligkeiten gemeldet.
- **Status:** AP8 abgeschlossen. Die bisherige Zurück-Behandlung ist auf dem Gerät bestätigt. Predictive-Back-Systemanimationen bleiben durch den Opt-out deaktiviert; eine vollständige Migration auf die neuen Back-APIs ist nicht Teil dieses Arbeitspakets.


### AP4a – Gradle-DSL bereinigt (2026-12-04), abgeschlossen

- **Commits:** `f819cc27eed896d5be6de0c9bd5008ab6be182e3` (erste Fassung), Korrektur `c3745f48348c48bed11da2cf8ef35e22843c1b07`. Bericht-Commit dazwischen: `acb7359`.
- **Endergebnis (Netto-Diff gegenüber `0099856`, 3 Dateien, +2 −6 Zeilen):**
  - `build.gradle`: `lintOptions { abortOnError false }` → `lint { abortOnError false }`.
  - `iconloaderlib/build.gradle`: dieselbe `lint`-Umstellung.
  - `shade/shade.gradle`: wirkungslosen Block `dexOptions { javaMaxHeapSize "3g" }` entfernt.
- **Zurückgenommen:** Die Umstellung `compileSdkVersion` → `compileSdk` in `build.gradle` und `iconloaderlib/build.gradle`. Beide Dateien nutzen wieder `compileSdkVersion COMPILE_SDK`.
- **Fehlschlag #79 (Commit `acb7359`, enthielt `f819cc2`):** Build fehlgeschlagen. Das Log lag mir nicht vor. **Ursache (aus dem Code abgeleitet):** `gradle.properties:21` definiert `COMPILE_SDK=android-37`, also einen **String** (Plattform-Kennung). `compileSdkVersion` akzeptiert ihn, `compileSdk` erwartet eine **Ganzzahl** (`37`). Ich hatte den Wert von `COMPILE_SDK` vor der Änderung nicht geprüft.
- **Bestätigung:** Build **#80 erfolgreich** nach der Korrektur `c3745f4` (Rückmeldung des Nutzers). Damit ist die Diagnose bestätigt, auch wenn ich die Fehlermeldung von #79 nie gesehen habe. `lint {}` und das Entfernen von `dexOptions` sind durch den grünen Build abgedeckt.
- **Bewusst nicht angefasst:** `applicationVariants`/`versionNameOverride`, `android.variantFilter`, `android.newDsl=false`, `android.builtInKotlin=false`, Jetifier, Testabhängigkeiten, Abhängigkeiten, SDK-Versionen, `gradle.properties`, Manifeste, Code, CI-Workflow, `buildToolsVersion`.
- **Lokaler Build:** nicht möglich (siehe Abschnitt 0). Der Nachweis ist ausschließlich die CI.
- **Offen aus B1:** `compileSdkVersion`/`buildToolsVersion`, `applicationVariants` und `newDsl=false` bleiben bestehen. Eine spätere Umstellung auf `compileSdk` bräuchte zuerst einen numerischen Wert in `gradle.properties` (`COMPILE_SDK=37`). Das wäre eine eigene, noch nicht freigegebene Änderung an einem SDK-Wert.
- **Status:** AP4a abgeschlossen. Ein Gerätetest ist nicht nötig, da keine Laufzeitänderung beabsichtigt war.


### AP5 – CI-Protokolle geprüft (2026-12-05), Gradle-Details weiterhin offen

- **Geprüfte Protokolle:** vollständige Joblogs von Build **#80** (Run `47331476514`, Commit `c3745f4`, Job `145035919070`) und Build **#81** (Run `47336468048`, Commit `cded42e`, Job `145052996089`). Die Logs konnten über den authentifizierten GitHub-Zugriff abgerufen werden.
- **Gradle-Deprecation:** Beide Logs enthalten die Sammelmeldung „Deprecated Gradle features were used in this build, making it incompatible with Gradle 10.“ Der Workflow startet Gradle 9.3.1 ohne `--warning-mode all`. Daher sind die einzelnen Gradle-Warnungen in diesen Logs nicht enthalten. Die konkrete Zuordnung zu eigenen Skripten, Plugins oder Abhängigkeiten bleibt offen. Zur Klärung wäre ein gesondert freizugebender Workflow-Aufruf mit `--warning-mode all` erforderlich.
- **D8-Warnung:** In jedem der beiden Builds erscheint die Meldung „An API level of 37 is not supported by this compiler. Please use an API level of 36 or earlier“ **61-mal**. Das ist eine D8-Compilerwarnung, keine Gradle-Deprecation. Sie steht im Zusammenhang mit der Verwendung von API 37; die genaue Ursache bzw. die konkrete D8-Version ist aus dem Joblog allein noch nicht belegt. Nicht durch eine Änderung an `minSdk` umgehen, da minSdk 37 verbindlich vorgegeben ist. Als eigener Toolchain-Befund zur Prüfung vormerken.
- **Manifest-Warnung:** Beide Builds melden für `iconloaderlib/AndroidManifest.xml:19`, dass das `package`-Attribut nicht mehr zur Namespace-Festlegung unterstützt und ignoriert wird. AGP empfiehlt, das Attribut zu entfernen. Das passt zu AP3 (Manifest-Hygiene); keine Änderung wurde hier vorgenommen.
- **Ressourcen-Warnung:** Beide Builds melden: `removing resource amirz.shade.debug:string/folder_name without required default value`. Die konkrete Quelldatei und die Auswirkungen wurden anhand des Logs nicht ermittelt. Nicht ohne Prüfung ändern.
- **GitHub-Actions-/Node-Warnungen:** Beide Logs enthalten „Node.js 20 is deprecated“ für `actions/checkout`, `actions/setup-java` und `actions/upload-artifact`, die auf Node.js 24 gezwungen werden. Zusätzlich erscheinen Node-Laufzeitmeldungen zu `punycode` und `url.parse()`. Diese Meldungen stammen aus der Actions-Laufzeit bzw. deren Abhängigkeiten, nicht aus Shade-Java-Code oder Gradle-Skripten. Workflow unverändert lassen.
- **Bewertung B1–B3:**
  - **B1:** `lint {}` und das Entfernen von `dexOptions` sind mit AP4a erledigt. Die verbliebenen Konstrukte (`applicationVariants`, `android.newDsl=false`, `buildToolsVersion`) sind mit der Sammelmeldung allein nicht als Ursache belegt. Unverändert lassen.
  - **B2:** Die Task-Verdrahtung in `shade/smali.gradle:17` ist im Debug-Log nicht als Ursache identifizierbar. Release-Variante wurde nicht gebaut. Unverändert lassen.
  - **B3:** Für `SmaliTask`, Guava 24.1 oder Smali 2.2.5 ist keine konkrete Einzelwarnung sichtbar. Unverändert lassen.
- **Ergebnis AP5:** Die CI-Protokolle sind jetzt tatsächlich geprüft. Die konkreten Gradle-Deprecation-Fundstellen bleiben mangels `--warning-mode all` offen. Es wurde kein Workflow geändert und kein zusätzlicher Build ausgelöst.
- **Codeänderungen:** keine. Diese Aktualisierung korrigiert nur die Dokumentation der nun abrufbaren Buildprotokolle.


### Nachtrag nach AP5 – D8/API 37 und AP3-Vorprüfung (2026-12-05)

- **D8/API 37:** Die 61-fach pro Build auftretende Meldung „An API level of 37 is not supported by this compiler“ ist ein eigenständiger Toolchain-Befund und keine Gradle-Deprecation. Die genaue D8-Version und die konkrete Ursache sind noch nicht abschließend belegt. `minSdk 37` bleibt unverändert; die Warnung darf nicht durch Absenken des SDK-Werts umgangen werden. Vor einer Änderung zuerst die tatsächlich aufgelöste D8/R8-Version und deren API-37-Unterstützung ermitteln.
- **AGP/API 37:** Die vorherige Einschätzung, dass AGP 9.1.1 grundsätzlich API 37 unterstützt, ist noch nicht mit einem konkreten Versions-/Release-Nachweis in diesem Bericht hinterlegt. Nicht als abschließend verifizierte Ursache oder Lösung behandeln. **Aktualisierung (AP9):** Der Release-Nachweis liegt jetzt vor (AGP 9.1.1 unterstützt laut Google API 37.0, siehe Abschnitt AP9). Die konkrete D8-Version und die Ursache der 61 Meldungen bleiben dort als ungeklärt gekennzeichnet.
- **AP3-Vorprüfung:** Als Kandidaten für die Manifest-Bereinigung wurden erneut `package`/ `uses-sdk`, `READ_DEVICE_CONFIG` und `SYSTEM_ALERT_WINDOW` betrachtet. Die bisherige Quelltextprüfung fand für `SYSTEM_ALERT_WINDOW` keine Verwendung von `canDrawOverlays` oder `TYPE_APPLICATION_OVERLAY`; `BarView` verwendet `TYPE_ACCESSIBILITY_OVERLAY`. Vor einer Entfernung sind sämtliche Manifest-Varianten und das tatsächlich gemergte Manifest zu prüfen. Es wurde noch nichts entfernt und AP3 ist nicht umgesetzt.
- **Status:** Dieser Nachtrag dokumentiert nur Prüfbedarf und Vorbefunde. Keine Code-, Manifest-, Gradle- oder Workflowänderung; keine neue Freigabe wurde daraus abgeleitet.


### AP9 – D8 / Android API 37-Kompatibilität (2026-12-05)

**Art:** reine Untersuchung und Dokumentation. Keine Änderung an Code, Gradle, `gradle.properties`, Manifesten, Ressourcen, Workflow oder Abhängigkeiten, keine Builds ausgelöst. Einzige geänderte Datei: diese.

**Statuskennzeichnung:** *Nachgewiesen* = durch Repo-Stand oder zitierte Quelle belegt. *Wahrscheinlich* = plausibel, aber nicht belegt. *Nicht ermittelbar* = mit den mir zugänglichen Mitteln nicht feststellbar. *Empfehlung* = mein Vorschlag, nicht umgesetzt.

#### Untersuchungsumfang

- **Geprüft:** `gradle.properties`, `settings.gradle`, `build.gradle`, `buildSrc/build.gradle`, `.github/workflows/shade-ci.yml`; die im Bericht festgehaltenen Logbefunde von Build #80/#81 (**ich habe die Logs selbst nicht gesehen**, sie wurden von ChatGPT über authentifizierten Zugriff ausgewertet); offizielle Android-Developers-Release-Notes (AGP 9.1.1, 9.2.0, 9.3.0); R8-README auf `r8.googlesource.com`; öffentliche Drittquellen.
- **Nicht möglich:** Auflösung der Maven-Artefakte (kein Zugriff auf Google-Maven), eigener Build, Einsicht in die CI-Logs.
- **Wortlaut der Meldung:** Der Arbeitsauftrag nennt „API 37 is not supported by this version of the compiler …“. Der im Bericht aus dem Log übernommene Wortlaut lautet „An API level of 37 is not supported by this compiler. Please use an API level of 36 or earlier“ (61-mal pro Build, #80 und #81). Ich gehe vom Wortlaut des Berichts aus. *Nachgewiesen* (laut Bericht, von mir nicht am Log geprüft).

#### Antworten auf die neun Fragen

| # | Frage | Antwort | Status |
|---|---|---|---|
| 1 | Welche D8-Version wird tatsächlich verwendet? | **Unbekannt.** *Deklariert:* keine, `gradle.properties`, `build.gradle`, `settings.gradle` und `buildSrc/build.gradle` enthalten keine R8/D8-Angabe. *Transitiv:* kommt mit AGP (siehe 2). *Tatsächlich verwendet:* aus den vorliegenden Daten nicht ablesbar. | Deklariert: *Nachgewiesen* (keine). Tatsächlich: **Nicht ermittelbar** |
| 2 | Über welche Abhängigkeit und welchen Mechanismus? | AGP bringt R8/D8 **eingebettet** mit, als Teil der `builder.jar` aus `com.android.tools.build:builder:<AGP-Version>`. Im Projekt ist das AGP `com.android.tools.build:gradle:9.1.1` (`gradle.properties:GRADLE_CLASS_PATH`, eingebunden im `buildscript`-Block von `build.gradle`). Das `d8` aus den SDK Build Tools (36.0.0) ist für das Dexing durch AGP vermutlich nicht beteiligt. | Mechanismus: *Nachgewiesen* (R8-README). Build-Tools-`d8` nicht beteiligt: *Wahrscheinlich* |
| 3 | Welche D8-Version enthält AGP 9.1.1? | Die offiziellen Release-Notes nennen für 9.1.x **keine** D8/R8-Versionsnummer. Indiz: Die Notes zu AGP 9.3.0 führen unter „Fixed issues“ einen Eintrag zu „D8 9.2.14“ und einen zu „R8 9.1“ (siehe Quellen). Daraus lässt sich nur vermuten, dass AGP 9.3 ein D8 der Linie 9.2.x nutzt. Für 9.1.1 ist nichts belegt. | **Nicht ermittelbar** |
| 4 | Ab welcher D8-Version wird API 37 offiziell unterstützt? | Aus offiziellen Quellen **nicht ermittelbar**. Eine Drittquelle (GitHub-PR, siehe Quellen) berichtet: Build Tools 37.0.0 bündeln „D8 9.2.4-dev“ und warnen vor nicht unterstütztem API 37; ein stabiles Standalone-D8 „9.5.29“ liefere keine Diagnose. Das legt nahe, dass die erste unterstützende Version zwischen 9.2.4-dev und 9.5.29 liegt. | **Nicht ermittelbar**; Drittquelle: *Wahrscheinlich, aber nicht belegt* |
| 5 | Welche AGP-Version stellt diese D8-Version bereit? | **Nicht ermittelbar**, da Frage 4 offen ist. Hinweis: Die Notes zu AGP 9.3.0 nennen „D8 9.2.14“. Wenn die Drittquelle stimmt, wäre auch das noch vor der unterstützenden Version. Ein reines AGP-Update beseitigt die Meldung daher **möglicherweise nicht**. | **Nicht ermittelbar**; Hinweis: *Wahrscheinlich, aber nicht belegt* |
| 6 | Ist AGP 9.1.1 für API 37 vollständig geeignet? | Google erklärt: „Android Gradle plugin 9.1.1 supports Android API level 37.0 and lower.“ (Abschnitt „Compatibility“; Gradle 9.3.1, SDK Build Tools 36.0.0, JDK 17). Die Aussage betrifft die Unterstützung des API-Levels durch das Plugin (u. a. `compileSdk`). In den Notes steht **keine** Einschränkung zu D8 oder `minSdk 37`. Dass D8 in unserem Build trotzdem `min-api 37` bemängelt, ist durch die Logs belegt. Ob dieses Verhalten bei Google bekannt ist, habe ich nicht gefunden. Dieselbe Meldung trat früher bei „altem Plugin mit neuem SDK“ auf (Issue Tracker 225213321, API 31), ein bekanntes Muster. | Offizielle Aussage: *Nachgewiesen*. „Vollständig geeignet“ für `min-api 37`: **Nicht ermittelbar** (Log-Befund spricht dagegen) |
| 7 | Warum genau 61 Meldungen? | **Nicht ermittelbar.** *Wahrscheinlich, aber nicht belegt:* D8 meldet die Warnung pro eigenem Aufruf. AGP ruft D8 mehrfach auf, u. a. in `dexBuilder…` (je Eingabe bzw. Bucket), `mergeExtDex…`, `mergeProjectDex…` und gegebenenfalls `mergeLibDex…`. Drittlogs zeigen dasselbe Muster: dieselbe Meldung mehrfach hintereinander in `dexBuilder` (stripe-terminal-react-native #66) und zusätzlich in `mergeProjectDex`/`mergeExtDex` (Issue Tracker 225213321). 61 ist dann die Summe der D8-Aufrufe in diesen Tasks, keine feste Zahl pro Build. | **Nicht ermittelbar**; Muster: *Wahrscheinlich, aber nicht belegt* |
| 8 | Mehrere Module, Varianten oder wiederholte Aufrufe? | *Nachgewiesen:* Die CI baut nur **eine** Variante (`assembleShadeCustomUIDebug`). Beteiligt sind mindestens zwei Module (Hauptmodul mit `namespace com.android.launcher3` und `:IconLoader`) sowie externe Eingaben (`dynamicanimation`, `recyclerview`, `preference` samt transitiven AndroidX-Bibliotheken, `launcher_protos.jar`, `plugin_core.jar` über `customUIImplementation`). *Wahrscheinlich, aber nicht belegt:* Die Zahl der Dexing-Eingaben dieser Konfiguration erklärt Größenordnung und Wiederholung. Eine Aufschlüsselung pro Task ist ohne die Logs mit Task-Kopfzeilen nicht möglich. | Variante/Module: *Nachgewiesen*. Aufschlüsselung: **Nicht ermittelbar** |
| 9 | Kleinste technische Korrektur? | Siehe Abschnitt „Empfohlene Korrektur“. | *Empfehlung* |

#### Wahrscheinliche Auslösung durch `minSdk 37`

- **Wahrscheinlich, aber nicht belegt:** D8 erhält `--min-api` aus `minSdk` und meldet, dass 37 für diese D8-Version nicht unterstützt ist. Vor AP6 stand `minSdk` auf 24 (bzw. 28), nach AP6 auf 37. Die Meldung wurde im Bericht erst nach AP6 erfasst. Die älteren Logs habe ich nicht gesehen.
- **Nachgewiesen:** Das Absenken von `minSdk` ist durch die Vorgabe ausgeschlossen (`minSdk 37` verbindlich).

#### Folgen der Meldung

- **Nachgewiesen:** Die Builds #72 bis #81 sind trotz der Meldung erfolgreich, und die App läuft laut Gerätetests auf Android 17 (AP7a und AP8, teilweise).
- **Nicht ermittelbar:** Ob ein D8 ohne API-37-Kenntnis Dex-Ausgaben mit Einschränkungen erzeugt (z. B. fehlende Desugaring- oder Plattformdaten für API 37). Dazu habe ich keine Quelle.

#### Ermittlungsweg für die exakte D8-Version (ohne Workflow- oder Codeänderung)

- **Wahrscheinlich, aber nicht belegt für das aktuelle Projekt; am 2020er Release-APK aber nachvollzogen:** D8 schreibt in jede DEX-Datei eine Markerzeile mit Version, Modus und `min-api`. In einem Shade-Release-APK aus dem Jahr 2020 steht z. B. `~~D8{"compilation-mode":"release","min-api":24,"version":"1.3.49"}`.
- **Empfehlung:** Aus der CI-Debug-APK (Artifact `Shade-android17-compat-debug`) mit `unzip -p <apk> classes.dex | strings | grep '~~D8'` die tatsächliche D8-Version und `min-api` auslesen. Das beantwortet Frage 1 verbindlich. Wenn du das APK hier hochlädst, lese ich den Marker aus.
- **Alternative:** Lokal `gradle buildEnvironment` ausführen und den transitiv aufgelösten `com.android.tools:r8` bzw. die Version von `builder` prüfen.
- **Zusätzlich nötig für Frage 7:** Aus den vorhandenen Logs die Zeilen mit `"tool":"D8"` pro Task zählen (`> Task :…` davor). Das kann ChatGPT mit seinem Logzugriff tun, ohne Workflowänderung.

#### Empfohlene Korrektur (*Empfehlung*, nicht umgesetzt)

**Option A, kleinster Eingriff (empfohlen als erster Versuch):** Die eingebettete R8/D8-Version von AGP gezielt durch eine API-37-fähige ersetzen, ohne AGP, Gradle oder Architektur zu ändern.

- **Mechanismus:** *Nachgewiesen* (R8-README, Tag `agp-9.5.0-alpha02`): „To override the embedded version with a prebuilt R8 stable or -dev version“ wird `com.android.tools:r8:<version>` in den `buildscript`-Classpath aufgenommen (laut README in `pluginManagement` der `settings.gradle`). Ein Google-Dokument zeigt dasselbe Muster mit klassischem `buildscript`-Block: `classpath 'com.android.tools:r8:8.0.46'` direkt neben `classpath 'com.android.tools.build:gradle:7.4.1'`. Shade nutzt den klassischen `buildscript`-Block mit `apply plugin`, daher passt dieses Muster.
- **Betroffene Dateien und Werte:** `build.gradle` (Block `buildscript { dependencies { … } }`, Zeilen 1 bis 10): eine zusätzliche Zeile `classpath R8_CLASS_PATH` **vor** `classpath GRADLE_CLASS_PATH`. `gradle.properties`: eine zusätzliche Zeile `R8_CLASS_PATH=com.android.tools:r8:<Version>` im Stil der vorhandenen `GRADLE_CLASS_PATH`. `google()` ist im `buildscript` bereits eingetragen. Der Workflow bleibt unverändert.
- **Welche Version:** **Nicht ermittelbar.** Kandidat laut Drittquelle: stabile `9.5.x` (D8 9.5.29 diagnosefrei). Ob `com.android.tools:r8:9.5.29` auf Google-Maven existiert und mit AGP 9.1.1 zusammenarbeitet, habe ich **nicht** geprüft. Vor einer Umsetzung zuerst die tatsächlich verfügbaren stabilen Versionen und die D8-Markerangabe (siehe oben) feststellen.
- **Risiken und Nebenwirkungen:**
  - *Wahrscheinlich, aber nicht belegt:* AGP und R8 sind eng gekoppelt. Beispiel: AGP 9.2.0 lieferte zunächst `ClassNotFoundException: com.android.tools.r8.RecordTag` und erhielt dafür den Fix 9.2.1 (Issue #504996348). Eine deutlich neuere R8 unter AGP 9.1.1 kann zu Inkompatibilitäten führen.
  - Die erzeugten DEX-Dateien ändern sich. Das App-Verhalten sollte gleich bleiben, ein Gerätetest-Smoketest (Start, Einstellungen, Back, Widgets) wäre trotzdem nötig.
  - Bei Verwendung einer `-dev`-Version ginge Reproduzierbarkeit verloren. Nur stabile Versionen verwenden.
  - `minSdk`, `targetSdk` und `compileSdk` bleiben unverändert.
- **Erfolgskriterium:** CI-Build grün und die D8-Meldung von 61 auf 0 (oder mindestens deutlich geringer). Auswertung am Log durch ChatGPT, kein Workflow-Eingriff.

**Option B, größerer Eingriff (nicht als Erstes empfohlen):** AGP aktualisieren.

- *Nachgewiesen* (Release-Notes): AGP 9.2.x verlangt mindestens Gradle 9.4.1, AGP 9.3.x mindestens Gradle 9.5.0; der Workflow nutzt Gradle 9.3.1. Ein AGP-Update erzwingt also zusätzlich eine **Workflow-Änderung** (`shade-ci.yml`, Variable `VERSION`) und hat größere Auswirkungen auf die Legacy-DSL (`android.newDsl=false`, `applicationVariants`).
- **Nicht belegt**, dass 9.2/9.3 die Meldung beseitigen (siehe Frage 5). Aktualisierung weiterer Komponenten ist laut Auftrag zu vermeiden.

**Option C: nichts ändern.** Die Builds sind grün und die App läuft. Der Nutzen der Korrektur ist offen, solange unbekannt ist, ob die Meldung Folgen für die DEX-Ausgabe hat.

**Nicht empfohlen:** `minSdk` senken, Warnungen als Fehler behandeln, `--warning-mode` oder Workflow ändern, nur um Details zu sehen.

#### Gesicherte Erkenntnisse

1. *Nachgewiesen:* AGP 9.1.1 (offiziell „April 2026“) unterstützt laut Google Android API 37.0 und niedriger, mit Gradle ≥ 9.3.1, SDK Build Tools 36.0.0 und JDK 17. Das passt zu CI und `BUILD_TOOLS_VERSION=36.0.0`.
2. *Nachgewiesen:* R8/D8 stammen in unserem Build aus AGP (eingebettet in `builder.jar`), nicht aus einer Projektabhängigkeit.
3. *Nachgewiesen:* Das Projekt deklariert keine D8/R8-Version.
4. *Nachgewiesen:* Es wird nur eine Variante gebaut, die Builds sind trotz der Meldung grün.
5. *Nachgewiesen:* Es gibt einen read-only Weg, die tatsächliche D8-Version und `min-api` aus dem APK zu lesen (Marker in `classes.dex`, an einem 2020er APK demonstriert).

#### Offene Fragen

1. Tatsächlich verwendete D8-Version in Build #80/#81 (Frage 1).
2. D8-Version in AGP 9.1.1 und in 9.2/9.3/9.4 (Fragen 3 und 5).
3. Erste D8-Version, die `min-api 37` ohne Warnung akzeptiert (Frage 4).
4. Aufschlüsselung der 61 Meldungen nach Task (Fragen 7 und 8).
5. Ob die Meldung Auswirkungen auf die DEX-Ausgabe hat.
6. Ob eine passende `com.android.tools:r8`-Version auf Google-Maven verfügbar und mit AGP 9.1.1 verträglich ist.

#### Quellen

- AGP 9.1.1 Release Notes („Android Gradle plugin 9.1.1 (April 2026)“), Abschnitt „Compatibility“: <https://developer.android.com/build/releases/agp-9-1-0-release-notes>. Seitenstand je Sprachfassung zwischen 2026-06-06 und 2026-07-04.
- AGP 9.2.0 Release Notes („April 2026“, Seitenstand 2026-12-03 UTC), „maximum API level … 37.0“, Gradle min 9.4.1, Fix 9.2.1 (Issue #504996348): <https://developer.android.com/build/releases/past-releases/agp-9-2-0-release-notes>. Eine ältere Fassung derselben Seite nannte „36.1“; maßgeblich ist die aktuelle.
- AGP 9.3.0 Release Notes („July 2026“), „maximum API level … 37“, Gradle min 9.5.0, Fixed Issues mit „D8 9.2.14“ (#558810278) und „Duplicate mapping with R8 9.1“: <https://developer.android.com/build/releases/agp-9-3-0-release-notes>
- R8-README (Override der eingebetteten R8, Tag `agp-9.5.0-alpha02`): <https://r8.googlesource.com/r8/+/refs/tags/agp-9.5.0-alpha02>. R8-README (AGP bringt R8 in `builder.jar` mit): <https://r8.googlesource.com/r8/+/fd1663fa865c1c779ffaa7cebe59829cee790145/README.md>
- Google-Dokument mit `classpath 'com.android.tools:r8:8.0.46'` im klassischen `buildscript`-Block: <https://developers.google.com/maps/documentation/mobility/driver-sdk/on-demand/android/migration-guide-v5>
- Google Issue Tracker 225213321 (gleiche Meldung bei API 31, in `dexBuilder`, `mergeProjectDex`, `mergeExtDex`): <https://issuetracker.google.com/issues/225213321>
- GitHub-Issue stripe-terminal-react-native #66 (mehrfache Meldung in `:app:dexBuilderDebug`): <https://github.com/stripe/stripe-terminal-react-native/issues/66>
- Drittquelle (nicht von Google): GitHub-PR kieranlittle667/sim-ringtones #5 (Build Tools 37.0.0 mit „D8 9.2.4-dev“ warnt, Standalone-D8 „9.5.29“ nicht): <https://github.com/kieranlittle667/sim-ringtones/pull/5>

#### Nächster Schritt (*Empfehlung*)

1. Exakte D8-Version aus dem APK-Marker bestimmen (APK hier hochladen oder lokal ausführen) und die Meldungen pro Task aus dem vorhandenen Log zählen (ChatGPT).
2. Danach eigenes, freizugebendes Arbeitspaket für Option A mit einem CI-Lauf.
3. Keine Umsetzung ohne diese Freigabe.
