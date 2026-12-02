# Shade – technische Bestandsaufnahme und Android-17-Modernisierung

**Projekt:** [Chialya/Shade](https://github.com/Chialya/Shade)  
**Ausgangsbranch:** `q`  
**Arbeitsbranch:** `android17-compat`  
**Ziel:** Die bestehende Shade-App technisch so weit modernisieren, dass sie auf aktuellen Android-Versionen – insbesondere Android 17 – möglichst zuverlässig weiterläuft.  
**Grundsatz:** Bestehendes Design und vorhandene Funktionen erhalten. Kein Rewrite, keine Neuerfindung und keine ungefragten Funktionsänderungen.

---

## 1. Projektstatus

- Das Repository ist ein Fork des ursprünglichen Projekts [amirzaidi/Shade](https://github.com/amirzaidi/Shade).
- Der Arbeitsbranch `android17-compat` wurde auf Basis von `q` angelegt.
- Der ursprüngliche Branch `q` bleibt unangetastet.
- Die bisherige Bestandsaufnahme hat nur lesend stattgefunden. In diesem Arbeitsbranch wurden bis auf diese Dokumentation keine Programmdateien verändert.
- Ein erfolgreicher Referenz-Build wurde noch nicht durchgeführt. Die aktuelle Buildfähigkeit ist daher **nicht bestätigt**.

## 2. Festgestellte technische Ausgangslage

Die untersuchten Build-Dateien zeigen einen älteren Android-/Launcher3-Build-Unterbau:

| Bestandteil | Im Repository eingestellter Wert |
|---|---|
| Android Gradle Plugin | 3.3.3 |
| Gradle Wrapper | Im Repository nicht vorhanden |
| Compile SDK | `android-30` |
| Build Tools | 28.0.3 |
| Java-Quell-/Zielversion | 1.8 |
| minSdkVersion | 24 |
| targetSdkVersion | 33 in `build.gradle`; 29 in mehreren Manifesten |
| AndroidX-Version | 1.0.0-beta01 |
| Protobuf Gradle Plugin | 0.8.9 |
| Protobuf Compiler | 3.0.0-alpha-3 |
| Protobuf Nano | 3.0.0-alpha-7 |

Weitere technische Besonderheiten:

- Das Projekt verwendet vorgefertigte Android-Framework-JARs unter `prebuilts/`.
- Beim Java-Compile wird ein zusätzliches Boot-Classpath-Argument gesetzt: `-Xbootclasspath/p:...`.
- Shade enthält eine eigene Smali-/DEX-Verarbeitung und wandelt Teile davon beim Build in JAR-Dateien um.
- Es gibt mehrere Produkt-Flavors und Varianten, unter anderem Shade sowie Varianten mit und ohne Quickstep.
- Die Projektstruktur stammt wesentlich aus dem Launcher3-Code und besitzt eigene Shade-Anpassungen.
- Das Repository enthält ältere AndroidX-, Test- und Build-Abhängigkeiten sowie das inzwischen eingestellte JCenter-Repository.

**Wichtig:** Die unterschiedlichen targetSdk-Angaben in Gradle und Manifesten müssen vor Änderungen genau geprüft werden. Es darf nicht einfach pauschal ein neuer targetSdk-Wert eingetragen werden.

## 3. Wesentliche Risiken

1. **Alte Build-Werkzeuge:** AGP 3.3.3 und die zugehörige Gradle-Generation sind mit aktuellen JDK-/Android-SDK-Umgebungen nicht ohne Weiteres kompatibel.
2. **Interne Framework-Abhängigkeiten:** Das Boot-Classpath-Verfahren und die vorgefertigten Framework-JARs können mit neueren JDKs und Build-Werkzeugen brechen.
3. **Smali-/DEX-Schritt:** Die benutzerdefinierte Build-Logik muss bei einer Aktualisierung erhalten und separat getestet werden.
4. **Alte Bibliotheken:** AndroidX und Protobuf sind sehr alt. Ein Austausch kann Quellcode- oder Laufzeitänderungen erforderlich machen.
5. **Android-Laufzeitänderungen:** Neue Android-Versionen können Verhalten bei Berechtigungen, Hintergrunddiensten, Widgets, Gesten, Paketabfragen und Launcher-Integration verändern.

Diese Punkte sind Risiken aus der Code- und Build-Konfiguration. Sie sind nicht automatisch bereits auftretende Fehler unter Android 17.

## 4. Vorgehensplan

### Phase A – Referenz sichern

- Vollständigen Quellstand und relevante Git-Historie unverändert erhalten.
- Verfügbare Build-Anleitung und benötigte SDK-/JDK-Versionen ermitteln.
- Eine möglichst originale Build-Umgebung aufsetzen.
- Einen Referenz-Build erstellen, sofern die alte Toolchain das zulässt.
- Build-Ausgaben und APK-Metadaten dokumentieren.

### Phase B – Build-System schrittweise modernisieren

- Eine passende Gradle-/JDK-/Android-Gradle-Plugin-Kombination auswählen.
- Veraltete Repository- und Abhängigkeitsdefinitionen bereinigen, soweit notwendig.
- Protobuf- und Smali-/DEX-Build-Schritte einzeln absichern.
- Framework-Prebuilts und Boot-Classpath-Verwendung auf Kompatibilität prüfen.
- Nach jeder überschaubaren Änderung einen Build ausführen.

### Phase C – Android-Kompatibilität prüfen

- Manifest-Merges und SDK-Angaben nachvollziehen.
- Berechtigungen und exportierte Komponenten prüfen.
- Hintergrunddienste, Accessibility-Dienste und Benachrichtigungszugriffe prüfen.
- Paketabfragen und App-Erkennung prüfen.
- Widgets, Verknüpfungen, Wallpaper und Launcher-Startverhalten prüfen.
- Quickstep-/Recents-Integration gesondert testen.

### Phase D – Funktionstests

Mindestens folgende vorhandene Funktionen müssen erhalten bleiben und getestet werden:

- Homescreen und App-Drawer
- Icons, Ordner und Widgets
- Gesten und Bedienung
- Benachrichtigungspunkte
- Einstellungen und Launcher-Auswahl
- Verknüpfungen und Shortcut-Erstellung
- Wallpaper-/Farbanpassungen
- Quickstep/Recents, sofern Bestandteil des verwendeten Builds

### Phase E – Android 17

- Installation und Start auf Android 17 testen.
- Shade als Standard-Launcher setzen und Neustart prüfen.
- Funktionen aus Phase D praktisch testen.
- Fehler gezielt beheben, ohne das Design oder den Funktionsumfang unnötig zu verändern.

## 5. Verbindliche Änderungsregeln

- Keine optischen Änderungen.
- Keine neuen Funktionen ohne ausdrücklichen Auftrag.
- Keine pauschale Aktualisierung sämtlicher Bibliotheken.
- Keine unnötige Erhöhung von minSdk oder targetSdk.
- Keine Entfernung vorhandener Launcher-/Quickstep-Funktionen, nur um den Build zu vereinfachen.
- Originale Copyright- und Lizenzhinweise erhalten.
- Änderungen klein und nachvollziehbar halten.
- Vor jeder größeren Umstellung einen funktionierenden Zwischenstand sichern.
- Den Branch `q` nicht verändern.
- Erst nach Prüfung und erfolgreichem Test Änderungen in den Hauptentwicklungszweig übernehmen.

## 6. Aktueller nächster Schritt

**Noch keine Modernisierung am Programmcode beginnen.**

Zuerst muss die originale Build-Umgebung rekonstruiert und ein Referenz-Build versucht werden. Falls das mit heutigen Werkzeugen nicht mehr möglich ist, wird der Fehler dokumentiert und daraus eine kontrollierte Modernisierung der Build-Kette abgeleitet.

---

*Dieses Dokument ist das fortlaufende Arbeitsprotokoll für die Shade-Modernisierung. Erkenntnisse, Testergebnisse, konkrete Änderungen und offene Punkte sollen hier ergänzt werden, damit bei späteren Arbeitsschritten keine Entscheidungen oder Anforderungen verloren gehen.*
