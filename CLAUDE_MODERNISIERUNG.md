# Claude-Arbeitsauftrag: Quelltextmodernisierung von Shade

## 1. Auftrag und Ziel

Du übernimmst die technische Bestandsaufnahme und anschließend – nach Freigabe der einzelnen Arbeitspakete – die schrittweise Modernisierung des bestehenden Shade-Quelltexts.

Ziel ist eine langfristig wartbare, unter Android 17 (API 37) baubare und zur Laufzeit stabile Version. Die ursprüngliche Funktionalität, Bedienung und modulare Architektur sollen so weit wie möglich erhalten bleiben.

**Es handelt sich ausdrücklich nicht um eine Neuentwicklung.** Keine pauschale Neuschreibung und keine umfassenden Refactorings ohne nachgewiesenen Nutzen.

## 2. Ausgangspunkt – verbindlicher stabiler Stand

Das Repository ist `Chialya/Shade`.

Dieser Feature-Branch wurde vom gesicherten Build-60-Stand abgezweigt:

- Basis-Branch: `android17-stable-build60`
- Basis-Commit: `89388647c262fa69e6489c2882caa21555d25b12`
- Dein Arbeitsbranch: `claude/source-modernization`
- Stabiler Sicherungsbranch: `android17-stable-build60` – **nicht verändern**
- Hauptbranch: `main` – **nicht verändern**
- Integrations-/Entwicklungsbranch: `android17-compat` – **nicht direkt verändern**

Build 60 wurde erfolgreich erstellt. Die APK wurde mit dem vorhandenen DSK-Zertifikat signiert, die Signatur geprüft und die APK anschließend vom Nutzer auf Android 17 installiert. Play Protect hat die Installation akzeptiert.

Toolchain des Ausgangsstands:

| Bestandteil | Stand |
|---|---|
| Android Gradle Plugin | 9.1.1 |
| Gradle | 9.3.1 |
| JDK | 17 |
| Compile SDK | Android 17 / API 37 |
| Build Tools | 36.0.0 |
| minSdk | 24 |
| targetSdk | 33 |
| Sprache | Java |
| Protobuf Gradle Plugin | 0.9.4 |

Die API-37-SDK-Installation in CI benötigt derzeit das Paket `platforms;android-37.0` und einen Link von `platforms/android-37` auf `platforms/android-37.0`. Diese funktionierende Lösung darf nicht beiläufig entfernt werden.

AGP 9 verwendet derzeit bewusst die Übergangseinstellungen `android.newDsl=false` und `android.builtInKotlin=false`. Die alte Variant-DSL bleibt vorerst aktiv.

## 3. Zuerst nur analysieren – noch keine Codeänderungen

Führe zunächst eine systematische Bestandsaufnahme durch. Lies insbesondere die Build-Konfiguration, die Module, die Manifeste, die Abhängigkeiten, die Java-Quelltexte sowie die vorhandene Datei `ANDROID17_MODERNISIERUNG.md`.

Untersuche mindestens diese Bereiche:

1. **Android- und Java-APIs**
   - Veraltete oder entfernte APIs und ihre tatsächliche Verwendung.
   - Neue Android-17-Einschränkungen, die den vorhandenen Code betreffen.
   - Berechtigungen, Hintergrunddienste, Broadcasts, Speicherzugriffe und Komponentenexport.
   - Reflection, Hidden APIs und nicht öffentliche Schnittstellen.

2. **Gradle-/AGP-Kompatibilität**
   - Veraltete Gradle-APIs und DSL-Verwendung.
   - Gradle-10-relevante Deprecation-Warnungen.
   - Eigene Tasks, insbesondere Smali-/Dex2Jar- und Protobuf-Verarbeitung.
   - Namespace- und Manifest-Konfiguration.
   - Prüfe, welche Warnungen tatsächlich aus unserem Projekt stammen und welche aus Plugins oder Abhängigkeiten.

3. **Abhängigkeiten**
   - Veraltete Bibliotheken, bekannte Inkompatibilitäten und doppelte/transitive Abhängigkeiten.
   - Prüfe vor jedem Versionsvorschlag die tatsächliche API-/minSdk-/compileSdk-Kompatibilität.
   - Keine Aktualisierung nur deshalb, weil eine neuere Version existiert.

4. **Architektur und Quelltext**
   - Verantwortlichkeiten der Module und Abhängigkeiten zwischen ihnen.
   - Doppelte oder unnötig komplexe Implementierungen.
   - Fehleranfällige Stellen, Ressourcenlecks, Threading- und Lifecycle-Probleme.
   - Testabdeckung und fehlende sinnvolle Tests.
   - Auswirkungen jeder möglichen Änderung auf die bisherigen Launcher-Funktionen.

5. **Sicherheit und Stabilität**
   - Exportierte Komponenten, Intent-Verarbeitung und Berechtigungsprüfungen.
   - Fehlerbehandlung und Datenverlust-Risiken.
   - Netzwerk-, Datei- und Prozesszugriffe, soweit vorhanden.

## 4. Ergebnis der Bestandsaufnahme

Erstelle zunächst einen Bericht mit:

- konkretem Dateipfad und betroffenen Klassen/Methoden,
- beobachtetem Ist-Zustand,
- nachvollziehbarer Begründung, warum eine Änderung erforderlich oder sinnvoll ist,
- Risiko bei Nichtänderung,
- vorgeschlagener kleinster Korrektur,
- möglichen Seiteneffekten,
- geeignetem Test bzw. Build-Nachweis,
- Priorität: kritisch, hoch, mittel oder niedrig.

Trenne zwingend zwischen:
- nachweislich fehlerhaft oder inkompatibel,
- technisch veraltet, aber aktuell funktionsfähig,
- optionaler Verbesserung ohne unmittelbaren Handlungsbedarf.

Nenne keine pauschalen Modernisierungsbehauptungen. Belege jeden Befund durch konkrete Stellen im Repository. Wenn etwas nicht verifiziert werden kann, kennzeichne es ausdrücklich als offen.

**Warte nach diesem Bericht auf die Prüfung und Freigabe.** Beginne nicht eigenständig mit einem großen Umbau.

## 5. Regeln für die anschließende Umsetzung

Nach Freigabe dürfen Änderungen nur schrittweise und in kleinen, fachlich zusammenhängenden Paketen erfolgen.

- Pro Arbeitspaket möglichst nur eine technische Ursache bzw. einen eng begrenzten Bereich ändern.
- Vorhandenes Verhalten und bestehende APIs erhalten, sofern kein zwingender Grund dagegen spricht.
- Keine großflächigen Umbenennungen, Formatierungsaktionen oder Architekturwechsel als Nebenarbeit.
- Keine Umstellung von Java auf Kotlin. Kotlin ist derzeit ausdrücklich nicht Teil des Auftrags.
- Keine Änderung von minSdk 24 oder targetSdk 33 ohne separate Begründung und Freigabe.
- Compile SDK 37 und die funktionierende AGP-/Gradle-Kombination zunächst beibehalten.
- Keine Änderung an Application IDs, Paketnamen, Versionierung, Signierung oder DSK-Schlüsseln.
- Keine Secrets auslesen, ausgeben, ersetzen oder in Dateien schreiben.
- Keine Änderungen an GitHub-Actions-Workflows oder CI-Signierung ohne gesonderte Freigabe.
- Keine Änderungen am stabilen Sicherungsbranch, an `main` oder direkt an `android17-compat`.
- Arbeite ausschließlich auf `claude/source-modernization`.
- Keine Merge- oder Pull-Request-Aktion ohne ausdrückliche Freigabe.

Für jedes Arbeitspaket:
1. Betroffene Dateien und Ziel der Änderung nennen.
2. Kleinste notwendige Änderung umsetzen.
3. Diff auf unbeabsichtigte Änderungen prüfen.
4. Passende Tests und Build ausführen, soweit möglich.
5. Ergebnis, Commit und offene Risiken dokumentieren.
6. Bei Fehlern zuerst die Ursache analysieren; keine zusätzlichen ungezielten Änderungen anhängen.

Ein lokaler Build ist kein Ersatz für den offiziellen GitHub-Actions-Build. Behaupte keinen erfolgreichen CI-Build, solange kein erfolgreicher Workflow-Lauf für den konkreten Commit vorliegt.

## 6. Besonders zu schützende Eigenschaften

- Ursprüngliche Shade-Oberfläche und Bedienlogik.
- Modulare Launcher-/Quickstep-Struktur und die vorhandenen Build-Varianten.
- Unterstützung ab minSdk 24, soweit technisch möglich.
- Installierbarkeit der Testversion parallel zur Original-App über den bestehenden Debug-Suffix.
- DSK-Signatur und Updatefähigkeit der DSK-Testversion.
- Bestehende Funktionen, die bereits funktionieren.

Nicht jede alte Implementierung ist automatisch schlecht. Dass eine ältere App auf Android 17 startet, beweist weder vollständige Kompatibilität noch einen Modernisierungsbedarf jeder einzelnen Klasse. Änderungen müssen aus konkreten Befunden abgeleitet werden.

## 7. Kommunikation und Abschluss

Der Nutzer möchte kurze, konkrete und nachvollziehbare Rückmeldungen auf Deutsch. Verwende klare Ankerpunkte und Dateipfade. Keine langen allgemeinen Erklärungen.

Beginne mit der Bestandsaufnahme und liefere zuerst den Bericht. Empfiehl daraus eine priorisierte Reihenfolge kleiner Arbeitspakete. Warte auf die Freigabe, bevor du den Quelltext veränderst.

**Leitprinzip: Nur nachweislich notwendige Änderungen, möglichst kleine Diffs, vollständige Build-Verifikation und Erhalt des ursprünglichen Shade-Projekts.**
