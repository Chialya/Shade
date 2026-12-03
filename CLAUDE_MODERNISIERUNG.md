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
| minSdk | 37 |
| targetSdk | 37 |
| Sprache | Java |
| Protobuf Gradle Plugin | 0.9.4 |

Die API-37-SDK-Installation in CI benötigt derzeit das Paket `platforms;android-37.0` und einen Link von `platforms/android-37` auf `platforms/android-37.0`. Diese funktionierende Lösung darf nicht beiläufig entfernt werden.

AGP 9 verwendet derzeit bewusst die Übergangseinstellungen `android.newDsl=false` und `android.builtInKotlin=false`. Die alte Variant-DSL bleibt vorerst aktiv.

## 3. Bestandsaufnahme – bereits abgeschlossen

Die technische Bestandsaufnahme liegt bereits in `CLAUDE_BESTANDSAUFNAHME.md`. Wiederhole sie nicht vollständig. Nutze den Bericht als Grundlage und prüfe einzelne Befunde bei Bedarf direkt im Quelltext.

Die bisherige Anweisung, zunächst ausschließlich zu analysieren und keinerlei Code zu ändern, ist für die bereits abgeschlossene Bestandsaufnahme aufgehoben. Für die ausdrücklich freigegebene SDK-Umstellung gilt Abschnitt 5. Für alle weiteren Arbeitspakete gelten weiterhin die dort beschriebenen kleinen, kontrollierten Schritte und Freigaben.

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

## 4. Vorliegender Analysebericht

`CLAUDE_BESTANDSAUFNAHME.md` ist der vorhandene Analysebericht. Halte ihn aktuell, wenn sich durch Prüfungen oder Umsetzung neue Erkenntnisse ergeben. Erstelle nicht erneut einen vollständigen Bestandsaufnahmebericht.

Der Bericht soll weiterhin folgende Informationen enthalten:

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

Die Bestandsaufnahme ist erfolgt. Beginne nicht erneut bei null und blockiere die bereits ausdrücklich freigegebene SDK-Umstellung nicht durch eine weitere allgemeine Freigabeabfrage. Für andere Arbeitspakete ist vor der Umsetzung weiterhin eine konkrete Freigabe erforderlich.

## 5. Regeln für die anschließende Umsetzung

Nach Freigabe dürfen Änderungen nur schrittweise und in kleinen, fachlich zusammenhängenden Paketen erfolgen.

- Pro Arbeitspaket möglichst nur eine technische Ursache bzw. einen eng begrenzten Bereich ändern.
- Vorhandenes Verhalten und bestehende APIs erhalten, sofern kein zwingender Grund dagegen spricht.
- Keine großflächigen Umbenennungen, Formatierungsaktionen oder Architekturwechsel als Nebenarbeit.
- Keine Umstellung von Java auf Kotlin. Kotlin ist derzeit ausdrücklich nicht Teil des Auftrags.
- **Verbindlich freigegeben: minSdk 37 und targetSdk 37.** Android 16 und ältere Versionen sollen nicht mehr unterstützt werden. Setze diese Werte als eigenes, eng begrenztes Arbeitspaket in der Build-Konfiguration um; dafür ist keine weitere Freigabe erforderlich.
- Compile SDK 37 beibehalten. Die funktionierende AGP-/Gradle-Kombination zunächst nicht verändern.
- Die SDK-Umstellung allein ist keine pauschale Freigabe für weitere API-, Manifest-, Berechtigungs- oder Architekturänderungen. Prüfe deren Notwendigkeit separat und hole vor jedem weiteren Arbeitspaket die konkrete Freigabe ein.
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
- Mindestunterstützung Android 17 / API 37 (minSdk 37); ältere Android-Versionen sind ausdrücklich nicht mehr Ziel.
- Installierbarkeit der Testversion parallel zur Original-App über den bestehenden Debug-Suffix.
- DSK-Signatur und Updatefähigkeit der DSK-Testversion.
- Bestehende Funktionen, die bereits funktionieren.

Nicht jede alte Implementierung ist automatisch schlecht. Dass eine ältere App auf Android 17 startet, beweist weder vollständige Kompatibilität noch einen Modernisierungsbedarf jeder einzelnen Klasse. Änderungen müssen aus konkreten Befunden abgeleitet werden.

## 7. Kommunikation und Abschluss

Der Nutzer möchte kurze, konkrete und nachvollziehbare Rückmeldungen auf Deutsch. Verwende klare Ankerpunkte und Dateipfade. Keine langen allgemeinen Erklärungen.

Die Bestandsaufnahme und der Bericht liegen bereits vor. Setze jetzt zuerst ausschließlich die ausdrücklich freigegebene Umstellung auf minSdk 37 und targetSdk 37 um. Prüfe den Diff und führe den verfügbaren Build aus. Dokumentiere Ergebnis und Commit. Für alle weiteren Arbeitspakete erstelle einen konkreten, kleinen Vorschlag und warte auf dessen Freigabe.

**Leitprinzip: Nur nachweislich notwendige Änderungen, möglichst kleine Diffs, vollständige Build-Verifikation und Erhalt des ursprünglichen Shade-Projekts.**
