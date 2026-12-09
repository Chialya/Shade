# Shade – aktueller Projektstatus

**Stand:** 09.12.2026  
**Repository:** `Chialya/Shade`  
**Arbeitsbranch:** `claude/source-modernization`  
**Aktueller HEAD vor dieser Dokumentationsbereinigung:** `4e950db587297e0be22b88cba86ecefbd73dd8e4` (AP15a)  
**Stabiler Ausgangspunkt:** `android17-stable-build60`, Commit `89388647c262fa69e6489c2882caa21555d25b12` – unverändert lassen.

## 1. Aktueller Arbeitsstand
- **Build 106:** Commit `4e950db`; CI erfolgreich, APK-Artefakt `Shade-android17-compat-debug`, Artefakt-ID `16261088160`; DSK-Signatur erfolgreich, Zertifikats-Fingerprint unverändert. Nutzer hat Build 106 installiert und gestartet.
- **AP15a:** Acht eng begrenzte Android-API-Austausche in sechs Java-Dateien umgesetzt. `GET_UNINSTALLED_PACKAGES` durch `MATCH_UNINSTALLED_PACKAGES`; drei `getDrawableForDensity`-Aufrufe auf Theme-Überladung mit `null` umgestellt. Commit `4e950db`; Diff 6 Dateien, +8/-8.
- **Aktueller nächster Arbeitsschritt:** AP16 – drei Verwendungen von `Outline.setConvexPath(Path)` untersuchen. Nur Analyse und Testplan; keine Änderung ohne separate Freigabe.

## 2. Toolchain und CI – unverändert
AGP 9.1.1; Gradle 9.3.1; JDK 17; Compile SDK API 37; Build Tools 36.0.0; minSdk/targetSdk 37; Java; Protobuf Gradle Plugin 0.10.1; R8/D8 9.2.14.

Workflow: `.github/workflows/shade-ci.yml`; Task `assembleShadeCustomUIDebug`; Artefakt `Shade-android17-compat-debug`. DSK-Zertifikats-SHA-256: `76bc7f61a977a22de4a1d93231832674ea04a53fb705420305596655ce10808a`.

AGP-Übergangsflags `android.newDsl=false`, `android.builtInKotlin=false` und `android.enableJetifier=true` bleiben vorerst unverändert.

## 3. Technische Befunde / offene Untersuchungen
- **AP15:** Die allgemeine Javac-Deprecation-Meldung stammt aus zahlreichen veralteten Android-API-Verwendungen. Eine lokale Teilkompilierung von 472 Dateien war wegen fehlender AndroidX-/generierter Klassen unvollständig (2.795 Fehler); 298 Fundstellen in 90 Dateien sind nur eine Untergrenze, kein vollständiger CI-Nachweis. Eine vollständige Bereinigung ist nicht Ziel.
- **AP15a:** Acht risikoarme Austausche umgesetzt; Build 106 erfolgreich. Die allgemeine Javac-Meldung besteht weiterhin. Drei explizite iconloaderlib-Deprecations bleiben: `Outline.setConvexPath`, `PackageInfo.versionCode` (zwei Stellen).
- **AP16 offen:** `Outline.setConvexPath(Path)` in `iconloaderlib/.../AdaptiveIconCompat.java:188`, `src/com/android/launcher3/graphics/TriangleShape.java:55` und `src/com/android/launcher3/graphics/FastScrollThumbDrawable.java:45`. Zunächst Alternativen und visuelle Risiken bewerten.
- **AP17 offen:** `PackageInfo.versionCode` an zwei Stellen; Cache-Schema-/Kompatibilitätsrisiko beachten.
- **Manifest/HOME-Prüfung offen:** APK Build 100 zeigte zwei HOME-Aktivitäten (`com.android.launcher3.Launcher` und `amirz.shade.ShadeLauncher`). Ursache und tatsächliche Auswirkung gezielt untersuchen; keine Aktivität vorsorglich entfernen. Zusammengeführtes Manifest und Paketname/Placeholder noch nicht abschließend geprüft.
- **AGP-Flags offen:** Übergangsflags separat bewerten; nicht im Rahmen anderer Arbeitspakete ändern.

## 4. Weitere Gerätetests
Noch offen:
1. AP1 – Backup-/Restore-Regeln.
2. AP6b – Accessibility-Dienst, Doppeltipp-Sperre und Recents.
3. AP7a – Widgets und Benutzerprofile.
4. AP15a – gezielte Funktionsprüfung runder Icons/Icon-Packs, dynamischer Uhr-/Kalender-Icons, Widget-Vorschauen und Rasteränderung.

Build 106 wurde nur hinsichtlich Installation und Start bestätigt; die genannten gezielten Funktionstests sind damit nicht erledigt.

## 5. Bereits bestätigte Meilensteine
- Build 60: stabiler Ausgangspunkt, nicht verändern.
- AP8: Back-Navigation vom Nutzer getestet und bestätigt.
- AP9: R8/D8 9.2.14 und min-api 37; Build 94 erfolgreich, Gerät gestartet.
- AP10/AP11: gezielte Gradle-/Protobuf-Bereinigung; Build 100 erfolgreich und vom Nutzer getestet.
- AP13a: sichere Iconloaderlib-API-Anpassungen; Build 104 erfolgreich und vom Nutzer getestet.
- AP14a: SmaliTask-Import modernisiert; Build 105 erfolgreich und vom Nutzer installiert/gestartet.
- AP15a: acht API-Austausche; Build 106 erfolgreich und vom Nutzer installiert/gestartet.

## 6. Bekannte CI-Warnungen
- Drei AGP-Übergangsflags in `gradle.properties` sind deprecated und bleiben bis zur separaten Bewertung aktiv.
- Allgemeine Javac-Meldung zu deprecated APIs bleibt bestehen; nicht versuchen, alle Legacy-APIs pauschal zu entfernen.
- Explizite iconloaderlib-Deprecations: `Outline.setConvexPath` und `PackageInfo.versionCode` (zweimal).
- GitHub-Actions-Node.js-Warnungen stammen aus der Actions-Umgebung, nicht aus Shade-Quellcode.

## 7. Regeln zur Statuspflege
Nur bestätigte Änderungen eintragen. Veraltete Aussagen ersetzen, keine chronologische Historie anhängen. Status kurz halten; technische Details nur aufnehmen, wenn sie für kommende Entscheidungen oder Tests benötigt werden.
