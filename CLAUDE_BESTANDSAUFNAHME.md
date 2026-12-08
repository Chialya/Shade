# Shade – aktueller Projekt- und Arbeitsstand

**Stand:** 2026-12-08  
**Repository:** `Chialya/Shade`  
**Arbeitsbranch:** `claude/source-modernization`  
**Zuletzt geprüfter Code-Commit:** `3c65b4d390cafb5e288e9f2b5cff6b731a529375` (AP11)  
**Stabiler Ausgangspunkt:** Build 60, `android17-stable-build60`, Commit `89388647c262fa69e6489c2882caa21555d25b12`

> Dies ist die einzige aktuelle technische Statusquelle für Claude. Frühere ausführliche Berichte wurden zur Aufbewahrung aus dem Shade-Repository ausgelagert. Nicht nach ihnen suchen oder sie erneut in das Arbeitsrepository kopieren.

## 1. Verbindlicher Rahmen

- Nur auf `claude/source-modernization` arbeiten.
- `main`, `q`, `android17-compat` und `android17-stable-build60` nicht ändern.
- Draft PR #4 bleibt Draft und wird nicht gemergt.
- Java, ursprüngliche modulare Architektur, Shade-Oberfläche und Verhalten erhalten. Kein Rewrite und keine unnötigen Refactorings.
- Keine Änderungen an App-ID, Paketnamen, Versionierung, Signing, DSK-Schlüsseln, Secrets oder CI-Workflow ohne gesonderte Freigabe.
- CI-Builds sind verbindlich; lokaler Build ist kein Ersatz.
- Nur explizit freigegebene Arbeitspakete umsetzen.

## 2. Aktuelle Toolchain und CI

| Bestandteil | Verbindlicher Stand |
|---|---|
| Android Gradle Plugin | 9.1.1 |
| Gradle | 9.3.1 |
| JDK | 17 |
| Compile SDK | Android 17 / API 37 |
| Build Tools | 36.0.0 |
| minSdk / targetSdk | 37 / 37 |
| Sprache | Java |
| Protobuf Gradle Plugin | 0.10.1 (AP11; vorher 0.9.4) |
| R8/D8 | 9.2.14 über Top-Level-`settings.gradle` |

- AGP-Übergangsflags `android.newDsl=false` und `android.builtInKotlin=false` bleiben vorerst bestehen.
- `android.enableJetifier=true` bleibt ebenfalls bestehen, bis die alten Test-Abhängigkeiten separat geprüft sind.
- Workflow: `.github/workflows/shade-ci.yml`; Task: `assembleShadeCustomUIDebug`.
- Artifact: `Shade-android17-compat-debug`. Build #100 (AP11): Artifact-ID `16105775793`, ZIP-SHA-256 `3d58d1296d401e25f020cc6d13191621601a50e61d4e9c9e3c65ba99ffeb824c`; DSK-Signaturprüfung erfolgreich, Zertifikats-SHA-256 unverändert `76bc7f61a977a22de4a1d93231832674ea04a53fb705420305596655ce10808a`.

## 3. Arbeitspaketstatus

| AP | Status und Nachweis |
|---|---|
| **AP1 – Backup-Regeln** | Umgesetzt; CI Build #72 erfolgreich. Backup-/Restore-Gerätetest offen. |
| **AP6 – SDK 37** | Umgesetzt; CI Build #76 erfolgreich. Build #94 wurde vom Nutzer installiert und gestartet; keine Auffälligkeiten. Weitere gezielte Kompatibilitätstests offen. |
| **AP6b – Receiver-Flag** | Umgesetzt; CI Build #80 erfolgreich. Gerätetest für Accessibility-Dienst, Doppeltipp-Sperre und Recents offen. |
| **AP7a – alte Backup-/Wallpaper-Komponenten** | Umgesetzt; CI Build #72 erfolgreich. Widgets und Benutzerprofile noch zu testen. |
| **AP8 – Predictive Back** | Umgesetzt; CI Build #76 erfolgreich. Nutzer hat Zurück-Navigation aus Einstellungs-Untermenü, App-Drawer und App-Ordner bestätigt. Abgeschlossen. |
| **AP4a – Gradle-DSL** | Umgesetzt; CI Build #80 erfolgreich. Jetifier-Prüfung/-Entfernung ist ein separates, noch nicht freigegebenes Thema. |
| **AP9 – R8/API 37** | Abgeschlossen. Build #95 (Run `47695539982`) erfolgreich; 20/20 DEX-Dateien verwenden R8/D8 9.2.14 mit `min-api=37`; die zuvor 61 API-37-Warnungen sind entfallen. |
| **AP5 – Warnungsdiagnose** | Diagnose abgeschlossen. Build #96 (Run `47747124103`) mit `--warning-mode all` erfolgreich; Details und nach AP10 verbleibende Punkte siehe Abschnitt 4. |
| **AP10 – gezielte Gradle-10-Bereinigung** | Umgesetzt mit Commit `9adcf95959fc0d6881f0e0efd6be9458e1c3399a`. Build #97 (Run `47761218055`) erfolgreich; Artifact-ID `16033114739`. |
| **AP11 – verbleibende Gradle-10-Warnungen** | Abgeschlossen mit Code-Commit `3c65b4d390cafb5e288e9f2b5cff6b731a529375`. Die zwei Zuweisungen in `shade/shade.gradle` wurden auf `=` umgestellt; Protobuf-Gradle-Plugin von 0.9.4 auf 0.10.1 aktualisiert. **Build #100** (Run `47920440581`) erfolgreich. Logprüfung bestätigt: beide Property-Warnungen und die `ToolsLocator`-Deprecation verschwunden; Protobuf-Generierung und App-Java-Kompilierung erfolgreich; DSK-Signatur/Fingerprint korrekt; 20/20 DEX-Dateien D8 9.2.14 mit `min-api=37`. Artifact-ID `16105775793`; SHA-256 siehe Abschnitt 2. Die AGP-Übergangsflags und sonstigen Java-/Android-API-Warnungen bleiben getrennte offene Punkte. |

Build #97: https://github.com/Chialya/Shade/actions/runs/47761218055

**Gerätetest-Grenze:** Build #100 wurde vom Nutzer erfolgreich installiert und auf dem Gerät getestet. Build #97 ist nicht separat getestet gemeldet; Build #100 ist der aktuelle bestätigte Gerätetest.

## 4. Warnungsbilanz (Stand AP11 / Build #100, Log- und APK-Prüfung abgeschlossen)

### Behobene Punkte

AP10 hat ausschließlich folgende eng begrenzte Gradle-Änderungen umgesetzt:

- `buildSrc/build.gradle`: Guava 24.1-jre und Smali 2.2.5 auf Single-String-Dependency-Notation umgestellt.
- `build.gradle`: Property-Zuweisungen für `namespace`, `buildFeatures.buildConfig`, `buildFeatures.aidl`, `signingConfig` und `lint.abortOnError` auf `=` umgestellt.
- `iconloaderlib/build.gradle`: `namespace` und `lint.abortOnError` auf `=` umgestellt; wirkungsloses `publishNonDefault true` entfernt.
- **AP11:** `versionNameOverride` und `versionCodeOverride` in `shade/shade.gradle` auf `=` umgestellt; Protobuf-Gradle-Plugin auf 0.10.1 aktualisiert. Im vollständigen Build-#100-Protokoll erscheinen weder diese beiden Property-Warnungen noch die frühere `ToolsLocator`-Deprecation. `extractIncludeShadeCustomUIDebugProto`, `extractDebugProto` und `generateShadeCustomUIDebugProto` wurden ausgeführt; anschließend war `compileShadeCustomUIDebugJavaWithJavac` erfolgreich.

Diffs und CI-Builds #97 und #100 sind erfolgreich. Es wurden keine Toolchain-, Dependency-Versionen-, Signing- oder Workflowänderungen im AP10-Commit vorgenommen.

### Noch offene Gradle-/AGP-Warnungen

| Fundstelle | Restbefund | Einordnung |
|---|---|---|
| `gradle.properties` | `android.newDsl=false`, `android.builtInKotlin=false`, `android.enableJetifier=true`. | AGP-Deprecations, getrennt von den behobenen Gradle-10-Warnungen. Vorerst unverändert lassen. |

**Build #100:** Mit `--warning-mode all` traten keine Gradle-10-Property-Warnungen aus `shade/shade.gradle` und keine `ToolsLocator`-Deprecation des Protobuf-Plugins mehr auf. Die drei AGP-Flag-Warnungen bestehen weiterhin. Zusätzlich bleiben die separat dokumentierten Java-/Android-API-Deprecations und GitHub-Actions-Node-Warnungen bestehen.

### Sonstige, getrennt zu bewertende Hinweise

- Sechs veraltete Android-API-Aufrufe in `iconloaderlib` (u. a. `Resources.getDrawableForDensity`, `Outline.setConvexPath`, `PackageInfo.versionCode`, `PackageManager.GET_UNINSTALLED_PACKAGES`).
- `buildSrc/src/main/java/smali/SmaliTask.java` verwendet/überschreibt eine veraltete Java-API.
- `iconloaderlib/AndroidManifest.xml`: veraltetes `package`-Attribut.
- Ressource `amirz.shade.debug:string/folder_name` wird wegen fehlendem Standardwert entfernt.
- Node.js-/Action-Warnungen stammen aus GitHub Actions und nicht aus Shade-Quelltext oder Gradle.

Diese Punkte sind dokumentiert, aber nicht Teil von AP10. Keine automatische Entfernung oder Aktualisierung ohne gezielte Prüfung und Freigabe.

## 5. Noch offen

### Gerätetests

1. AP1: Backup und Restore.
2. AP6b: Accessibility-Dienst, Doppeltipp-Sperre und Recents.
3. AP7a: Widgets und Benutzerprofile.
4. Build #100 – Installation und Grundfunktionen wurden vom Nutzer erfolgreich bestätigt.

### Noch nicht begonnen bzw. nicht freigegeben

- AP2, AP3, AP7b und AP7c.
- Jetifier entfernen.
- Weitere Java-, Manifest- und Ressourcenwarnungen bereinigen.

Ein neuer technischer Auftrag ist jeweils auf den konkret freigegebenen Umfang zu begrenzen. Aus diesem Statusbericht entsteht keine zusätzliche Codefreigabe.

## 6. Arbeitsweise für Claude

- Zu Beginn nur Branch, `git status`, letzten Commit und diesen Statusbericht prüfen.
- Danach ausschließlich die für den konkreten Auftrag erforderlichen Quelldateien und Logstellen lesen.
- Keine vollständige Repository- oder Dokumentationsanalyse wiederholen.
- Diesen Bericht bei Änderungen knapp und aktuell halten: veraltete Statusaussagen ersetzen, nicht neue chronologische Verlaufsblöcke anhängen.
- Historische Analysen und frühere Langberichte sind nicht Teil des aktiven Shade-Arbeitskontexts.
