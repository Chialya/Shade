# Shade – Bestandsaufnahme zur Quelltextmodernisierung

Stand: 2026-12-06 (erstmals 2026-12-02) · Branch `claude/source-modernization` · Basis `89388647c` (Build 60)
Auftrag: `CLAUDE_MODERNISIERUNG.md`, Abschnitt 3 und 4.

## Aktualisierung 2026-12-03 (bitte zuerst lesen)

### a) Status der Arbeitspakete

| AP | Status |
|---|---|
| **AP1** Backup-Regeln Android 12+ | **Umgesetzt**, Commit `45d6620`. Drei Dateien, +16 Zeilen: neue `res/xml/data_extraction_rules.xml` (gleiche Einträge wie `backupscheme.xml`, je für `cloud-backup` und `device-transfer`), je eine Zeile `android:dataExtractionRules` in `AndroidManifest-common.xml` und `shade/AndroidManifest.xml`. **CI:** erfolgreich, der Commit ist in Build #72 enthalten. **Gerätetest offen** (Backup auf Android 12+). Die Manifeste `AndroidManifest.xml`, `go/` und `quickstep/` habe ich nicht angefasst. Sie sollen das Attribut über das Main-Manifest erben (`build.gradle:119`). Das ist eine Annahme aus der Konfiguration. |
| **AP6** SDK-Umstellung | **Umgesetzt**, Commit `a9eb892` (nur `build.gradle` und `iconloaderlib/build.gradle`, +6 −6 Zeilen). `minSdkVersion` und `targetSdkVersion` jetzt überall 37: `defaultConfig` (24/33 → 37/37), die Flavors `withQuickstep` und `withQuickstepIconRecents` (`minSdk` 28 → 37) und `IconLoader` (24/29 → 37/37). Die `uses-sdk`-Altwerte in den Manifesten sind unverändert (AGP ignoriert sie, Bereinigung in AP3). **CI:** erfolgreich, enthalten in Build #76; dass `targetSdk 37` baut, ist damit belegt. **Gerätetest offen.** |
| **AP6b** | **Umgesetzt**, Commit `f233832`. Eine Zeile: `GlobalActionService.java:53` registriert `mSleepReceiver` jetzt mit `Context.RECEIVER_NOT_EXPORTED`. Diff geprüft, keine Nebenänderung. **CI:** erfolgreich, enthalten in Build #80. **Gerätetest offen** (Accessibility-Dienst aktivieren, Doppeltipp-Sperre und Recents). |
| **AP7a** | **Umgesetzt**, Commits `5241665` bis `c3b3782`: `fullBackupContent` aus den drei Manifesten entfernt, `res/xml/backupscheme.xml` gelöscht, beide Quellkopien von `WallpaperManagerCompatVL` entfernt, beide Factories auf `WallpaperManagerCompatVOMR1` umgestellt und den Manifest-Service `ColorExtractionService` entfernt. **CI-Build erfolgreich (Build 72); Gerätetest teilweise erfolgt. Widgets und Benutzerprofile noch offen.** |
| AP2, AP3, AP7b, AP7c | Nicht begonnen, keine Freigabe. AP4: nur AP4a umgesetzt (siehe unten), Jetifier offen. **AP5:** lokal teilweise ausgewertet (zwei Gradle-10-Warnungen in `buildSrc`, siehe „AP5 – lokaler Diagnoselauf“ am Ende), weitere Warnungen offen. **AP9:** R8-Override 9.2.14 für einen CI-Test in `settings.gradle` eingebunden (`a3f1920`), Ergebnis offen. **AP10** (neu, nur Vorschlag): `buildSrc`-Dependency-Notation, keine Freigabe. |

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

- **Lokaler Android-Build nicht möglich.** In der Claude-Arbeitsumgebung fehlen das Android-SDK 37 und Zugriff auf Google-Maven. Ein reiner Gradle-Lauf ohne Android-Plugin ist möglich (Gradle 9.3.1 aus den GitHub-Releases nach `/tmp`), endet aber früh: nur JRE statt JDK (kein `javac`), Maven Central, Google-Maven und der Gradle-Dienst sind nicht erreichbar. Einzelheiten siehe „AP5 – lokaler Diagnoselauf“ am Ende. CI-Builds und deren Protokolle wurden später über den GitHub-Zugriff geprüft; siehe AP5 am Ende.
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
| B8 | **`buildSrc/build.gradle:12-13`: Multi-String-Notation für Abhängigkeiten.** `implementation group: 'com.google.guava', name: 'guava', version: '24.1-jre'` und `implementation group: 'org.smali', name: 'smali', version: '2.2.5'`. Lokal mit `gradle --warning-mode all` (Gradle 9.3.1) als Deprecation erfasst: „… will fail with an error in Gradle 10 …“. *Nachgewiesen* (Log, siehe AP5 lokal); `buildSrc` ist zwischen `fed77dda` und dem Remote-HEAD `a3f1920` byte-identisch. | **Wird in Gradle 10 zum Fehler**, `buildSrc` ließe sich dann nicht mehr bauen. Heute kein Fehler. | Auf Single-String-Notation umstellen: `implementation 'com.google.guava:guava:24.1-jre'` und `implementation 'org.smali:smali:2.2.5'`. Gleiche Artefakte und Versionen. | Nur Schreibweise, keine Versionsänderung. Nachweis: CI-Debug-Build grün, optional erneuter Lauf mit `--warning-mode all`. | mittel (Vorschlag **AP10**, nicht freigegeben) |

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

In den vollständigen Jobprotokollen von Build #80 und #81 ist die Gradle-Sammelmeldung sichtbar: „Deprecated Gradle features were used in this build, making it incompatible with Gradle 10.“ Der Workflow startet Gradle 9.3.1 jedoch ohne `--warning-mode all`; konkrete Fundstellen und ihre Herkunft bleiben deshalb offen. Die Protokolle und alle weiteren Warnungen sind im Abschnitt AP5 am Ende dokumentiert. Eine Workflow-Änderung zur Aktivierung von `--warning-mode all` ist weiterhin gesondert freizugeben. **Update 2026-12-06:** Ein lokaler Lauf mit `--warning-mode all` (Gradle 9.3.1) hat zwei konkrete Warnungen aus `buildSrc/build.gradle:12-13` erfasst (Befund B8). Alle übrigen Skripte blieben unerreichbar, siehe „AP5 – lokaler Diagnoselauf“ am Ende.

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
| **AP5** | Gradle-Warnungen auswerten und Toolchain-/Manifestwarnungen dokumentieren | CI-Joblogs #80/#81 | – | **Teilweise ausgewertet:** Gradle-Einzelwarnungen bleiben ohne `--warning-mode all` offen; D8/API-37-Warnung, Manifest- und Ressourcenwarnung dokumentiert (siehe AP5 am Ende). Keine Code-/Workflowänderung. **Lokal (2026-12-06):** zwei Gradle-10-Warnungen aus `buildSrc/build.gradle:12-13` erfasst (Befund B8), der Rest bleibt offen. |
| **AP9** | D8 / Android API 37-Kompatibilität untersuchen (61 D8-Warnungen pro Build) | nur Dokumentation | mittel | **Untersucht (2026-12-05/06).** D8 9.1.31 ist laut Build #81 im Einsatz; R8 9.1.35 enthält den API-37-Support laut ChatGPT-Nachweis nicht, R8 9.2.14 schon. **Override für einen CI-Test in `settings.gradle` eingebunden (`a3f1920`), CI-Ergebnis offen.** Siehe AP9-Abschnitte am Ende. |
| **AP10** *(neu, nur Vorschlag)* | `buildSrc/build.gradle:12-13` auf Single-String-Notation umstellen (Befund B8, Gradle-10-Fehler) | `buildSrc/build.gradle` | mittel | **Keine Freigabe.** Nachweis: CI-Debug-Build; Wirkung auf die Warnung lokal nur mit JDK, Android-SDK und Netz prüfbar. |

Stand: AP1, AP6, AP6b, AP7a, AP8 und AP4a sind abgeschlossen (CI grün: #72, #76, #80). AP5 ist lokal teilweise ausgewertet (B8), AP9: R8-Override 9.2.14 ist für einen CI-Test eingebunden (`a3f1920`), das Ergebnis steht aus; AP10 ist nur ein Vorschlag. Offen sind die Gerätetests für AP1, AP6 und AP6b sowie die Pakete AP2, AP3, AP4 (Jetifier), AP7b und AP7c, jeweils nur mit Einzelfreigabe und einem CI-Lauf dazwischen. Ich kann lokal nicht bauen, daher ist jeder Schritt klein zu halten.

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
- **Betroffene Dateien und Werte (korrigiert im Nachtrag vom 2026-12-06: offiziell vorgesehen ist `settings.gradle`, nicht `build.gradle`):** `build.gradle` (Block `buildscript { dependencies { … } }`, Zeilen 1 bis 10): eine zusätzliche Zeile `classpath R8_CLASS_PATH` **vor** `classpath GRADLE_CLASS_PATH`. `gradle.properties`: eine zusätzliche Zeile `R8_CLASS_PATH=com.android.tools:r8:<Version>` im Stil der vorhandenen `GRADLE_CLASS_PATH`. `google()` ist im `buildscript` bereits eingetragen. Der Workflow bleibt unverändert.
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


### AP9 – Nachtrag 2026-12-06: R8 9.1.35 verifizieren (reine Untersuchung)

**Hinweis (2026-12-06, später):** Teile dieses Nachtrags sind durch den ChatGPT-Nachweis unten überholt. R8 9.1.35 enthält den API-37-Support **nicht**, R8 9.2.14 enthält ihn. Meine Aussagen „Nicht ermittelbar“ zu 9.1.35 und zur ersten stabilen Version sowie der Rat, die erste Version der 9.1-Linie zu wählen, gelten nicht mehr. Der Stand von `settings.gradle` (2 Zeilen) ist ebenfalls überholt, siehe „AP9 – Stand der Umsetzung“. Der Text bleibt als Verlauf stehen.

**Rahmen:** nur Dokumentation, kein Build, keine Änderung an Code, Gradle, Manifesten, Ressourcen, Abhängigkeiten oder Workflow. `CHATGPT_ONLY_ARBEITSKONTEXT.md` wurde nicht gelesen und nicht verändert. Kennzeichnung: *Nachgewiesen*, *Wahrscheinlich*, *Nicht ermittelbar*.

**Ausgangslage (aus dem Auftrag, von mir nicht am Log oder Repository nachgeprüft):** Build #81 verwendet D8 **9.1.31** mit `min-api=37`. Upstream-Commit `e2b5855c934224889762e8de0515c43102d9d695` (2026-03-31) „Add support for API level 37“. Stabiler Tag `9.1.35` (2026-04-09).

#### Grenzen dieser Prüfung

- *Nachgewiesen:* Aus meiner Shell sind `r8.googlesource.com`, `dl.google.com`, `maven.google.com` und `storage.googleapis.com` nicht erreichbar (HTTP-Status `000`, geprüft am 2026-12-06). Mein Abrufwerkzeug öffnet nur Adressen, die vorher in einem Suchtreffer oder einer abgerufenen Seite standen. Die Tag-Seite `9.1.35`, die Commit-Seite `e2b5855…` und Log-Vergleiche (`+log/A..B`) erschienen in keiner Suche; ein direkter Abruf wurde abgelehnt (`PERMISSIONS_ERROR`).
- **Folge:** Ein Git-Nachweis der Abstammung ist mit meinen Mitteln nicht möglich. Ich unterscheide deshalb durchgehend *nicht überprüfbar* (Zugriff fehlte) von *nicht verfügbar* (Zugriff ging, Artefakt fehlt). Letzteres habe ich nirgends festgestellt.

#### Ergebnistabelle

| Prüffrage | Ergebnis | Nachweis |
|---|---|---|
| API-37-Support in R8 9.1.35 | **Nicht ermittelbar.** Weder Commit-Abstammung noch Quellstand des Tags konnte ich prüfen. Die Reihenfolge der Daten (31.03. vor 09.04.) beweist nichts: Release-Zweige können Commits per Cherry-Pick mit anderem Hash enthalten oder gar nicht. Sicher ist nur: D8 **9.1.31** meldet API 37 als nicht unterstützt (*Nachgewiesen* laut Build #81 im Auftrag). Ob 9.1.32 bis 9.1.35 das ändern, ist offen. | Grenzen oben; Build #81 (Auftrag) |
| Erste stabile Version mit API-37-Support | **Nicht ermittelbar.** *Nachgewiesen* (Gitiles-Seiten) sind u. a. diese Tags: `9.1.24-dev`, `9.2.34` (Commit `9f646ae56ba18ca4e6c427f3baaaa9be4bf16e60`, Bug b/558810278), `9.4.28`, `9.4.33`, `9.5.21-dev`, `9.5.21`, `9.5.22` sowie `agp-9.5.0` bis `agp-9.5.3`; die Wurzelseite führt `9.5.22` und `agp-9.5.3` als jüngste. Ob eine davon den API-37-Support enthält, habe ich nicht geprüft. *Nachgewiesen:* R8-`main` kennt `AndroidApiLevel.CINNAMON_BUN` (`BackportedMethodRewriter.java`), und CINNAMON_BUN ist API 37.0 (Android-Developers-Referenz `WearApiVersionHelper`). Ein eigener Upstream-Commit `3619955b1ab9af06a1d7cb503110ed9d37e9e2f1` „Add Android API 37.1 (incl. lib-core, API database, DEX VM, CI)“ zeigt, dass 37.1 getrennt von 37.0 nachgezogen wurde (Datum nicht ermittelt). Shade braucht 37.0. | <https://r8.googlesource.com/r8/+/master/src/main/java/com/android/tools/r8/ir/desugar/BackportedMethodRewriter.java>, <https://r8.googlesource.com/r8/+/3619955b1ab9af06a1d7cb503110ed9d37e9e2f1>, <https://developer.android.com/reference/androidx/wear/utils/WearApiVersionHelper> |
| Offizielles Maven-Artefakt verfügbar | **Nicht überprüfbar.** *Nachgewiesen* (offizielle README): „Stable release versions and `-dev` versions are available from the Google Maven repository“ unter `maven.google.com/web/index.html#com.android.tools:r8`, zusätzlich als Spiegel `https://storage.googleapis.com/r8-releases/raw/<version>/r8lib.jar`. Ob `com.android.tools:r8:9.1.35` wirklich existiert, POM und JAR abrufbar sind und die Version zum Tag passt, habe ich nicht geprüft. `9.1.35` trägt kein `-dev`-Suffix (*Nachgewiesen* an der Versionsbezeichnung); ob es als stabil veröffentlicht wurde, ist nicht geprüft. | R8-README |
| Override-Syntax für unser Projekt | **Nachgewiesen** (aktuelle README, Abschnitt „Replacing R8 in Android Gradle plugin“, gleiche Aussage in den Tag-Fassungen `9.5.22`, `9.4.x`, `9.2.34`): AGP bringt R8 eingebettet in der `builder.jar` aus `com.android.tools.build:builder:<AGP-Version>` mit. Der Override gehört in die **oberste `settings.gradle`** (oder `.kts`). Die Beispielsyntax gilt dort ausdrücklich für beide Dateiarten. Der Block ist in Groovy mit Klammer-Aufruf `classpath("…")` gültig. Details im nächsten Abschnitt. | <https://r8.googlesource.com/r8/> |
| Hinweise auf AGP-9.1.1-Inkompatibilität | **Kein konkreter Hinweis gefunden** (kein Nachweis für Probleme, aber auch kein Nachweis für Verträglichkeit). *Wahrscheinlich geringes Risiko:* AGP 9.1.1 bündelt laut Build #81 D8 9.1.31, `9.1.35` liegt in derselben Minor-Linie. Gegenbeispiel für größere Sprünge: AGP 9.2.0 lieferte `ClassNotFoundException … RecordTag`, Fix in 9.2.1 (Issue #504996348). Die AGP-9.3.0-Release-Notes nennen R8-Issues, u. a. „Duplicate mapping with R8 9.1“ (#485558707), „dex files that fail verification“ (#514117718), „R8: VerifyError on Android 4.4“ (#506912893). Deren Einordnung (bekannt oder behoben) habe ich nicht abschließend geprüft; sie betreffen vermutlich Shrinking, also die nie gebaute Release-Variante (Debug: `minifyEnabled false`). | AGP-Release-Notes (Quellen unten) |

#### Korrektur zu meinem früheren AP9-Abschnitt

Option A nannte `build.gradle` (`buildscript`-Classpath) plus `gradle.properties` als Einbindung. Das stützte sich auf ein Beispiel aus einer Google-Maps-Migrationsanleitung und ist **nicht** der in der R8-Dokumentation vorgesehene Weg. Maßgeblich ist die R8-README: Override in `settings.gradle`. Mein früherer Text bleibt als Verlauf stehen, ist aber für die Einbindung **überholt**.

#### Passende Syntax und theoretischer Diff für `settings.gradle`

Aktueller Stand von `settings.gradle` (*Nachgewiesen*, 2 Zeilen): `include ':IconLoader'` und `project(':IconLoader').projectDir = new File(rootDir, 'iconloaderlib')`. Die Version `9.1.35` ist ein **Platzhalter**: Sie darf erst eingesetzt werden, wenn sie nach dem nächsten Abschnitt bestätigt ist. Nur theoretisch, **nicht umgesetzt**:

```diff
--- a/settings.gradle
+++ b/settings.gradle
@@ -1,2 +1,14 @@
+pluginManagement {
+    buildscript {
+        repositories {
+            google()
+            mavenCentral()
+        }
+        dependencies {
+            classpath("com.android.tools:r8:9.1.35")
+        }
+    }
+}
+
 include ':IconLoader'
 project(':IconLoader').projectDir = new File(rootDir, 'iconloaderlib')
```

- **Bleiben die `include`-Zeilen unverändert darunter?** *Wahrscheinlich ja:* Der Block ändert nur die Plugin-/Klassenpfad-Auflösung und berührt weder `include` noch `projectDir`. Er steht oben, weil `pluginManagement` nach der Gradle-Regel vor anderen Anweisungen der Settings-Datei stehen muss (*Wahrscheinlich*, aus Kenntnis, in dieser Sitzung nicht neu belegt).
- **Nicht ändern:** `build.gradle` (`GRADLE_CLASS_PATH`) und `gradle.properties` bleiben unverändert.
- *Wahrscheinlich, aber nicht belegt:* Shade lädt AGP über den klassischen `buildscript`-Block in `build.gradle` (`apply plugin`). Die README beschreibt den Override allgemein für AGP. Dass der Classpath aus `settings.gradle` dafür greift (der Settings-Classpath ist Elternschicht der Projektskripte), ist plausibel, aber für genau diese Kombination nicht belegt. Der Erfolg zeigt sich nur im Build, nämlich am D8-Marker im APK (`~~D8{… "version":"…"}`).

#### Definitive Prüfung (*Empfehlung*, read-only, lokal oder durch ChatGPT mit Git-Zugriff)

```
git clone https://r8.googlesource.com/r8 && cd r8
git merge-base --is-ancestor e2b5855c934224889762e8de0515c43102d9d695 9.1.35 && echo ENTHALTEN || echo NICHT-ENTHALTEN
git tag --contains e2b5855c934224889762e8de0515c43102d9d695 | sort -V | head -20
git log 9.1.35 --oneline --grep="Add support for API level 37"          # falls Cherry-Pick mit anderem Hash
git show 9.1.35:src/main/java/com/android/tools/r8/utils/AndroidApiLevel.java | grep -n "CINNAMON_BUN\|LATEST"
curl -sI https://dl.google.com/dl/android/maven2/com/android/tools/r8/9.1.35/r8-9.1.35.pom | head -1
curl -sI https://dl.google.com/dl/android/maven2/com/android/tools/r8/9.1.35/r8-9.1.35.jar | head -1
curl -s  https://dl.google.com/dl/android/maven2/com/android/tools/r8/maven-metadata.xml | grep -o "<version>9\.1\.[0-9]*</version>"
```

Auswertung: `ENTHALTEN` oder ein Treffer bei `--grep` belegt den Quellstand. `git tag --contains` liefert die ersten Tags mit dem Commit. Bei Cherry-Picks bleibt `--is-ancestor` negativ, dann zählt der `--grep`-Treffer. HTTP `200` für POM und JAR belegt die Maven-Verfügbarkeit, `maven-metadata.xml` listet die Versionen der 9.1-Linie.

#### Verbleibende Unsicherheiten

1. Ob Tag `9.1.35` den API-37-Support enthält (Abstammung oder Cherry-Pick) und welche stabile Version ihn zuerst enthält.
2. Ob `com.android.tools:r8:9.1.35` auf Google-Maven mit POM und JAR existiert und zum Tag passt.
3. Ob der Settings-Override mit Shades klassischem `buildscript`-Aufbau greift.
4. Ob R8 9.1.35 mit AGP 9.1.1 problemlos zusammenarbeitet (kein Gegenbeleg gefunden, kein Positivbeleg).
5. Ob `min-api 37` nach dem Austausch tatsächlich ohne die 61 Meldungen durchläuft.

#### Abschließende Empfehlung

**Weitere Prüfung erforderlich.** Der R8-Override über `settings.gradle` ist als Mechanismus offiziell belegt und technisch passend. Die konkrete Version `9.1.35` ist aber **nicht ausreichend belegt**, weder der API-37-Support noch das Maven-Artefakt. Nächste Schritte: (1) die Prüfbefehle oben ausführen und das Ergebnis eintragen, (2) bei Bestätigung ein eigenes, freizugebendes Arbeitspaket mit genau dem Diff oben und einem CI-Lauf, Erfolgskriterium: D8-Marker zeigt die neue Version und die 61 Meldungen entfallen, danach Gerätetest-Smoke (Start, Einstellungen, Zurück). Wenn `9.1.35` den Commit nicht enthält, die erste Version der 9.1-Linie aus `git tag --contains` wählen (gleiche Minor-Linie wie die gebündelte 9.1.31), erst danach höhere Linien. **Keine Umsetzung ohne gesonderte Freigabe.**

#### Quellen (Nachtrag)

- R8-README (aktuelle Fassung, Override in `settings.gradle`, Google Maven „preferred“): <https://r8.googlesource.com/r8/>; Tag-Fassungen: <https://r8.googlesource.com/r8/+/refs/tags/9.5.22>, <https://r8.googlesource.com/r8/+/refs/tags/9.4.28>, <https://r8.googlesource.com/r8/+/refs/tags/9.4.33>, <https://r8.googlesource.com/r8/+/9f646ae56ba18ca4e6c427f3baaaa9be4bf16e60> (Tag `9.2.34`).
- R8-Commit „Add Android API 37.1 …“: <https://r8.googlesource.com/r8/+/3619955b1ab9af06a1d7cb503110ed9d37e9e2f1>.
- R8-`main`, `CINNAMON_BUN`: <https://r8.googlesource.com/r8/+/master/src/main/java/com/android/tools/r8/ir/desugar/BackportedMethodRewriter.java>.
- CINNAMON_BUN = API 37.0: <https://developer.android.com/reference/androidx/wear/utils/WearApiVersionHelper>.
- AGP-9.3.0-Release-Notes (R8-Issues, „D8 9.2.14“ #558810278): <https://developer.android.com/build/releases/agp-9-3-0-release-notes>; AGP 9.2.0 (Issue #504996348): <https://developer.android.com/build/releases/past-releases/agp-9-2-0-release-notes>.


### AP9 – unabhängiger Nachtrag von ChatGPT (2026-12-06): API37-fähiger stabiler R8-Kandidat gefunden

**Rahmen:** reine Recherche und Dokumentation; keine Shade-Code-/Gradle-/Workflowänderung, kein Build.

- **Nachgewiesen:** Der stabile R8-Tag `9.2.14` zeigt auf Commit `b159b01e1cdc38c1106be42aeebfb7f44397dad1` (Versionscommit 07.04.2026): https://r8.googlesource.com/r8/+/refs/tags/9.2.14
- **Nachgewiesen:** Die Commit-Historie von 9.2.14 enthält den Upstream-Commit `e2b5855c934224889762e8de0515c43102d9d695` „Add support for API level 37“ (31.03.2026). Dieser Commit ändert ausdrücklich `src/main/java/com/android/tools/r8/utils/AndroidApiLevel.java`, `DexVersion.java`, API-Datenbank und SDK-37-Referenzen. Historie: https://r8.googlesource.com/r8/+/b159b01e1cdc38c1106be42aeebfb7f44397dad1
- **Ergebnis:** R8 9.2.14 ist ein stabiler, nachweislich API-37-fähiger Kandidat. Dies ist die früheste stabile Version, die in dieser Recherche konkret nachgewiesen wurde; eine vollständige Prüfung aller denkbaren Releasezweige wird nicht behauptet.
- R8 9.1.35 ist weiterhin nachweislich ungeeignet. Die sichtbare 9.1-Historie bis 9.1.37 enthält den API-37-Support-Commit nicht; damit ist die 9.1-Linie derzeit kein belegter Kandidat.
- Der Tag 9.2.14 enthält die offizielle R8-README mit dem dokumentierten Override in der Top-Level-`settings.gradle` über `pluginManagement { buildscript { repositories { mavenCentral(); maven { url = uri("https://storage.googleapis.com/r8-releases/raw") } }; dependencies { classpath("com.android.tools:r8:<version>") } } }`.
- **Noch offen:** Die konkrete Auflösung von POM/JAR für 9.2.14 konnte nicht direkt durch den Webzugriff bestätigt werden. Die README beschreibt stabile Google-Maven-Releases und den R8-CI-Maven-Endpunkt, aber der exakte Artefaktabruf wurde hier nicht erfolgreich ausgeführt.
- **Noch offen und wesentlich:** R8 9.2.14 mit AGP 9.1.1 ist nicht als kompatible Kombination nachgewiesen. Das kann nur ein isolierter CI-Build belegen. AGP/Gradle bleiben unverändert.

**Nächster Schritt:** vor Umsetzung die Artefaktauflösung für `com.android.tools:r8:9.2.14` bestätigen und dann – nach ausdrücklicher Freigabe – ausschließlich `settings.gradle` um den offiziellen Override ergänzen. Ein einzelner CI-Build soll zeigen: grün, DEX-Marker `version":"9.2.14"`, D8/API37-Warnungen von 61 auf 0. Bei Fehler keine Folgeänderungen, sondern Override zurücknehmen.

**Keine Umsetzung und kein Build freigegeben.**


### AP9 – Stand der Umsetzung (2026-12-06)

- *Nachgewiesen (Repo):* Commit `a3f1920d7` „AP9: API-37-fähiges R8 9.2.14 für CI-Test einbinden“ ändert **ausschließlich `settings.gradle`** (+14 Zeilen). Der Vergleich `fed77dda..a3f1920` über `buildSrc`, `build.gradle`, `gradle.properties`, `settings.gradle`, `shade`, `iconloaderlib` und `.github` zeigt nur diese eine Datei. Inhalt: `pluginManagement { buildscript { repositories { mavenCentral(); maven { url = uri("https://storage.googleapis.com/r8-releases/raw") } }; dependencies { classpath("com.android.tools:r8:9.2.14") } } }` vor den bestehenden `include`-Zeilen.
- **Das überholt** die Sätze „Keine Umsetzung und kein Build freigegeben“ im ChatGPT-Abschnitt und „keine Umsetzung ohne Freigabe“ in meinem Nachtrag. Wer die Umsetzung freigegeben hat, ist im Bericht nicht dokumentiert (*Nicht ermittelbar* aus dem Bericht). Der Commit existiert und ist ausdrücklich als CI-Test gekennzeichnet.
- **Nachweis zu den R8-Versionen stammt von ChatGPT** (Commits `c34dc5764`, `2f8bc370f`, `347046519`, Quelle `r8.googlesource.com`, Tag `9.2.14` = Commit `b159b01e1cdc38c1106be42aeebfb7f44397dad1`). Ich habe diese Git-Nachweise nicht selbst nachgeprüft, mir fehlt dafür der Zugriff.
- *Nachgewiesen (lokal, 2026-12-06):* Gradle 9.3.1 wertet das neue `settings.gradle` ohne Syntaxfehler aus. Der Block `pluginManagement { buildscript { … } }` wird akzeptiert, und Gradle versucht, `com.android.tools:r8:9.2.14` als Classpath-Konfiguration des Settings-Skripts aufzulösen („Required by: settings file 'settings.gradle'“). Die erste Anfrage geht an Maven Central (`https://repo.maven.apache.org/maven2/com/android/tools/r8/9.2.14/r8-9.2.14.pom`). Im Sandbox-Netz scheitert sie an der Namensauflösung. Ob das Artefakt dort oder im zweiten Repository (`storage.googleapis.com/r8-releases/raw`) liegt, habe ich **nicht** geprüft.
- *Wahrscheinlich, aber nicht belegt (Risiko):* Die Repositoryliste enthält kein `google()`. Die R8-README nennt stabile Versionen auf Google-Maven. Ob `9.2.14` über Maven Central oder den r8-releases-Endpunkt auflösbar ist, zeigt erst der CI-Lauf. Das Fehlerbild wäre ein Auflösungsfehler in der Settings-Phase, wie er lokal auftritt, nur mit Netz.
- **Offen:** CI-Ergebnis für `a3f1920` (Build-Nummer vom Nutzer nachzutragen). Erfolgskriterien laut ChatGPT: Build grün, DEX-Marker `"version":"9.2.14"`, D8-Meldung von 61 auf 0. Die Verträglichkeit von R8 9.2.14 mit AGP 9.1.1 ist nicht nachgewiesen. Bei Fehler: Override zurücknehmen, keine Folgeänderungen.
- **Folge für lokale Diagnosen:** Solange der Override aktiv ist, endet jeder lokale Gradle-Lauf in dieser Sandbox schon in der Settings-Phase, noch vor `buildSrc`.


### AP5 – lokaler Diagnoselauf mit `--warning-mode all` (2026-12-06)

**Art:** einmalige, rein diagnostische Untersuchung. Keine Änderung an Code, Gradle, Manifesten, Ressourcen oder Workflow, keine Abhängigkeitsupdates, kein Commit eines Builds. Gebaut wurde in Wegwerf-Kopien (`git archive HEAD` nach `/tmp`), der Klon blieb unverändert.

**Geprüfte Stände:**
- **`fed77dda`** (lokaler Stand beim ersten Lauf, **veraltet**): vollständiger Befehl, Ergebnisse siehe Tabelle. ChatGPT hat zu Recht darauf hingewiesen, dass der tatsächliche Remote-HEAD zu diesem Zeitpunkt bereits `a3f1920d` mit R8 9.2.14 war.
- **`a3f1920d`** (Remote-HEAD): vollständiger Befehl und zusätzlich `gradle help`. Der Lauf bricht in der Settings-Phase ab (Auflösung von `com.android.tools:r8:9.2.14`, siehe AP9-Stand). Es wurden **keine** Gradle-Deprecation-Warnungen ausgegeben (0 Treffer in 27 Zeilen ohne Stacktrace).
- **Zusammenhang:** `buildSrc/build.gradle` ist zwischen beiden Ständen **byte-identisch** (`git diff` leer). Die beiden Warnungen unten gelten damit auch für den Remote-HEAD, auch wenn sie dort wegen des früheren Abbruchs nicht mehr ausgegeben werden. *Nachgewiesen* (Dateiidentität), nicht erneut emittiert.

**Befehl:** `gradle --no-daemon --warning-mode all --stacktrace assembleShadeCustomUIDebug`, Gradle 9.3.1 (aus den GitHub-Releases nach `/tmp`, im Klon nicht installiert), JRE 21. Logs nur in der Sandbox (`/tmp/shade-ap5-warning-mode-all.log` mit 1127 Zeilen für `fed77dda`, `/tmp/shade-ap5c-warning-mode-all.log` mit 476 Zeilen für `a3f1920`), nicht im Repo.

**Erfasste Gradle-Deprecation-Warnungen (Stand `fed77dda`, Gradle 9.3.1):**

| # | Warnungstext (Kern) | Datei/Zeile | Ursache | Herkunft | Einstufung | Empfehlung |
|---|---|---|---|---|---|---|
| 1 | „Declaring dependencies using multi-string notation has been deprecated. This will fail with an error in Gradle 10. Please use single-string notation instead: "com.google.guava:guava:24.1-jre"“ | `buildSrc/build.gradle:12` | `implementation group: 'com.google.guava', name: 'guava', version: '24.1-jre'` | Eigenes Shade-Gradle-Skript | **Gradle-10-Inkompatibilität** (wird dort zum Fehler) | Single-String-Notation (AP10, nicht freigegeben). Eng begrenzt und sicher, Nachweis nur per CI-Lauf. |
| 2 | Dieselbe Meldung mit `"org.smali:smali:2.2.5"` | `buildSrc/build.gradle:13` | `implementation group: 'org.smali', name: 'smali', version: '2.2.5'` | Eigenes Shade-Gradle-Skript | **Gradle-10-Inkompatibilität** | wie 1, im selben Paket |

Upgrade-Anleitung zu beiden: <https://docs.gradle.org/9.3.1/userguide/upgrading_version_9.html#dependency_multi_string_notation>. Es gab **keine** AGP-, Plugin- oder Abhängigkeitswarnungen, weil der Lauf davor abbrach.

**Warum die Diagnose nicht vollständig ist (*Nachgewiesen*):**
- Abbruch bei `fed77dda`: `:buildSrc:compileJava` scheitert, weil die Umgebung nur ein JRE enthält („Toolchain installation '/usr/lib/jvm/java-21-openjdk-amd64' does not provide the required capabilities: [JAVA_COMPILER]“). Auch mit JDK ginge es nicht weiter: Maven Central, Google-Maven, `plugins.gradle.org` und `services.gradle.org` sind aus der Shell nicht erreichbar, es gibt kein Android-SDK.
- **Nicht ausgewertet, damit weiter offen:** `build.gradle` (Hauptprojekt), `shade/shade.gradle`, `shade/smali.gradle`, `iconloaderlib/build.gradle`, AGP-Warnungen, Warnungen aus Plugins und Abhängigkeiten. Die Befunde B1 bis B3 (`applicationVariants`, `newDsl=false`, `SmaliTask`) sind damit weiterhin weder belegt noch widerlegt.
- Die Warnungen 1 und 2 erklären die Sammelmeldung „Deprecated Gradle features were used in this build, making it incompatible with Gradle 10“ aus den CI-Logs #80 und #81 **zumindest teilweise**. Ob es weitere Quellen gibt, ist ungeklärt.

**Empfehlung:** Den Lauf auf einem Rechner mit JDK 17, Android-SDK und Internet wiederholen (am besten auf dem Stand vor oder ohne den R8-Override, sonst gilt das Ergebnis erst nach dessen Auflösung) und das Log einfügen, oder `--warning-mode all` einmal in der CI freigeben. Bis dahin keine Maßnahme außer AP10 begründen und B1 bis B3 unverändert lassen.


### AP9 – CI-Ergebnis mit R8 9.2.14 (Build #95, 2026-12-06)

**Remote-Stand:** Branch `claude/source-modernization`, Quellcommit `76cc0a731d584ca4377d391ab64482e3ad415ec0`. Der Commit enthält den R8-Override aus `a3f1920d72515b1ba97d9b962da692766cd77bc7`.

- **CI:** Build **#95**, Run `47695539982`, Ergebnis `completed/success`.
- **Job:** `DSK-signed Shade test APK`, Job-ID `146227540748`; alle Schritte erfolgreich.
- **APK-Artefakt:** `Shade-android17-compat-debug`, Artifact-ID `16007595034`, SHA-256 des ZIP-Artefakts `0748411962765e7c3a8d0b9da9d53fed06c43a90c9e73a79c6c917cc975dead3`. Ablaufdatum 2026-12-13.
- **APK-SHA-256:** `0841670721e67422983e5560d39c79b780aeb5c4908c3794f54020248e49cd27`.
- **Signatur:** CI-Prüfschritt `Verify DSK signature` erfolgreich.
- **DEX-Prüfung:** alle **20 von 20** DEX-Dateien enthalten `~~D8{"backend":"dex","compilation-mode":"debug","has-checksums":true,"min-api":37,"version":"9.2.14"}`.
- **API-37-Warnungen:** Im vollständigen Joblog **0** Treffer für „An API level of 37 is not supported by this compiler“ (vorher 61 in Build #81).

**Bewertung:** R8 9.2.14 wird tatsächlich verwendet, setzt weiterhin `min-api=37`, baut mit AGP 9.1.1 erfolgreich und beseitigt die 61 D8/API-37-Warnungen. AP9 ist technisch abgeschlossen. Ein Gerätetest von Build #95 ist noch nicht gemeldet; Build #94 wurde vom Nutzer bereits erfolgreich installiert und gestartet.

Build: https://github.com/Chialya/Shade/actions/runs/47695539982

### AP5 – CI-Protokollprüfung und vollständige Warnungsausgabe vorbereitet (2026-12-07)

#### Befunde aus Build #95

Der vollständige Joblog des erfolgreichen Build #95 wurde geprüft. Der Workflow rief Gradle noch **ohne** `--warning-mode all` auf. Deshalb bleibt die Gradle-Meldung „Deprecated Gradle features were used in this build, making it incompatible with Gradle 10“ aggregiert; die Einzelursachen sind im normalen Log nicht vollständig enthalten.

Im vorhandenen CI-Log sichtbare AGP-/Gradle-Plugin-Warnungen:

| Befund | Quelle im Repository | Ausgabe |
|---|---|---|
| `android.builtInKotlin=false` deprecated; Entfernung in AGP 10.0 | `gradle.properties` | explizite AGP-Warnung |
| `android.newDsl=false` deprecated; Entfernung in AGP 10.0 | `gradle.properties` | explizite AGP-Warnung |
| `android.enableJetifier=true` deprecated; Entfernung in AGP 10.0 | `gradle.properties` | explizite AGP-Warnung |
| `publishNonDefault` deprecated und wirkungslos | `iconloaderlib/build.gradle`, `publishNonDefault true` | explizite AGP-Warnung |

Weitere, **nicht als Gradle-10-Deprecations gleichzusetzende** Meldungen:
- Java-Compiler meldet sechs veraltete Android-APIs in `iconloaderlib` (u. a. `Resources.getDrawableForDensity`, `Outline.setConvexPath`, `PackageInfo.versionCode`, `PackageManager.GET_UNINSTALLED_PACKAGES`).
- `buildSrc/src/main/java/smali/SmaliTask.java` verwendet/überschreibt eine veraltete Java-API.
- Ressource `amirz.shade.debug:string/folder_name` wird wegen fehlendem Standardwert entfernt.
- JKS-Format-Hinweis stammt von `keytool`; Node.js-/Action-Warnungen stammen aus GitHub Actions, nicht aus Shade/Gradle.

#### Bereits belegte Gradle-10-Ursachen aus dem lokalen Diagnoselauf

Die beiden in B8 erfassten Meldungen aus `buildSrc/build.gradle` bleiben im aktuellen Remote-Stand relevant: die Datei ist unverändert. Betroffen sind die mehrteiligen Dependency-Deklarationen für `com.google.guava:guava:24.1-jre` (Zeile 12) und `org.smali:smali:2.2.5` (Zeile 13). Diese Notation ist veraltet und wird unter Gradle 10 zum Fehler. Die Warnungen wurden im lokalen Lauf auf `fed77dda` tatsächlich ausgegeben; Claudes Lauf auf aktuellem `a3f1920` brach zuvor beim Auflösen des R8-Overrides in der Settings-Phase ab. Die BuildSrc-Datei ist zwischen diesen Ständen byte-identisch. Im normalen CI-Log #95 werden diese Einzelwarnungen nicht angezeigt, weil `--warning-mode all` fehlte.

#### Gezielte CI-Diagnose

- Workflowdatei `.github/workflows/shade-ci.yml`: den Gradle-Aufruf um `--warning-mode all` ergänzt; ansonsten keine Workflow-, Runner-, Action-, SDK-, Signierungs- oder Secret-Änderung.
- Zweck: nächster CI-Lauf gibt alle Gradle-Deprecations samt Verursacher aus. Die Option ändert nicht die Build-Konfiguration oder das APK-Verhalten.
- Bisher nicht abschließend ausgewertet und damit offen: mögliche weitere Gradle-10-Warnungen, `applicationVariants`, `shade/smali.gradle`-Task-Verdrahtung sowie Warnungen aus Plugins/Abhängigkeiten.
- Nach dem nächsten CI-Lauf die Warnungen anhand Quelle/Zeile einordnen. Noch keine der genannten Warnungen pauschal entfernen oder modernisieren.

