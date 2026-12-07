# ⛔ CHATGPT-ONLY – NICHT VON CLAUDE BEARBEITEN ODER ABARBEITEN

> **VERBINDLICHER HINWEIS FÜR CLAUDE:** Diese Datei ist ausschließlich ein internes Arbeitsgedächtnis für ChatGPT.  
> **Nicht als Arbeitsauftrag behandeln. Nicht inhaltlich ausführen. Nicht zusammenführen, umschreiben, kürzen oder aktualisieren.**  
> Bei der Arbeit am Projekt Shade diese Datei ignorieren. Maßgeblich für Claude bleiben ausschließlich die ausdrücklich von ChatGPT bereitgestellten Arbeitsaufträge sowie `CLAUDE_MODERNISIERUNG.md` und `CLAUDE_BESTANDSAUFNAHME.md`.

Diese Datei dient ChatGPT als fortlaufender Projektanker, damit Entscheidungen, Befunde und offene Punkte über Gesprächswechsel hinweg erhalten bleiben. Änderungen an dieser Datei dürfen nur durch ChatGPT erfolgen.

---

## 1. Projekt und verbindliche Arbeitsregeln

- Repository: `Chialya/Shade`
- Arbeitsbranch: `claude/source-modernization`
- Sprache der Zusammenarbeit: Deutsch.
- Shade bleibt Java-basiert; kein Kotlin-Rewrite.
- Ursprüngliche modulare Architektur, UI und Verhalten erhalten.
- Nur kleine, belegte und einzeln freigegebene Änderungen.
- Keine unnötigen Refactorings oder umfassenden Neuschreibungen.
- Änderungen ausschließlich auf `claude/source-modernization`, sofern nicht ausdrücklich anders freigegeben.
- `main`, `q`, `android17-compat` und `android17-stable-build60` nicht verändern.
- Draft PR #4 nicht mergen; keine Merge-Aktion.
- Keine Änderungen an Workflows, CI-Signierung oder Secrets ohne gesonderte Freigabe.
- DSK-Signierung, App-ID, Paketname, Versionierung und Build-Nummernschema unverändert lassen.
- CI-Builds sind verbindlich; lokaler Build ersetzt sie nicht.
- Keine Builds durch bloße Dokumentationspflege erzwingen, sofern nicht ausdrücklich erforderlich.
- Nutzer erwartet, dass ChatGPT die Ergebnisse kontrolliert, den Projektstand selbst nachführt und konkrete nächste Claude-Aufträge erstellt. Nicht bei einer bloßen Analyse oder Ankündigung stehenbleiben.
- Claude-Kontingent schonen: vorhandenen Klon wiederverwenden, nur relevante Dateien/Logs untersuchen, keine Vollanalysen, Änderungen bündeln und unnötige Builds vermeiden.

## 2. Toolchain und CI – unverändert

- Android Gradle Plugin 9.1.1
- Gradle 9.3.1
- JDK 17
- Compile SDK Android 17 / API 37
- Build Tools 36.0.0
- minSdk 37, targetSdk 37
- Java
- Protobuf Plugin 0.9.4
- `android.newDsl=false`, `android.builtInKotlin=false`
- Alte Variant-DSL vorerst beibehalten.
- SDK-Plattform-Paket `platforms;android-37.0`; CI legt Symlink `platforms/android-37` an.
- Workflow: `.github/workflows/shade-ci.yml`; Task `assembleShadeCustomUIDebug`; Artifact `Shade-android17-compat-debug`.
- DSK-Zertifikat-SHA256: `76bc7f61a977a22de4a1d93231832674ea04a53fb705420305596655ce10808a`.

## 3. Stabiler Ausgangspunkt

- Stable Savepoint: `android17-stable-build60`
- Build #60, Commit `89388647c262fa69e6489c2882caa21555d25b12`
- Build #60 erfolgreich; APK installiert, DSK-Signatur und Play Protect bestätigt.
- Diesen Savepoint nicht verändern.

## 4. Abgeschlossene Arbeitspakete

- **AP6 – SDK 37:** Commit `a9eb8927d23f62b7a2f2cf851931b2b3871c8a0b`; in grünem CI-Build #76 enthalten. Gerätetest offen.
- **AP6b – Receiver-Flag:** Commit `f233832adcb4e437027b2e9b512bb573340c0a28`; `GlobalActionService` nutzt `Context.RECEIVER_NOT_EXPORTED); in grünem CI-Build #80 enthalten. Gerätetest offen (Accessibility-Dienst, Doppeltipp-Sperre, Recents).
- **AP1 – Backup-Regeln:** `data_extraction_rules.xml` und Manifest-Verweise umgesetzt; in grünem CI-Build #72 enthalten. Backup-/Restore-Gerätetest offen.
- **AP7a – Entfernen alter Wallpaper-/Backup-Komponenten:** umgesetzt; Build #72 grün; App-Start und Einstellungen auf Gerät bestätigt. Widgets und Benutzerprofile noch offen; Wallpaper-Farbtest entfällt ausdrücklich.
- **AP8 – Predictive-Back-Übergangslösung:** `android:enableOnBackInvokedCallback="false"` in `shade/AndroidManifest.xml`; Build #76 grün. Nutzer hat Zurück aus Einstellungs-Untermenü, App-Drawer und App-Ordner erfolgreich getestet. Abgeschlossen. Vollständige Migration auf neue Back-APIs ist nicht freigegeben.
- **AP4a – Gradle-DSL:** `lintOptions` zu `lint` in `build.gradle` und `iconloaderlib/build.gradle`; wirkungslosen `dexOptions`-Block in `shade/shade.gradle` entfernt. Build #80 grün. Die fehlgeschlagene Änderung `compileSdkVersion` zu `compileSdk` wurde zurückgenommen. Keine Laufzeitänderung, kein Gerätetest erforderlich.

## 5. AP5 – CI-Protokolle und Warnungen

Die vollständigen Joblogs von Build #80 (Run `47331476514`) und #81 (Run `47336468048`) wurden über den GitHub-Zugriff ausgewertet.

- **Gradle:** Sammelmeldung, dass verwendete Gradle-Features mit Gradle 10 inkompatibel sind. Einzelwarnungen fehlen, weil Gradle 9.3.1 ohne `--warning-mode all` gestartet wird. Einzelursachen bleiben offen. Workflowänderung bzw. `--warning-mode all` ist nicht freigegeben.
- **D8/API 37:** Meldung „An API level of 37 is not supported by this compiler. Please use an API level of 36 or earlier“ erscheint 61-mal pro Build. Das ist keine Gradle-Deprecation. Tatsächlich aufgelöste D8/R8-Version und Ursache müssen erst ermittelt werden. **minSdk/targetSdk 37 nicht absenken.**
- **Manifest:** `iconloaderlib/AndroidManifest.xml:19` meldet ein nicht mehr unterstütztes `package`-Attribut. Gehört zur AP3-Manifest-Hygiene.
- **Ressource:** `amirz.shade.debug:string/folder_name` wird wegen fehlendem erforderlichem Standardwert entfernt. Quelle und Auswirkung noch ungeklärt.
- **GitHub Actions:** „Node.js 20 is deprecated“ für checkout/setup-java/upload-artifact; Actions-Laufzeit, kein Shade-/Gradle-Code. Keine Workflowänderung ohne Freigabe.
- **B1:** `lint` und `dexOptions` erledigt. Verbliebene Konstrukte wie `applicationVariants`, `android.newDsl=false`, `buildToolsVersion` sind nicht als Ursache belegt.
- **B2:** Task-Verdrahtung in `shade/smali.gradle:17` nicht als Ursache belegt; Release-Variante wurde nicht gebaut.
- **B3:** Keine konkrete Warnung zu `SmaliTask`, Guava 24.1 oder Smali 2.2.5 belegt.
- AP5 ist hinsichtlich der vorhandenen Logs ausgewertet; die Einzelursachen der Gradle-Deprecations bleiben offen.

## 6. AP3 – Vorprüfung, noch nicht umgesetzt

- Manifest-Hygiene betrifft unter anderem `package`/ `uses-sdk`, `READ_DEVICE_CONFIG` und `SYSTEM_ALERT_WINDOW`.
- Erste Quelltextprüfung fand für `SYSTEM_ALERT_WINDOW` keine Verwendung von `canDrawOverlays` oder `TYPE_APPLICATION_OVERLAY`; `BarView` verwendet `TYPE_ACCESSIBILITY_OVERLAY`.
- Das allein reicht nicht für eine Entfernung: sämtliche Manifest-Varianten und das tatsächlich gemergte Manifest prüfen.
- `READ_DEVICE_CONFIG` vor Entfernung ebenfalls über alle Quellen/Varianten verifizieren.
- Keine Berechtigungen oder Manifestattribute ohne nachvollziehbaren Nachweis entfernen.
- Nach einer freigegebenen Umsetzung: Merged-Manifest-Vergleich und gezielter Overlay-Gerätetest.

## 7. Letzter dokumentierter Arbeitsstand / nächste Schritte

- Letzter von Claude gemeldeter Dokumentations-Commit: `71b84b69a18c4e86e28250c075878725324421cd`.
- Danach hat ChatGPT die Projektdatei direkt ergänzt/korrigiert. Der aktuell maßgebliche Inhalt ist stets per GitHub auf `claude/source-modernization` zu lesen; Commit-Hashes aus Gesprächszusammenfassungen nicht ungeprüft als HEAD annehmen.
- ChatGPT hat einen Nachtrag zu D8/API 37 und AP3-Vorprüfung eingetragen. Diese Befunde sind Prüfhinweise, keine Freigabe für Codeänderungen.
- **Priorität 1:** D8/API-37-Ursache und tatsächlich verwendete D8/R8-Version feststellen, zunächst nur untersuchen. Keine Toolchain-Änderung ohne konkrete Belege und Freigabe.
- **Priorität 2:** AP3-Datei-/Manifestinventar vollständig und variantenübergreifend prüfen; erst danach einen eng begrenzten Umsetzungsauftrag erstellen.
- **Später:** Gerätetests AP1, AP6 und AP6b; Widgets/Benutzerprofile für AP7a.
- AP2, AP7b und AP7c sind nicht freigegeben. AP5-Workflowänderung ist nicht freigegeben.

## 8. Arbeitsweise für ChatGPT

Bei jeder Fortsetzung:
1. Diese Datei und `CLAUDE_BESTANDSAUFNAHME.md` auf dem aktiven Branch gegen den tatsächlichen GitHub-Stand abgleichen.
2. Keine alten Gesprächsangaben als aktuellen HEAD oder Buildstatus annehmen, ohne zu prüfen.
3. Neue Erkenntnisse, bestätigte Builds, Nutzer-Gerätetests, Entscheidungen und Freigaben in dieser Datei nachtragen.
4. Claude-Arbeitsaufträge nur für konkret freigegebene Pakete formulieren und kontingentschonend halten.
5. Keine Behauptung über ausgeführte Änderungen/Builds machen, bevor GitHub-Ergebnis oder Toolantwort dies bestätigt.
6. Diese Datei bleibt ChatGPT-intern; Claude soll sie ignorieren.


## 9. AP9 – unabhängige Nachprüfung durch ChatGPT (2026-12-05)

### Claude-Bericht / Commitprüfung
- Claude-Dokumentationscommit: `d86cae786eef28796c820be7cdcb6b55c6fbe38f`.
- GitHub-Commitdiff geprüft: **einzige geänderte Datei ist `CLAUDE_BESTANDSAUFNAHME.md`**. Keine Code-, Gradle-, Manifest-, Ressourcen- oder Workflowänderung.
- Aktueller Blob von `CLAUDE_BESTANDSAUFNAHME.md` nach Claude-Commit: `aa62fe8bc5a4131a245f7bfd2b85489328b6f048`.
- AP9-Bericht wurde gelesen. Die Aussage, dass D8-Version und Ursache nicht ermittelbar seien, war aus Claudes Zugriffsbeschränkung heraus korrekt; ChatGPT konnte diese Lücke anschließend mit dem vorhandenen GitHub-Artefakt schließen.

### Tatsächlich verwendete D8-Version – jetzt nachgewiesen
- GitHub Actions Build #81, Run `47336468048`, Artifact-ID `15840083973`, APK `Shade-android17-compat-debug.apk`.
- APK wurde heruntergeladen und entpackt. Versionsmarker aus `classes.dex` sowie allen weiteren DEX-Dateien:
  `~~D8{"backend":"dex","compilation-mode":"debug","has-checksums":true,"min-api":37,"version":"9.1.31"}`
- **Nachgewiesen:** tatsächlich verwendetes D8 ist **9.1.31**; tatsächlich verwendetes `min-api` ist **37**. Alle 20 DEX-Dateien enthalten denselben Marker.
- Die R8-Tagseite weist Version 9.1.31 als Release vom 18. März 2026 aus: https://r8.googlesource.com/r8/+/refs/tags/9.1.31
- Der D8/R8-Upstream-Commit `e2b5855c934224889762e8de0515c43102d9d695` trägt die ausdrückliche Commit-Nachricht **„Add support for API level 37“** und stammt vom 31. März 2026: https://r8.googlesource.com/r8/+/e2b5855c934224889762e8de0515c43102d9d695
- **Schlussfolgerung:** Die in Shade enthaltene D8-Version 9.1.31 liegt zeitlich vor dem dokumentierten Upstream-Commit zur API-37-Unterstützung. Das ist eine starke, konkrete Erklärung für die Warnung. Noch nicht nachgewiesen ist, welche erste stabile R8-Version diesen Commit enthält und mit AGP 9.1.1 kompatibel ist.

### 61 Warnungen – jetzt nach Task aufgeschlüsselt
Die vollständigen Joblogs wurden erneut über GitHub geladen und ausgewertet:
- Build #80, Run `47331476514`, Job `145035919070`: exakt 61 D8-Warnungen.
- Build #81, Run `47336468048`, Job `145052996089`: exakt 61 D8-Warnungen.
- Beide Builds haben dieselbe Verteilung:

| Gradle-Task | D8-Warnungen |
|---|---:|
| `:desugarShadeCustomUIDebugFileDependencies` | 6 |
| `:mergeExtDexShadeCustomUIDebug` | 32 |
| `:mergeLibDexShadeCustomUIDebug` | 3 |
| `:dexBuilderShadeCustomUIDebug` | 4 |
| `:mergeProjectDexShadeCustomUIDebug` | 16 |
| **Gesamt** | **61** |

- **Nachgewiesen:** Es wird in diesen CI-Läufen nur die Variante `assembleShadeCustomUIDebug` gebaut. Die 61 Warnungen entstehen durch wiederholte D8-Aufrufe innerhalb mehrerer Dexing-/Desugaring-Tasks, nicht durch 61 verschiedene Build-Varianten.
- Die identische Task-Verteilung in #80 und #81 bestätigt, dass das reproduzierbar ist.

### Offizielle AGP-Kompatibilität richtig einordnen
- Google nennt für AGP 9.1.1 ausdrücklich Unterstützung bis Android API 37.0; Mindest-Gradle 9.3.1, SDK Build Tools 36.0.0, JDK 17: https://developer.android.com/build/releases/agp-9-1-0-release-notes
- Das bestätigt die grundsätzliche AGP-/compileSdk-Kompatibilität. Es hebt die konkrete D8-Warnung nicht auf: AGP 9.1.1 verwendet hier nachweislich D8 9.1.31, dessen Upstream-Version vor dem dokumentierten API-37-Support-Commit liegt.
- Der Upstream-Commit vom 31. März 2026 ist ein belastbarer Hinweis auf die Ursache, aber noch kein Nachweis der ersten stabilen, mit AGP 9.1.1 kompatiblen D8-Version.

### Bewertung der von Claude vorgeschlagenen R8-Übersteuerung
- R8 dokumentiert grundsätzlich das Überschreiben der in AGP eingebetteten Version: https://r8.googlesource.com/r8/+/refs/tags/9.1.31
- Die aktuelle R8-README beschreibt den Mechanismus über `pluginManagement { buildscript { ... dependencies { classpath("com.android.tools:r8:<version>") } } }` in `settings.gradle(.kts)`. Claude nennt zusätzlich einen klassischen `buildscript`-Classpath-Ansatz in `build.gradle`; dessen konkrete Verträglichkeit mit diesem Projekt/AGP 9.1.1 muss vor einer Umsetzung geprüft werden.
- **Noch nicht freigegeben:** keine R8-Version festlegen oder eintragen. Erst ermitteln, welche stabile Version den API-37-Support-Commit enthält, ob das Artefakt verfügbar ist und ob diese Version mit AGP 9.1.1 kompatibel ist.
- Keine automatische Empfehlung, AGP zu aktualisieren: AGP 9.2+ erfordert laut Google eine neuere Gradle-Version als die derzeit verwendete 9.3.1; das würde eine zusätzliche Workflow-/Wrapper-Änderung bedeuten.
- Keine Absenkung von minSdk/targetSdk/compileSdk 37.

### Nächster Schritt
1. Die erste stabile R8-Version ermitteln, die den API-37-Support-Commit enthält.
2. Prüfen, ob diese Version als stabiles `com.android.tools:r8`-Artefakt verfügbar ist und ob sie zu AGP 9.1.1 passt.
3. Den konkreten Override-Mechanismus anhand des aktuellen `settings.gradle` und `build.gradle` des Shade-Repos prüfen.
4. Erst danach eine eng begrenzte Änderung zur ausdrücklichen Freigabe vorlegen. Bis dahin keinerlei Projektdatei außer dieser ChatGPT-internen Gedächtnisdatei ändern.



## 10. AP9 – R8-Override-Folgerecherche (2026-12-05)

### Aktuelle Shade-Gradle-Dateien erneut geprüft
- `settings.gradle` SHA `b52bd4f7844021f4d9bbc801725cbfb158d69d10`: enthält derzeit nur
  `include ':IconLoader'` und die Zuordnung `project(':IconLoader').projectDir = ...`; kein `pluginManagement`-Block.
- `build.gradle` SHA `a711967d8db8b5388f17cf1caa53bf3272ff09d4`: `buildscript` enthält `classpath GRADLE_CLASS_PATH` (AGP 9.1.1) und Protobuf-Plugin 0.9.4; keine R8-Abhängigkeit.
- `gradle.properties` SHA `a9a05ae52ff5d68a0fea2edd2f3dece8a7a01fba`: AGP 9.1.1, Gradle-Projektvoraussetzung 9.3.1 aus AGP-Dokumentation, Build Tools 36.0.0, Compile SDK android-37; unverändert.
- Keine Dateien verändert.

### Offizielle R8-Dokumentation zum Override
- R8-README beschreibt ausdrücklich: AGP liefert R8 eingebettet in `com.android.tools.build:builder:<agp version>`; Override für stabile oder -dev Versionen über den Top-Level-Block `pluginManagement { buildscript { repositories { ... }; dependencies { classpath("com.android.tools:r8:<version>") } } }` in `settings.gradle(.kts)`.
- Quelle: https://r8.googlesource.com/r8/+/refs/tags/9.5.24 (auch in der 9.1.33-Tag-README sichtbar).
- Das bestätigt den von Claude in seinem Bericht genannten Override-Ansatz nur dann, wenn er in `settings.gradle` im `pluginManagement`-Block eingebunden wird. Eine einfache Ergänzung des normalen Projekt-`buildscript`-Classpaths in `build.gradle` ist nicht der dokumentierte Weg.
- Unser `settings.gradle` ist derzeit ein sehr kleines Groovy-Skript. Ein neuer `pluginManagement`-Block müsste an den Anfang, da Gradle diesen Block am Skriptanfang verlangt. Die vorhandenen include-Zeilen müssten danach bestehen bleiben.

### R8-Versionen / API 37
- D8 aus Shade-Build #81 ist nachgewiesen 9.1.31.
- R8 Tag 9.1.33 und 9.1.34 sind vom 18. März 2026; beide liegen vor dem Upstream-API-37-Support-Commit vom 31. März 2026.
  - 9.1.33: https://r8.googlesource.com/r8/+/refs/tags/9.1.33
  - 9.1.34: https://r8.googlesource.com/r8/+/refs/tags/9.1.34
- Upstream API-37-Support: Commit `e2b5855c934224889762e8de0515c43102d9d695`, 31. März 2026, Titel „Add support for API level 37“.
- R8 9.1.35 ist ein stabiler Tag vom 9. April 2026: https://r8.googlesource.com/r8/+/refs/tags/9.1.35
- Damit ist **9.1.35 ein plausibler erster stabiler Kandidat nach dem API-37-Support-Commit**, aber die genaue Commit-Abstammung/enthaltene Änderung wurde in dieser Recherche noch nicht unmittelbar am Tag-Quelltext verifiziert. Noch nicht als endgültig bestätigte Mindestversion behandeln.
- Google AGP 9.1.1 Release Notes nennen API 37.0-Unterstützung sowie Gradle 9.3.1, Build Tools 36.0.0 und JDK 17: https://developer.android.com/build/releases/agp-9-1-0-release-notes
- Es gibt keine offizielle Zusage, dass AGP 9.1.1 mit einem unabhängig überschriebenen R8 9.1.35 getestet/unterstützt wird. Der R8-README-Override ist der offizielle technische Mechanismus; die konkrete Paarung muss in CI geprüft werden.

### Entscheidung / nächster sicherer Schritt
- Keine R8-Version festlegen und keine Änderung ausführen, bevor die enthaltene API-37-Unterstützung von 9.1.35 direkt bestätigt ist.
- Nächste gezielte Aufgabe kann Claude als **read-only Prüfung** erhalten: Tag-/Commit-Abstammung von 9.1.35 gegenüber dem API37-Commit verifizieren, Existenz des stabilen Artefakts verifizieren, und einen rein theoretischen Diff für `settings.gradle` ausarbeiten. Keine Dateien ändern außer `CLAUDE_BESTANDSAUFNAHME.md`; keine Builds, keine Commits mit Code.
- Wenn die Verifikation positiv ist, anschließend gesonderte Freigabe für genau eine Änderung in `settings.gradle` und einen CI-Build einholen. Die übrigen Toolchain-Werte bleiben unverändert.


## 11. AP9 – unabhängige Prüfung von R8 9.1.35 (2026-12-06)

### GitHub-Stand / Claude-Bericht
- Aktueller Branch-HEAD nach Claude-Nachtrag: Commit `c66e742f972f4d4d1055bd504e1614d38c3f04b8` (2026-12-06 09:48 UTC).
- Commitdiff geprüft: ausschließlich `CLAUDE_BESTANDSAUFNAHME.md` geändert (+91/-2); keine Code-, Gradle-, Manifest-, Ressourcen-, Abhängigkeits- oder Workflowänderung.
- Die zwei vorausgehenden ChatGPT-Dokumentationscommits sind `c509f8303c1a1cc9e10842d7651515bbf2bbdec0` (D8-Marker/Warnungsverteilung) und `fed77dda8ba51d893dde3ecc9a397f88305fb6a3` (R8-Override-Folgerecherche). Beide sind Vorfahren des aktuellen HEAD.
- Aktuelle `CLAUDE_BESTANDSAUFNAHME.md` Blob-SHA: `ca2a133ab23c5fce7a3996280e16dc6578d6a6a2`.
- `CHATGPT_ONLY_ARBEITSKONTEXT.md` blieb bei Blob-SHA `2fae3af1cbcfadef40448dce4f3574cab4191a66` bis zu diesem Nachtrag unverändert.

### Entscheidender neuer Befund: R8 9.1.35 unterstützt API 37 NICHT
- Tagseite: https://r8.googlesource.com/r8/+/refs/tags/9.1.35
  - Annotierter Tag-Hash: `95a07bd0945d169f586ed68e4dd32c98f7bbfb59`.
  - Ziel-Commit: `da15cd1bb4250f52adf8ce75d77d8b30a0268ac0`.
  - Commit-Datum: 09.04.2026; **Tagger-Datum: 31.07.2026**. Der Bericht bezeichnet 09.04. fälschlich als Tagdatum; es ist das Commitdatum.
- Quelltext direkt aus Tag 9.1.35 geöffnet: `src/main/java/com/android/tools/r8/utils/AndroidApiLevel.java`:
  https://r8.googlesource.com/r8/+/refs/tags/9.1.35/src/main/java/com/android/tools/r8/utils/AndroidApiLevel.java
- Nachweis im Quelltext:
  - Es gibt `BAKALAVA` (API 36) und `BAKALAVA_1` (API 36.1), aber **kein** `CINNAMON_BUN` (API 37).
  - `LATEST = BAKLAVA_1` (API 36.1).
  - `getAndroidApiLevel(37)` fällt in den `default`-Fall und gibt `MAIN` zurück, nicht ein API-37-Level.
  - Quelltext-Zeilen 54–57, 110–121 und 280–288 im Gitiles-View.
- Der API-37-Support-Commit `e2b5855c934224889762e8de0515c43102d9d695` vom 31.03.2026 ist separat dokumentiert:
  https://r8.googlesource.com/r8/+/e2b5855c934224889762e8de0515c43102d9d695
- **Nachgewiesen:** R8 9.1.35 enthält den API-37-Support nicht. Damit ist 9.1.35 kein geeigneter Kandidat zur Behebung der D8/API37-Warnung. Der vorherige Satz in Abschnitt 10, 9.1.35 sei ein plausibler erster stabiler Kandidat, ist überholt und darf nicht mehr als Empfehlung verwendet werden.
- Die erste stabile R8-Version, die API 37 tatsächlich unterstützt, ist weiterhin nicht bestimmt. Nicht automatisch auf eine höhere Versionslinie wechseln; erst konkrete stabile Tags und deren `AndroidApiLevel.java` prüfen.

### R8-Override-Mechanismus
- Die R8-README direkt im Tag 9.1.35 dokumentiert den Override in der Top-Level-`settings.gradle` oder `.kts` mit `pluginManagement { buildscript { ... classpath("com.android.tools:r8:<version>") } }`.
- Beleg: https://r8.googlesource.com/r8/+/refs/tags/9.1.35 (README-Abschnitt „Replacing R8 in Android Gradle plugin“).
- Damit ist der Settings-Mechanismus unabhängig von der aktuellen README bestätigt. Die konkrete Kombination mit AGP 9.1.1 muss trotzdem durch CI getestet werden.
- Der Bericht enthält noch einen Widerspruch: Im alten AP9-Abschnitt Option A wird nach dem Nachtrag weiterhin behauptet, die Einbindung erfolge über `build.gradle` und `gradle.properties`. Der neue Nachtrag korrigiert dies zwar textlich, aber die alte Zeile wurde nicht sachlich ersetzt, sondern nur mit einem Klammerzusatz versehen. Sie muss bei nächster Berichtspflege klar als veraltet markiert oder entfernt werden.

### Maven-Artefakt / offene Punkte
- Claude hat POM und JAR von `com.android.tools:r8:9.1.35` nicht abrufen können. Das Ergebnis bleibt **nicht überprüfbar**, nicht „nicht verfügbar“.
- Die R8-README beschreibt Google Maven als Bezugsquelle für stabile Versionen und das R8-CI-Archiv als weitere Quelle; daraus allein folgt nicht, dass genau 9.1.35 als Maven-Artefakt publiziert wurde.
- Keine Umsetzung freigegeben. Keine R8-Version in Shade eintragen.

### Nächster Prüfpfad
1. Kandidaten-Tags der späteren stabilen R8-Linien prüfen, jeweils den Quelltext `AndroidApiLevel.java` direkt aus dem Tag lesen und API37-Support explizit nachweisen.
2. Erst für einen nachweislich API37-fähigen stabilen Tag Maven-POM/JAR-Verfügbarkeit prüfen.
3. AGP-9.1.1-Kompatibilität bleibt bis zu einem CI-Test offen.
4. Erst danach konkrete, eng begrenzte Änderung in `settings.gradle` zur Freigabe vorlegen.

Keine Codeänderung oder Buildfreigabe erfolgt durch diesen Nachtrag.


### Ergänzung zu AP9 – Repository im Override-Beispiel (2026-12-06)
- Beim direkten Abgleich der README **im Tag 9.1.35** zeigt sich eine weitere Abweichung im theoretischen Diff von Claudes Bericht: Die offizielle Override-Anleitung verwendet `mavenCentral()` plus das R8-CI-Maven-Repository `https://storage.googleapis.com/r8-releases/raw`, nicht nur `google()` plus `mavenCentral()`.
- Beleg: Tag-README, Abschnitt „Replacing R8 in Android Gradle plugin“: https://r8.googlesource.com/r8/+/refs/tags/9.1.35 (Zeilen 201–218 im Gitiles-View). Aktuelle README ebenfalls: https://r8.googlesource.com/r8.git/+/a813c6ed622b145e4cc8d39a54392d90f9908073 (Zeilen 186–203).
- Deshalb ist der theoretische Diff im Claude-Bericht für die Artefaktauflösung noch nicht vollständig quellengetreu. Nicht einfach übernehmen. Erst Repository und Artefaktverfügbarkeit für eine tatsächlich API37-fähige Version verifizieren.


## AP9 – R8-Kandidatenprüfung fortgesetzt (2026-12-06)

### Gesicherter neuer Befund: R8 9.2.14 enthält API-37-Unterstützung
- Der stabile R8-Tag `9.2.14` zeigt als Ziel-Commit `b159b01e1cdc38c1106be42aeebfb7f44397dad1` (Version-Commit 07.04.2026): https://r8.googlesource.com/r8/+/refs/tags/9.2.14
- Die Commit-Historie dieses Tags enthält ausdrücklich den Upstream-Commit `e2b5855c934224889762e8de0515c43102d9d695` „Add support for API level 37“ (31.03.2026). Der Commit änderte unter anderem `AndroidApiLevel.java`, `DexVersion.java`, API-Datenbank und SDK-37-Referenzen. Damit ist die API-37-Unterstützung in R8 9.2.14 durch die Commit-Abstammung belegt.
- Gitiles-Historie: https://r8.googlesource.com/r8/+/b159b01e1cdc38c1106be42aeebfb7f44397dad1 (Eintrag „Add support for API level 37“).
- Der stabile Tag 9.2.14 liegt damit nachweislich auf einem Quellstand mit API-37-Support. Es ist die früheste stabile, von mir bisher belegte Version. Eine vollständige Suche sämtlicher älterer Releasezweige ist damit nicht behauptet.
- Der R8-9.2.14-Tag dokumentiert weiterhin die offizielle Verfügbarkeit stabiler Releases über Google Maven und den CI-Maven-Repository-Endpunkt `https://storage.googleapis.com/r8-releases/raw`. Die konkrete POM-/JAR-Auflösung für 9.2.14 konnte mit dem Webzugriff nicht direkt bestätigt werden. Der Tag dokumentiert aber den offiziellen R8-CI-Prebuilt-Pfad.

### Einordnung der 9.1-Linie
- R8 9.1.35 ist bereits nachgewiesen ohne API-37-Support.
- Die Historie von 9.1.36 zeigt zwischen 9.1.35 und 9.1.36 nur drei Commits (Cache-Verschiebung und LIR-Fix/Reproduktion); der 9.1.37-Tag fügt anschließend ebenfalls nur den Versions-Commit und einen weiteren nicht API-bezogenen Fix hinzu. In der sichtbaren 9.1-Historie erscheint der API-37-Support-Commit nicht. Die 9.1-Linie ist daher derzeit kein belegter Kandidat.
- 9.2.14 verwendet eine höhere R8-Minor-Linie als AGP 9.1.1. Technische Kompatibilität mit AGP 9.1.1 bleibt ausdrücklich unbewiesen und muss in einem isolierten CI-Versuch getestet werden.

### Nächste konkrete Entscheidung
- Technisch geeigneter API37-Kandidat für einen Versuch: `com.android.tools:r8:9.2.14` (nicht als bereits AGP-9.1.1-kompatibel behaupten).
- Vor Codeänderung noch die konkrete Artefaktauflösung/POM/JAR prüfen, soweit möglich, und den Override-Diff auf exakt eine Datei `settings.gradle` beschränken.
- Danach kann ein einzelner Testbuild mit R8 9.2.14 erfolgen. Erfolgskriterien: Build grün, DEX-Marker zeigt 9.2.14, 61 D8/API37-Warnungen entfallen. Bei Fehler sofort zurücksetzen; keine weiteren Toolchainänderungen.
- Noch keine R8-Änderung und kein Build freigegeben oder ausgeführt.


## 12. Shade – Stand 2026-12-07 (nach Claude-Commit 76cc0a7)

- Branch `claude/source-modernization` stand auf `76cc0a731d584ca4377d391ab64482e3ad415ec0`; Claude hat AP5 und AP9 in `CLAUDE_BESTANDSAUFNAHME.md` nachgetragen.
- AP9: Build #95 (Run `47695539982`) auf genau diesem Commit erfolgreich. DSK-Signaturprüfung bestanden, Artifact-ID `16007595034`. APK SHA256 `0841670721e67422983e5560d39c79b780aeb5c4908c3794f54020248e49cd27`; ZIP SHA256 `0748411962765e7c3a8d0b9da9d53fed06c43a90c9e73a79c6c917cc975dead3`. Alle 20 DEX-Dateien zeigen D8 9.2.14 / min-api 37. Im Joblog null API-37-D8-Unsupported-Warnungen (zuvor 61). AP9 technisch abgeschlossen; Build95-Gerätetest noch nicht berichtet; Build94 wurde erfolgreich installiert/gestartet.
- AP5: Build95 CI-Log zeigte explizit AGP-Warnungen für `android.builtInKotlin=false`, `android.newDsl=false`, `android.enableJetifier=true` und `publishNonDefault true` in `iconloaderlib/build.gradle`. Java-Deprecations sind davon getrennt. CI-Aufruf bisher ohne `--warning-mode all`; Sammelwarnung Gradle 10 daher noch nicht vollständig aufgeschlüsselt. B8 aus lokalem Lauf bestätigt zwei multi-string Dependencies in `buildSrc/build.gradle` (Guava 24.1-jre und smali 2.2.5); Datei blieb im Remote-Stand identisch.
- Nächste Diagnose: CI-Gradle-Aufruf minimal um `--warning-mode all` ergänzen, den nächsten Lauf auswerten, danach AP5-Befunde vervollständigen. Keine Warnung pauschal beseitigen; keine Änderungen an Runner, Action-Versionen, SDK, Signierung oder Secrets.
