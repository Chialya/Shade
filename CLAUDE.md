# Shade – Claude-Einstieg

Projektleitung: Claude (seit 10.12.2026). Maßgeblich sind die Aufträge des Nutzers und diese Dateien:
- `CLAUDE_PLAN.md`: Ziel, Regeln, offene Punkte und Fortschritt – zu Beginn lesen.
- `CLAUDE_WISSEN.md`: technisches Projektwissen und erledigte Arbeiten – bei Bedarf lesen.

## Start jeder Session
1. `git fetch` und auf `origin/main` fast-forwarden; Branch und `git status` prüfen.
2. `CLAUDE_PLAN.md` lesen.
3. Nur die für den Auftrag nötigen Quelldateien öffnen.

Änderungen nur nach Freigabe des Nutzers. Jede Änderung committen und pushen; danach `CLAUDE_PLAN.md` aktualisieren.

Signierung: Auch Debug-Builds werden mit dem dsk-Schlüssel signiert (nicht mehr mit dem Android-Debug-Key).
