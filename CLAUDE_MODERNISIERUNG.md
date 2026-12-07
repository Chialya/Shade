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

Verbindliche und im Arbeitsbranch bereits umgesetzte Zielkonfiguration:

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

Die folgenden Prüffelder aus der Bestandsaufnahme bleiben für gezielte Nachprüfungen relevant; eine erneute vollständige Analyse ist nicht erforderlich.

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
- **minSdk 37 und targetSdk 37 sind bereits umgesetzt (AP6).** Android 16 und ältere Versionen sind kein Unterstützungsziel. Diese Werte müssen bei allen weiteren Änderungen erhalten bleiben.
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

Die Bestandsaufnahme und die ausdrücklich freigegebene SDK-Umstellung liegen bereits vor. Setze die noch offenen Arbeitspakete nur im Umfang der jeweils erteilten Freigabe um. Wenn der Nutzer mehrere Arbeitspakete gemeinsam freigibt, bearbeite sie in derselben Session nacheinander, ohne nach jedem Paket erneut anzufragen. Details dazu stehen in Abschnitt 8.

**Leitprinzip: Nur nachweislich notwendige Änderungen, möglichst kleine Diffs, vollständige Build-Verifikation und Erhalt des ursprünglichen Shade-Projekts.**


## 8. Effizienter Arbeitsablauf und Kontingentschonung

Ziel ist, unnötige Wiederholungen und große Kontext-/Tokenmengen zu vermeiden, ohne Analysequalität, Sicherheit oder Prüfbarkeit zu reduzieren.

### 8.1 Vorhandenen Arbeitsstand wiederverwenden
- Prüfe zu Beginn kurz, ob ein Repository-Klon und ein Arbeitsverzeichnis aus einer vorherigen Session noch vorhanden und verwendbar sind.
- Wenn ja: vorhandenen Klon weiterverwenden. Nicht erneut klonen und keinen vollständigen Repository-Scan starten.
- Prüfe nur den aktuellen Branch, `git status`, den letzten Commit und gegebenenfalls die Änderungen seit dem letzten bekannten Stand.
- Klone nur, wenn kein verwendbarer Klon existiert oder der vorhandene nachweislich unbrauchbar/veraltet ist.
- Falls die Umgebung zwischen Sessions zurückgesetzt wurde und kein Klon mehr existiert, teile das knapp mit und klone dann einmal. Behaupte niemals, einen früheren Klon weiterzuverwenden, wenn er nicht vorhanden ist.

### 8.2 Vorhandene Analyse als Arbeitsgrundlage
- Lies zu Beginn nur die relevanten Status-/Ergebnisabschnitte aus `CLAUDE_BESTANDSAUFNAHME.md` und die konkreten betroffenen Quelltextstellen.
- Die Bestandsaufnahme nicht erneut vollständig lesen, schreiben oder durchführen, sofern ein konkreter Befund nicht infrage steht.
- Keine erneute allgemeine Suche nach bereits dokumentierten Befunden. Prüfe gezielt nur die Stellen, die für das freigegebene Arbeitspaket nötig sind.
- Eine vollständige Projektanalyse ist nur zulässig, wenn eine konkrete Änderung sie technisch erforderlich macht.

### 8.3 Mehrere Arbeitspakete in einer Freigabe bündeln
- Der Nutzer kann mehrere Arbeitspakete ausdrücklich in einer Nachricht freigeben. Diese Freigabe gilt für alle darin eindeutig genannten Pakete.
- In diesem Fall alle freigegebenen Pakete in derselben Session abarbeiten. Nicht nach jedem einzelnen Paket anhalten oder erneut um Freigabe bitten.
- Die fachlichen Grenzen bleiben bestehen: jedes Paket klein halten, Änderungen getrennt nachvollziehbar halten und keine nicht genannten Pakete eigenmächtig ergänzen.
- Ist eine Abhängigkeit oder ein neuer, nicht freigegebener Befund aufgetaucht, der eine zusätzliche Änderung erfordern würde, diese Änderung nicht stillschweigend durchführen. Nur diesen Punkt zurückstellen und mit knapper Begründung melden; die übrigen freigegebenen Pakete weiterbearbeiten, sofern sie davon unabhängig sind.
- Nicht mehrere Freigaben voraussetzen: Eine allgemeine Bitte um Kontingentoptimierung ist keine Freigabe für konkrete Codeänderungen. Maßgeblich ist immer der tatsächliche Wortlaut der Nutzerfreigabe.

### 8.4 Änderungen und Builds bündeln, ohne Qualität zu verlieren
- Innerhalb einer Session zuerst alle freigegebenen, voneinander unabhängigen Änderungen umsetzen und anschließend die gemeinsame Prüfung durchführen.
- Nicht nach jedem kleinen, unabhängigen Paket einen vollständigen Build starten, wenn ein gemeinsamer Build am Ende denselben Nachweis liefert. Notwendige gezielte Tests dürfen weiterhin unmittelbar nach einer Änderung laufen.
- Pro Paket den Diff prüfen und die betroffenen Dateien/Änderungen eindeutig dokumentieren. Unbeabsichtigte Änderungen vor dem Commit entfernen.
- Commits sollen fachlich nachvollziehbar bleiben. Mehrere Pakete dürfen in einem Commit zusammengefasst werden, wenn sie eng zusammengehören; ansonsten getrennte Commits in derselben Session erstellen.
- Einen vollständigen Build nach dem letzten freigegebenen Paket ausführen, sofern die Umgebung dies ermöglicht. CI- und Gerätetests weiterhin klar als erfolgt oder offen kennzeichnen.

### 8.5 Aktuellen Statusbericht schlank halten
- `CLAUDE_BESTANDSAUFNAHME.md` ist die einzige aktuelle technische Statusquelle.
- Halte sie kurz und auf den aktuellen Stand begrenzt: bestätigte Ergebnisse, offene Punkte, konkrete Fundstellen und Build-/Testnachweise.
- Veraltete Statusaussagen ersetzen, nicht durch neue chronologische Verlaufsblöcke ergänzen.
- Historische Analysen, vollständige Protokolle und frühere Berichtsfassungen gehören nicht in den aktiven Statusbericht.
- Keine vollständige Neufassung bei kleinen Änderungen. Nur die betroffene Zeile bzw. den relevanten Abschnitt aktualisieren.
- Nach Abschluss eines Arbeitspakets Commit, CI-/Teststatus und offene Punkte knapp ergänzen.

### 8.6 Kurze Kommunikation
- Vor Beginn einer gebündelten Umsetzung genügt eine kurze Bestätigung des Umfangs und der freigegebenen AP-Nummern.
- Keine langen Wiedergaben der Bestandsaufnahme oder der bekannten Projektarchitektur.
- Am Ende eine kompakte Statusliste mit Änderungen, Commit(s), Build-/Testnachweis und offenen Punkten.
- Nur bei echten Blockern oder erforderlicher zusätzlicher Freigabe unterbrechen.

### 8.7 Kontextgrenzen und Lesereihenfolge
- `CLAUDE.md` ist der kurze Einstiegspunkt für Claude Code.
- Maßgebliche Projektregeln stehen in `CLAUDE_MODERNISIERUNG.md`; der aktuelle technische Stand steht in `CLAUDE_BESTANDSAUFNAHME.md`.
- Lies nur diese beiden Dokumente und danach die konkret betroffenen Quelldateien. Keine vollständigen Dokumentations- oder Repository-Scans.
- `CHATGPT_ONLY_ARBEITSKONTEXT.md` ist kein Bestandteil dieses Repositories und darf nicht gesucht, neu angelegt oder aus anderen Ablagen abgerufen werden.
- Frühere lange Analyseberichte wurden aus dem aktiven Repository ausgelagert. Sie sind keine Arbeitsgrundlage und sollen nicht wieder hineinkopiert werden.
