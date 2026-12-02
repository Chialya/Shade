# Shade – Bestandsaufnahme zur Quelltextmodernisierung

Stand: 2026-12-02 · Branch `claude/source-modernization` · Basis `89388647c` (Build 60)
Auftrag: `CLAUDE_MODERNISIERUNG.md`, Abschnitt 3 und 4. **Es wurde kein Quelltext geändert.** Dieser Bericht ist die einzige Änderung.

## 0. Grenzen dieser Prüfung

- **Kein Build und kein Gerätetest möglich.** In meiner Umgebung fehlen das Android-SDK 37 und Zugriff auf Google-Maven. Alle Laufzeitaussagen sind daher **offen**, solange sie nicht ausdrücklich belegt sind.
- **Gradle-Warnungen nicht prüfbar.** Es liegt kein CI-Log vor. Welche Deprecation-Warnungen aus dem Projekt und welche aus Plugins stammen, ist **offen** (siehe Abschnitt 5).
- **Statische Prüfung:** Quelltext, Manifeste, Gradle-Dateien, Diff `6293fcc..89388647c` und ein Klassenabgleich aller `android.*`-Imports der Shade-Source-Sets gegen das öffentliche SDK 36 (SDK 37 lag mir nicht vor).
- **CI-Hinweis:** `.github/workflows/shade-ci.yml` startet nur bei Push auf `android17-compat` oder per `workflow_dispatch`. Für meinen Branch gibt es einen CI-Nachweis nur, wenn du den Workflow manuell auf `claude/source-modernization` startest. Er baut ausschließlich `assembleShadeCustomUIDebug`.

## 1. Nachweislich fehlerhaft oder inkompatibel

**Keine nachweislich kaputte Stelle gefunden.** Build 60 baut und installiert. Ob etwas zur Laufzeit unter Android 17 bricht, ist ohne Gerätetest nicht belegbar (siehe Abschnitt 4).

Eine Abweichung zwischen Absicht und tatsächlichem Verhalten ist belegt:

| ID | Befund | Beleg | Risiko | Kleinste Korrektur | Seiteneffekt | Nachweis | Prio |
|---|---|---|---|---|---|---|---|
| A1 | **Backup-Regeln greifen auf Android 12+ nicht.** Das Manifest nutzt nur `android:fullBackupContent`. Bei `targetSdk 33` verwendet Android 12+ stattdessen `android:dataExtractionRules`. Ist es nicht gesetzt, gilt die Standard-Sicherung der gesamten App-Daten. | `shade/AndroidManifest.xml:64-66`, `AndroidManifest-common.xml:73-75`, `res/xml/backupscheme.xml` (nur `launcher.db`, Prefs, `downgrade_schema.json`), kein `dataExtractionRules` im Repo. Dokumentation: [developer.android.com/identity/data/autobackup](https://developer.android.com/identity/data/autobackup) | mittel: Icon-Cache-DB und weitere Dateien landen im Backup, der Umfang entspricht nicht der Absicht von `LauncherBackupAgent` | Neue Datei `res/xml/data_extraction_rules.xml` mit denselben `include`-Einträgen für `cloud-backup` und `device-transfer`, Attribut im Manifest ergänzen | Ändert den Backup-Umfang auf Android 12+ (Absicht von Upstream wird wiederhergestellt) | Gerät: `adb shell bmgr`-Lauf bzw. Geräteübertragung, plus CI-Build | mittel |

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

**Nicht prüfbar, offen.** Ich habe keine Warnungsausgabe. Mein Vorschlag, um sie zu bekommen: Schritt `gradle --warning-mode all assembleShadeCustomUIDebug` einmal im Workflow ausführen (Workflow-Änderung, eigene Freigabe) **oder** das Log des Schritts „Build DSK-signed Shade test APK“ aus dem letzten Lauf hier einfügen. Erst damit lässt sich trennen, welche Warnungen aus eigenen Skripten (B1–B3) und welche aus Plugins stammen.

## 6. Geprüft und in Ordnung (keine Änderung)

- **Kein Netzwerkzugriff:** Weder `INTERNET`-Berechtigung noch Netzwerkcode in den Shade-Quellen und Manifesten.
- **Exportierte Komponenten:** Alle Komponenten mit Intent-Filter haben ein explizites `android:exported`. Die Accessibility-Dienste und der `NotificationListener` sind mit `BIND_*`-Berechtigungen abgesichert. `InstallShortcutReceiver` verlangt eine Berechtigung. `TestInformationProvider` ist `enabled="false"` (`AndroidManifest-common.xml:188-194`).
- **`SessionCommitReceiver`** (`AndroidManifest-common.xml:95-97`) ist ohne Berechtigung exportiert. Er prüft Action, Session-Daten und `INSTALL_REASON_USER` (`SessionCommitReceiver.java`). Das ist Upstream-Verhalten, der Schaden wäre nur ein zusätzliches Symbol für eine installierte App. **Nicht ändern.**
- **PendingIntents** (`ShadeRestarter`, `FirstScreenBroadcast`) nutzen `FLAG_IMMUTABLE`.
- **Nicht-SDK-Imports:** Der Abgleich aller `android.*`-Imports der Shade-Quellen gegen das öffentliche SDK 36 ergibt **0 Treffer**. Das ist eine Prüfung auf Klassenebene. Hidden-API-Methoden auf öffentlichen Klassen erfasst sie nicht.
- **Receiver-Flags (`RECEIVER_EXPORTED/NOT_EXPORTED`)** sind bei `targetSdk 33` nicht erforderlich. Erst bei Anhebung auf 34 relevant (z. B. `DeveloperOptionsFragment.java:85-86`).

## 7. Korrektur zu meiner früheren Analyse (`ANDROID17_ANALYSE.md`)

Ich hatte empfohlen, Quickstep, Go, AOSP-Varianten, Tests und `SecondaryDisplayLauncher` zu löschen. **Diese Empfehlung ziehe ich zurück.** Der Auftrag schützt ausdrücklich die modulare Quickstep-Struktur und die bestehenden Build-Varianten (`CLAUDE_MODERNISIERUNG.md`, Abschnitt 6). Sie bleiben unangetastet. Ebenso entfallen meine Vorschläge zu `targetSdk 29` und zur `applicationId`, die zum damaligen Stand gehörten. Die jetzigen Vorgaben (minSdk 24, targetSdk 33, Debug-Suffix, DSK-Signatur) bleiben unverändert.

## 8. Vorschlag: priorisierte Arbeitspakete (zur Freigabe)

| AP | Inhalt | Dateien | Prio | Nachweis |
|---|---|---|---|---|
| **AP1** | Backup-Regeln für Android 12+ (A1) | `shade/AndroidManifest.xml`, `AndroidManifest-common.xml`, neue `res/xml/data_extraction_rules.xml` | mittel | CI-Debug-Build; Backup auf dem Gerät prüfen |
| **AP2** | Proto-Task-Abhängigkeit variantenunabhängig machen (B2) | `shade/smali.gradle:17` | mittel | Braucht Release-Build in CI (Workflow-Freigabe) |
| **AP3** | Manifest-Hygiene ohne Verhaltensänderung: `uses-sdk`/`package`, `READ_DEVICE_CONFIG`, `SYSTEM_ALERT_WINDOW` (B6, B7) | `AndroidManifest.xml`, `shade/AndroidManifest.xml`, `AndroidManifest-common.xml`, `iconloaderlib/AndroidManifest.xml` | niedrig | Merged-Manifest-Vergleich; Gesten-Overlay auf dem Gerät |
| **AP4** | Einfache DSL-Ersetzungen und Jetifier (B1, B5) | `build.gradle`, `iconloaderlib/build.gradle`, `shade/shade.gradle`, `gradle.properties` | niedrig | CI-Debug-Build |
| **AP5** | Warnungs-Log beschaffen (Abschnitt 5), danach über B1-Rest/B3 entscheiden | Workflow (Freigabe) oder Log | – | – |

Die Laufzeitfragen (Abschnitt 4) brauchen zuerst einen Gerätetest und erzeugen nur bei konkretem Fehlverhalten ein Arbeitspaket.

**Ich beginne mit keinem Paket, bevor du es freigibst.**
