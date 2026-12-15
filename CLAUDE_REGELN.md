# Shade – Regeln & Rahmenbedingungen

Ergänzung zu `CLAUDE.md` (Index). Rahmenbedingungen und Arbeitsweise. Plan/Status siehe `CLAUDE_PLAN.md`, Technikwissen siehe `CLAUDE_WISSEN.md`, CI/Signatur/Release siehe `CLAUDE_CI.md`.

## Rahmen
- Repo `Chialya/Shade`, einziger Branch `main` (seit 13.12.2026, Standard). Alte Branches als Tags `archiv/q`, `archiv/android17-compat`, `archiv/android17-stable-build60` gesichert.
- Vor jeder Arbeit `git fetch` und auf origin fast-forwarden.
- Jede Änderung wird committet und gepusht, nichts bleibt nur lokal liegen.
- Änderungen nur nach Freigabe durch den Nutzer; nach jedem Schritt `CLAUDE_PLAN.md` aktualisieren.
- Geschützt (nicht ohne Freigabe verändern): Smartspace (Widget-Host 1027, QsbContainerView, BIND_APPWIDGET), Drawer-Suche inkl. versteckter Apps, angeheftete Shortcuts, Verknüpfungsliste, dynamische Uhr-/Kalender-Icons, Gesten/Animationen, Variantenmanifest-Fix.
- Secrets und Signaturschlüssel nie auslesen oder ausgeben. App-ID, Signatur und CI-Workflows nur mit ausdrücklicher Freigabe ändern.
- Signierung: Auch Debug-Builds werden mit dem dsk-Schlüssel signiert (nicht mehr mit dem Android-Debug-Key).
- Kommunikation: Deutsch, knapp, Alltagssprache, beim Thema bleiben. Kleine Änderungen sammeln statt jedes Mal bauen.
- Token sparen: MD-Dateien kurz und aktuell halten, Veraltetes ersetzen statt anhängen, keine Verlaufsgeschichte (die steht im Git-Log). Erledigtes nur als Zeile in `CLAUDE_WISSEN.md`. Arbeitsplatz ohne Restdateien.
- **Stehender Auftrag (Nutzer, siehe auch Calculator-inator):** Eindeutig als Fehler erkannte Probleme (Tippfehler, tote Links, nachweislich falsche Werte, totes/wirkungsloses Code) werden generell direkt bereinigt, auch repoübergreifend, solange es sich um ein klar erkennbares, eindeutiges Versehen handelt – keine Geschmacks-/Architekturfrage. Bei Unsicherheit trotzdem erst nachfragen.

## Build-Konventionen
- Builds nur über GitHub Actions per `workflow_dispatch`: Testbuild `assembleShadeCustomUIDebug`; mit Schalter `release` zusätzlich `assembleShadeCustomUIRelease` + öffentlicher GitHub-Release `build-<Nummer>`. Version = Build-Nummer (auch versionCode), keine Versionsnummern wie 1.0.
- Doku-Commits mit `[skip ci]`.
- Im Chat kann nichts gebaut oder auf dem Gerät getestet werden. Erfolg erst melden, wenn der CI-Lauf genau dieses Commits grün ist bzw. der Nutzer den Gerätetest bestätigt hat.
- Kotlin-Umstellung (Plan siehe `CLAUDE_PLAN.md`, Abschnitt K): 1:1-Übersetzung Java → Kotlin, pro Paket ein Build, nur mit Freigabe des Nutzers. App-Widgets bleiben erhalten (Nutzerentscheid 11.12.2026).
