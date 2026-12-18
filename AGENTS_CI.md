# Shade – CI & Veröffentlichung

Ergänzung zu `AGENTS.md` (Index). Details zu Build/CI, Signatur und F-Droid-Veröffentlichung. Regeln siehe `AGENTS_REGELN.md`, Status siehe `AGENTS_STATUS.md`.

## Workflows
- `.github/workflows/shade-ci.yml` („Android CI“): nur `workflow_dispatch` (Dropdown `debug`/`release`), damit `run_number` = versionCode nur bei echten Builds steigt. `concurrency` ohne Abbruch (Release wird nie abgebrochen).
- `.github/workflows/commit-check.yml`: läuft bei jedem Push auf main (eigene Laufnummer, baut nichts). Bei exakter eigener Zeile (grep `^\s*Build-Mode:\s*debug\s*$`) startet er `shade-ci.yml` per Dispatch mit `mode=debug`. Release nie per Commit.
- Release: Job `publish-release` (siehe unten).
- Caching: `setup-java` mit `cache: gradle` (Abhängigkeiten + Build-Cache), Gradle-9.3.1-Distribution per `actions/cache`; `org.gradle.caching=true`, `org.gradle.parallel=true`. Kein SDK-Cache (Installation schnell).
- Actions aktuell (checkout v7, setup-java v6, cache v6, upload v7, download v8), Runner `ubuntu-latest`.
- Fehlschlag: letzte 200 Zeilen `build.log` → Job-Zusammenfassung und `ci-last-error.log` auf Branch `ci-logs` (roh lesbar über raw.githubusercontent.com). Nur Gradle-Fehler landen dort; frühere Schritte → Job-Log/Screenshot.
- Claude Code kann per `gh api` Läufe starten (`POST actions/workflows/shade-ci.yml/dispatches`, `inputs[mode]=debug`) – nur auf ausdrücklichen Wunsch des Nutzers.

## Build
- Einzige Variante: Flavors `shade` + `customUI`. Quellen: `src`, `src_plugins`, `shade/src`, `shade/src_flags`, `src_shortcuts_overrides`, `shade/src_ui_overrides`, `iconloaderlib` (`src`, `src_full_lib`).
- CI installiert `platforms;android-37.0` und verlinkt es als `platforms/android-37` – funktioniert, nicht beiläufig ändern.
- R8/D8 9.2.14 über Top-Level-`settings.gradle`. Kein Protobuf mehr (seit `58abbf9`).
- Signatur: DSK-Schlüssel über Secrets (`DSK_SIGNING`, Alias `synocourier`), Zertifikats-SHA-256 `76bc7f61a977a22de4a1d93231832674ea04a53fb705420305596655ce10808a` (CN=Chialya) – derselbe gemeinsame Schlüssel wie bei Calculator-inator/Synocourier. Auch Debug-Builds werden damit signiert (nicht mehr mit dem Android-Debug-Key).
- Paketname `de.dasuku.shade2` (auch im Debug-Build, kein `.debug`-Suffix); Java-Pakete `amirz.*` bleiben unverändert.
- Versionsname: `Build <GitHub-Run-Nummer> (<Datum Uhrzeit Europe/Berlin>)` (`shade/shade.gradle`).
- Stabiler Rückfallpunkt: Tag `archiv/android17-stable-build60` (`8938864`).
- Erfolg erst melden, wenn der CI-Lauf genau dieses Commits grün ist. Buildnummer per `gh api .../actions/runs` ermitteln.
- Javac zeigt Deprecations in App und `iconloaderlib` einzeln (`-Xlint:deprecation`); Zählung: `grep -c 'warning: \[deprecation\]'` im CI-Log.

## F-Droid-Veröffentlichung
- Eigene F-Droid-Veröffentlichung von Shade ist deaktiviert und entfernt (Nutzerentscheid 14.12.2026): `tools/fdroid/` aus `main` gelöscht. Veröffentlichung läuft ausschließlich zentral über `Chialya/FDroid-Repository`.
- Release-Ablauf: Shade veröffentlicht dieselbe APK mit Tag `build-<Nummer>` sowohl in `Chialya/Shade` als auch in `Chialya/FDroid-Repository` und sendet `shade-apk-ready`. Das zentrale Repository prüft Paket-ID und App-Signatur und aktualisiert den gemeinsamen F-Droid-Index.
- Benötigtes Secret in Shade: `FDROID_REPO_TOKEN`. Repository-Signatur und Indexierung erfolgen ausschließlich zentral in `Chialya/FDroid-Repository`.
