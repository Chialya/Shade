# Shade – Claude-Einstieg (Index)

Projektleitung: Claude (seit 10.12.2026). Maßgeblich sind die Aufträge des Nutzers und diese Dateien – gezielt nur das öffnen, was der Auftrag braucht:
- `CLAUDE_REGELN.md`: Rahmenbedingungen, Arbeitsweise, Build-Konventionen – zu Beginn lesen.
- `CLAUDE_PLAN.md`: Ziel, aktueller Zustand, offene Punkte, Fortschritt.
- `CLAUDE_CI.md`: Build/CI-Details, Signatur, F-Droid-Veröffentlichung – nur bei CI-/Release-Themen.
- `CLAUDE_WISSEN.md`: technisches Architekturwissen und erledigte Arbeiten – nur bei Bedarf.

## Start jeder Session
1. `git fetch` und auf `origin/main` fast-forwarden; Branch und `git status` prüfen.
2. `CLAUDE_REGELN.md` und `CLAUDE_PLAN.md` lesen.
3. Nur die für den Auftrag nötigen weiteren Dateien (CI/WISSEN) und Quelldateien öffnen.

Änderungen nur nach Freigabe des Nutzers. Jede Änderung committen und pushen; danach `CLAUDE_PLAN.md` aktualisieren.
