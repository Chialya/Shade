# Shade – verbindliche Arbeitsregeln für Claude

## 1. Ziel und Leitprinzip
Das bestehende Shade-Projekt schrittweise für Android 17 (API 37) wartbar halten. Ursprüngliche Launcher-Funktion, Oberfläche, Java-Code und modulare Architektur bewahren. Nur nachweislich notwendige Änderungen durchführen. Keine Neuentwicklung, kein Kotlin-Rewrite und keine umfassenden Refactorings.

## 2. Repository und Branch-Schutz
- Repository: `Chialya/Shade`.
- Ausschließlich auf `claude/source-modernization` arbeiten.
- Vor Änderungen Branch, `git status` und HEAD prüfen.
- Nicht ändern: `main`, `q`, `android17-compat`, `android17-stable-build60`.
- Stabiler Ausgangspunkt: Tag/Branch `android17-stable-build60`, Commit `89388647c262fa69e6489c2882caa21555d25b12`. Nicht verändern.
- Draft PR #4 bleibt Draft; niemals mergen oder umwandeln.
- Keine Merge-/PR-Aktionen ohne ausdrückliche Freigabe.

## 3. Technische Konstanten
- Android Gradle Plugin 9.1.1; Gradle 9.3.1; JDK 17.
- Compile SDK Android 17 / API 37; Build Tools 36.0.0.
- minSdk 37; targetSdk 37.
- Sprache Java.
- Protobuf Gradle Plugin 0.10.1.
- R8/D8 9.2.14 über Top-Level-`settings.gradle`.
- CI installiert derzeit `platforms;android-37.0` und verlinkt `platforms/android-37`; diese funktionierende SDK-Auflösung nicht beiläufig ändern.
- AGP-Übergangsflags `android.newDsl=false`, `android.builtInKotlin=false` und `android.enableJetifier=true` bleiben bestehen, bis ein eigenes Arbeitspaket sie bewertet.

Diese Werte und die funktionierende Toolchain nicht ohne gesonderte Freigabe ändern.

## 4. Freigabe- und Änderungsschutz
- Nur den ausdrücklich freigegebenen Umfang bearbeiten. Eine Diagnosefreigabe erlaubt keine Codeänderung.
- Keine Änderungen an App-ID/Paketnamen, Versionierung, Signing, DSK-Schlüsseln, Secrets, CI-Workflows oder Runnern ohne separate Freigabe.
- Secrets niemals auslesen, ausgeben oder in Dateien schreiben.
- Keine Java-zu-Kotlin-Konvertierung.
- Keine unnötigen Formatierungsänderungen, Umbenennungen, Dependency-Updates oder Architekturänderungen.
- Bestehendes Verhalten und API-Verträge erhalten. Bei Unsicherheit erst untersuchen und berichten.
- Bei neuen, nicht freigegebenen Nebenbefunden diese dokumentieren, aber nicht eigenmächtig beheben.

## 5. Arbeitsablauf
1. Auftrag und Freigabegrenze kurz bestimmen.
2. Nur betroffene Dateien, relevante Aufrufstellen und notwendige direkte Abhängigkeiten lesen.
3. Kleinste fachlich zusammenhängende Änderung umsetzen.
4. Diff prüfen: ausschließlich beabsichtigte Dateien und Änderungen.
5. Passende Tests ausführen; offiziellen CI-Build für den konkreten Commit abwarten und prüfen.
6. Ergebnis knapp in `CLAUDE_STATUS.md` aktualisieren: Commit, Build-/Testnachweis und offene Punkte.

Keine vollständigen Repository-Scans oder erneute Bestandsaufnahme ohne konkrete technische Notwendigkeit. Keine künstliche Teilkompilierung als Ersatz für den offiziellen Build. Vorhandene CI-Logs und konkrete Quellstellen zuerst auswerten. Zusätzliche Analysewerkzeuge nur einsetzen, wenn sie eine klar benannte offene Frage beantworten.

## 6. Builds und Commits
- CI ist der verbindliche Build-Nachweis; lokaler Build ersetzt CI nicht.
- Ein Push löst CI aus. Unabhängige Änderungen möglichst bündeln, damit nicht mehrere unnötige Läufe gestartet werden.
- Keine Builds oder Commits für rein kosmetische bzw. nicht freigegebene Änderungen.
- Vor Commit den Diff und den Branch prüfen.
- Keine Erfolgsmeldung ohne konkreten erfolgreichen Workflow-Lauf für genau diesen Commit.
- Bei Buildfehlern zuerst Fehlerursache berichten; keine ungezielten Folgeänderungen.

## 7. Kommunikation
Deutsch, knapp und konkret. Dateipfade, AP-Nummern, Commit und Buildnummer nennen. Nicht bereits bekannte Projektgeschichte wiederholen. Unsicherheiten und nicht ausgeführte Tests ausdrücklich kennzeichnen.

## 8. Kontext- und Token-Effizienz
- `CLAUDE.md` ist der automatisch geladene Einstieg; halte ihn kurz.
- `CLAUDE_MODERNISIERUNG.md` enthält nur dauerhafte Regeln, keine chronologische Historie.
- `CLAUDE_STATUS.md` enthält den aktuellen Stand. Lies daraus nur die für den Auftrag nötigen Abschnitte.
- Keine Dokumente vollständig wiederholen oder in neue Berichte kopieren.
- Keine Suche nach `CHATGPT_ONLY_ARBEITSKONTEXT.md`, historischen Langberichten oder ausgelagerten Notizen.
- Keine großen Ausgaben: nur relevante Log-Ausschnitte, Diff-Statistik und konkrete Befunde ausgeben.
- Bei einer klar begrenzten Aufgabe keine allgemeinen Audits oder vorsorglichen Scans ergänzen.
