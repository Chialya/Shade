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

## 7. Ergänzende Analyse des Branches

Am 02.12.2026 wurde zusätzlich die Datei [ANDROID17_ANALYSE.md](https://github.com/Chialya/Shade/blob/android17-compat/ANDROID17_ANALYSE.md) geprüft. Sie enthält eine detailliertere Codeanalyse, ist aber ausdrücklich **kein Build- oder Gerätetest**. Ihre Laufzeitaussagen müssen daher praktisch bestätigt werden.

Beim Abgleich mit den tatsächlich vorhandenen Build-Dateien wurden folgende Punkte direkt bestätigt:

- `build.gradle` setzt in `defaultConfig` derzeit `targetSdkVersion 33`.
- `shade/AndroidManifest.xml` setzt dagegen `targetSdkVersion 29` und `minSdkVersion 24`.
- Die Shade-Variante verwendet in `shade/shade.gradle` die Application-ID `amirz.shade`; die Variante `customUI` ist die dazugehörige Recents-Flavor.
- Der Release-`versionCode` wird momentan in `shade/shade.gradle` aus der aktuellen Zeit in Minuten berechnet. Das steigt normalerweise mit jedem späteren Build, kann aber bei zwei Release-Builds innerhalb derselben Minute denselben Wert ergeben.
- Im untersuchten `build.gradle` ist keine Release-`signingConfig` definiert.
- Das Shade-Manifest enthält weiterhin `QUERY_ALL_PACKAGES`, zwei `<queries>`-Einträge und zwei Accessibility-Dienste (`GestureService` und `GlobalActionService`).

**Target-SDK-Prüfung:** Der Wert aus dem Gradle-`defaultConfig` kann beim Manifest-Merging den Manifestwert überschreiben. Daher darf `targetSdk 29` nicht allein aufgrund des Manifesttextes als effektiver Wert angenommen werden. Nach dem ersten APK-Build sind mindestens das zusammengeführte Manifest und die APK-Metadaten (z. B. mit `aapt dump badging` bzw. `dumpsys package`) zu prüfen. Erst dann wird entschieden, welcher niedrige Target-Wert als stabile Ausgangsbasis verwendet wird.

### 7.1 Priorität aus Claudes Codeanalyse

Die folgenden Punkte werden als konkrete Arbeitshypothesen in den Modernisierungsplan übernommen:

1. Der Smali-Backport von `android.app.prediction.*` ist vorrangig zu untersuchen. Die Analyse ordnet ihm die gefundenen Nicht-SDK-Referenzen zu. Falls die Shade-Variante tatsächlich nur Datenklassen daraus benötigt, sollen diese in ein eigenes Java-Paket überführt werden. Erst nach erfolgreichem Build und Tests dürfen Smali-Verarbeitung und nicht mehr benötigte Framework-Prebuilts entfernt werden.
2. Die beiden Accessibility-Dienste müssen unter Android 17 auch dann stabil bleiben, wenn der Nutzer ihnen keine Berechtigung erteilen kann oder Android sie entzieht.
3. Reflection auf interne Android-Klassen soll einzeln geprüft und – sofern eine öffentliche SDK-Alternative existiert – ersetzt werden.
4. Nicht verwendete Flavors, Tests und AOSP-Builddateien dürfen erst entfernt werden, wenn nachgewiesen ist, dass sie für die tatsächlich gebaute Shade-Variante nicht benötigt werden.

Die Analyse nennt `shadeCustomUI` als die relevante Release-Variante. Vor dem Entfernen anderer Varianten oder Verzeichnisse wird diese Annahme durch einen erfolgreichen Build bestätigt. Quickstep-/Recents-Funktionalität, die in der verwendeten Variante tatsächlich enthalten ist, bleibt erhalten.

## 8. Vertriebsweg: APK per Sideload statt Google Play

**Festgelegte Arbeitsannahme:** Shade wird zunächst als signierte APK außerhalb des Play Stores verteilt. Ein AAB und Play-Store-Veröffentlichungsschritte sind deshalb nicht erforderlich. Die Play-spezifischen Target-API-Vorgaben und die Play-Prüfung einer Berechtigung wie `QUERY_ALL_PACKAGES` sind für diesen Vertriebsweg nicht maßgeblich. Android-eigene Plattformregeln gelten dagegen weiterhin.

### 8.1 Target SDK und Plattformverhalten

- Ohne Play-Veröffentlichung besteht kein Play-Zwang, das Target SDK auf den jeweils aktuellen Play-Mindestwert anzuheben.
- Ein niedriges Target SDK ist daher als Kompatibilitätsstrategie möglich, solange Android die Installation noch zulässt und die benötigten Funktionen damit arbeiten.
- Das bedeutet **nicht**, dass ein niedriges Target alle Android-17-Änderungen verhindert: Änderungen, die für alle Apps gelten, betreffen Shade auch bei `targetSdk 29`.
- Änderungen, die ausdrücklich erst für Apps mit `targetSdk 37` gelten, werden durch ein niedrigeres Target zunächst nicht aktiviert. Die tatsächliche Laufzeit muss dennoch auf Android 17 getestet werden.
- `QUERY_ALL_PACKAGES` ist ohne Play-Prüfung nicht automatisch zu entfernen. Die App-Erkennung muss bei der späteren Target-Entscheidung separat geprüft werden.

### 8.2 Restricted Settings bei Sideload-Installationen

Android 17 sieht für Apps, die aus einem lokalen APK oder über einen nicht als App-Store erkannten Downloadweg installiert wurden, zusätzliche Bestätigungen für bestimmte Berechtigungen vor. Dazu gehören ausdrücklich:

- Accessibility-Dienste
- Benachrichtigungszugriff
- „Über anderen Apps einblenden“
- Nutzungszugriff
- weitere spezielle Berechtigungen

Die Freigabe erfolgt über die App-Info der betroffenen Anwendung. Das ist eine Herkunfts-/Installationsschutzmaßnahme und nicht einfach eine Play-Store-Anforderung. Ob eine konkrete Installation über ADB denselben eingeschränkten Status erhält, ist auf dem Zielgerät zu testen; das darf nicht ungeprüft angenommen werden.

**Folge für Shade:** Die Installations- und Einrichtungsanleitung muss erklären, dass Android für sideloaded Apps eine zusätzliche Freigabe in den eingeschränkten Einstellungen verlangen kann. Der konkrete Menütext kann je nach Android-Oberfläche variieren.

### 8.3 Advanced Protection und Accessibility

Android 17 beschränkt bei aktiviertem Advanced Protection den Zugriff auf die Accessibility-Service-API auf verifizierte Apps, die als Accessibility-Tools eingestuft sind. Bestehende Berechtigungen anderer Apps können entzogen werden. Shade ist ein Launcher und kein Accessibility-Tool.

Daraus folgt:

- `isAccessibilityTool` darf nicht fälschlich auf `true` gesetzt werden.
- Home-Button-Overlay, Doppeltipp zum Sperren und weitere Funktionen, die von den Shade-Accessibility-Diensten abhängen, müssen optional ausfallen können.
- Kein Absturz, keine Endlosschleife und keine wiederholte Aufforderung zur Freigabe, wenn Android die Berechtigung blockiert.
- Den Status von Advanced Protection kann die App über `AdvancedProtectionManager` abfragen, sofern die entsprechende API verfügbar ist. Eine Erkennung ist hilfreich, ersetzt aber nicht die Prüfung, ob der jeweilige Dienst tatsächlich aktiviert ist.
- Bei aktivem Advanced Protection kann zusätzlich die Installation von Apps aus unbekannten Quellen blockiert sein. Dies ist eine Android-Sicherheitsentscheidung und lässt sich nicht durch Shade umgehen.

### 8.4 Application-ID und Koexistenz mit dem Original

Die aktuelle Release-Application-ID ist laut `shade/shade.gradle` **`amirz.shade`**.

Für Updates gilt:

- Android akzeptiert ein Update nur bei passender Application-ID und kompatiblem Signaturzertifikat.
- Ein eigenes Release-Zertifikat ist nicht der Schlüssel des ursprünglichen Shade-Entwicklers. Deshalb kann eine mit dem eigenen Schlüssel signierte APK nicht einfach als Update über eine bereits installierte Original-App mit anderer Signatur installiert werden.
- Soll das Original parallel installiert bleiben, braucht Shade eine eigene Application-ID.
- Soll die eigene Version das Original ersetzen, muss vorher geklärt werden, wie die bestehende Installation und deren Launcher-Daten behandelt werden. Eine Deinstallation kann lokale App-Daten entfernen.

Ein Teil der Provider-Authorities und Berechtigungsnamen wird bereits über `${packageName}` gebildet. Bei einer Änderung der Application-ID müssen trotzdem alle hart codierten Paketnamen, Authorities, Intents und Bridge-Verbindungen geprüft werden.

**Offene Entscheidung vor dem ersten eigenen Release:** Original-Shade parallel behalten oder durch die eigene signierte Variante ersetzen. Bis zu dieser Entscheidung bleibt `amirz.shade` unverändert.

### 8.5 Release-Signierung und Updates

- Für eigene Release-APKs wird ein eigener, dauerhaft gesicherter Keystore benötigt.
- Der Keystore und Passwörter gehören nicht ins öffentliche Repository.
- Derselbe Schlüssel muss für alle späteren Updates dieser Application-ID verwendet werden.
- Der Release-Build braucht eine explizite, geschützte Signierungskonfiguration. Im aktuell untersuchten `build.gradle` ist diese noch nicht vorhanden.
- Moderne APK-Signaturschemata (mindestens v2, zusätzlich v3 für breite aktuelle Unterstützung) sollen nach der Build-Modernisierung explizit geprüft werden. Nicht ungeprüft behaupten, dass eine bestimmte AGP-Version automatisch alle gewünschten Schemata aktiviert.
- Nach dem Build wird die APK mit `apksigner verify --verbose --print-certs` kontrolliert. Zertifikat-Fingerprint und aktivierte Signaturschemata werden dokumentiert.
- Als Verteiler eignet sich ein GitHub Release mit signierter APK, Versionshinweisen und SHA-256-Prüfsumme. Es gibt dabei keine automatische Play-Aktualisierung; Updates müssen über diesen Release-Weg bereitgestellt werden.

Der bisherige zeitbasierte `versionCode` ist grundsätzlich aufsteigend, hat aber eine Minutenauflösung. Für die spätere Release-Pipeline ist eine eindeutige, monotone Buildnummer vorzuziehen, damit zwei Builds innerhalb einer Minute nicht denselben `versionCode` erhalten.

## 9. Ergänzte Test-Checkliste für die Sideload-Variante

1. Release-APK lokal installieren und effektive Application-ID, `versionCode`, `versionName` und `targetSdk` aus dem installierten Paket auslesen.
2. Installation über ADB und – sofern möglich – über einen Dateimanager/Browser getrennt testen. Prüfen, ob Android Restricted Settings anzeigt.
3. Accessibility-, Overlay- und Benachrichtigungszugriff einzeln einrichten und testen.
4. Advanced Protection aktivieren und prüfen, ob Shade die betroffenen Funktionen ohne Absturz oder Endlosschleife deaktiviert.
5. Advanced Protection deaktivieren und prüfen, ob die Funktionen nach erneuter Freigabe wieder arbeiten.
6. Ein Update mit derselben Application-ID und demselben Zertifikat installieren. Anschließend eine Installation mit abweichendem Zertifikat nur als Negativtest prüfen.
7. Zertifikat-Fingerprint und APK-Signaturschemata protokollieren.

## 10. Aktualisierter nächster Schritt

Weiterhin zuerst die originale Build-Umgebung rekonstruieren und einen Referenz-Build versuchen. Noch keine Programmdateien ändern.

Vor dem ersten signierten Release muss zusätzlich die Application-ID-Entscheidung aus Abschnitt 8.4 getroffen werden. Die Sideload-Einschränkungen werden in die späteren Geräte- und Funktionstests aufgenommen.


## 11. Offizielle Quellen zur Sideload- und Android-17-Analyse

- [Android 17 – Verhaltensänderungen für alle Apps](https://developer.android.com/about/versions/17/behavior-changes-all): Plattformänderungen, die unabhängig vom `targetSdk` gelten, insbesondere die App-Speicherlimits.
- [Android 17 – Verhaltensänderungen für Apps mit targetSdk 37](https://developer.android.com/about/versions/17/behavior-changes-17): Änderungen, die erst bei Ausrichtung auf API 37 greifen.
- [Android 17 – Compatibility Definition Document, Abschnitt „Restricted settings“](https://source.android.com/docs/compatibility/17/android-17-cdd): Herkunftserkennung für lokale/Sideload-Installationen und zusätzliche Bestätigung für Accessibility, Notification Listener, Overlay und weitere spezielle Berechtigungen.
- [Android – Advanced Protection Mode](https://developer.android.com/privacy-and-security/advanced-protection-mode): Advanced Protection, blockierte Sideload-Installationen sowie API zur Abfrage des Schutzstatus.
- [Google – Android Advanced Protection Updates](https://blog.google/security/android-advanced-protection-updates/): Accessibility-Schutzmaßnahme in Android 17, die AccessibilityService-Zugriff auf verifizierte Accessibility-Tools beschränkt.
- [Google Play – Target API Level Requirements](https://developer.android.com/google/play/requirements/target-sdk): Target-API-Vorgaben als Anforderungen an das Einreichen bzw. die Verfügbarkeit einer App in Google Play.
- [Android – App-Signierung](https://developer.android.com/studio/publish/app-signing): sichere Verwaltung des eigenen Signaturschlüssels und Release-Signierung.

**Einordnung:** Sideloading befreit die App nicht von Android-Plattformregeln. Die Restricted-Settings-Bestätigung richtet sich nach dem Installationsursprung und den angeforderten Spezialberechtigungen. Die Accessibility-Sperre ist an den aktivierten Advanced-Protection-Modus gebunden. Geräte- und Installationswegtests bleiben erforderlich.


## 12. CI-Build und dauerhafte DSK-Signierung

Am 02.12.2026 wurde auf `android17-compat` ein GitHub-Actions-Workflow für signierte Test-APKs eingerichtet: `.github/workflows/shade-ci.yml`.

- Die Test-APK verwendet die reguläre Shade-Application-ID `amirz.shade`. Es wird kein `.debug`-Paket-Suffix und kein `-debug`-Versionssuffix angehängt.
- Alle Testbuilds werden zwingend mit dem dauerhaften DSK-Keystore signiert (Secret `DSK_SIGNING`), Alias `synocourier`.
- Benötigte Repository-Secrets: `DSK_SIGNING`, `ANDROID_KEYSTORE_PASSWORD` und `ANDROID_KEY_PASSWORD`.
- Fehlt ein Secret oder stimmt der Keystore/Alias nicht, bricht der Workflow ab. Es gibt keinen Rückfall auf einen automatisch generierten Debug-Schlüssel.
- Nach dem Build wird der SHA-256-Zertifikatsfingerabdruck gegen den erwarteten DSK-Fingerabdruck geprüft.
- Der Workflow läuft bei Pushes auf `android17-compat` und manuell. Pull-Request-Builds sind bewusst nicht aktiviert, damit keine Signatur-Secrets in nicht vertrauenswürdigen PR-Kontexten verwendet werden.
- Die interne Gradle-Variante heißt weiterhin `Debug`, weil sie den nicht-minifizierten Test-Buildtyp verwendet. Das ist nur eine technische Build-Variante; Paket-ID, Versionsname und bereitgestelltes APK heißen nicht `debug`.
- Das APK-Artefakt heißt `Shade-android17-compat-test.apk` und wird sieben Tage bereitgestellt.
- Externe Actions sind auf vollständige Commit-SHAs festgelegt; Checkout speichert keine Git-Credentials und der Workflow besitzt nur `contents: read`.
- Die alte Toolchain wird vorläufig mit JDK 8, Android SDK 30, Build Tools 28.0.3 und SHA-256-geprüftem Gradle 4.10.3 gebaut.

**Update-Regel:** Testbuilds mit dieser Application-ID sind untereinander updatefähig, solange sie mit demselben DSK-Zertifikat signiert und die Android-Versionierung nicht zurückgesetzt wird. Eine bereits installierte Original-Shade-App mit abweichendem Signaturzertifikat kann Android weiterhin nicht als Update akzeptieren.

**Status:** Workflow und Gradle-Konfiguration sind angepasst. Ein erfolgreicher Lauf mit den im Repository hinterlegten DSK-Secrets und die tatsächliche Installation eines Folge-Builds müssen noch bestätigt werden.

## 13. Verbindliche Zielplattform und Architekturstrategie (aktualisiert am 02.12.2026)

Dieser Abschnitt präzisiert und ersetzt bei Widersprüchen ältere Aussagen in diesem Dokument, insbesondere die früheren allgemeinen Regeln gegen eine Erhöhung von `minSdkVersion` oder `targetSdkVersion`.

### 13.1 Unterstützte Android-Versionen

- **Mindestversion: Android 16 (API 35).** Unterstützung älterer Android-Versionen ist kein Entwicklungsziel mehr.
- **Primäre Zielplattform: Android 17 (API 37).**
- Compile- und Target-SDK sollen auf Android 17/API 37 ausgerichtet werden, sobald die verwendete Toolchain dies stabil unterstützt.
- Wir nutzen aktuelle Android-Sicherheits- und Plattformverhalten bewusst und wollen keine veralteten Verhaltensweisen allein aus Gründen der Abwärtskompatibilität konservieren.
- Eine spätere Anhebung der Mindestversion bleibt möglich, wenn sie technisch sinnvoll ist. Sie erfolgt bewusst und dokumentiert.

### 13.2 Zukunftsfähigkeit für Android 18 und folgende Versionen

Das Ziel ist nicht nur, Shade unter Android 17 zum Laufen zu bringen. Die App soll auch auf nachfolgenden Android-Versionen möglichst lange funktionsfähig bleiben.

Dafür gelten folgende Architekturregeln:

1. **Modularität erhalten:** Bestehende sinnvolle Modul- und Klassenverantwortlichkeiten bleiben bestehen. Kein pauschaler Rewrite.
2. **Plattformabhängigkeiten kapseln:** Android-spezifische oder interne Schnittstellen werden möglichst hinter klar abgegrenzten Adaptern bzw. Modulen gehalten.
3. **Austauschbarkeit:** Wenn Google eine Android-Schnittstelle ändert oder entfernt, soll möglichst nur das betroffene Modul angepasst werden müssen.
4. **Öffentliche APIs bevorzugen:** Für neue oder modernisierte Implementierungen sind stabile öffentliche Android-APIs zu bevorzugen. Nicht-SDK-/Hidden-APIs nur dann weiterverwenden, wenn es keine geeignete Alternative gibt und die Abhängigkeit ausdrücklich dokumentiert sowie getestet ist.
5. **Keine unnötigen Umbauten:** Funktionierender Code wird nur geändert, wenn eine konkrete technische Notwendigkeit, ein Sicherheitsgrund oder ein klarer Wartungsvorteil vorliegt.

### 13.3 Vorgehen bei Modernisierungen

- Zuerst muss eine Altlast oder Inkompatibilität konkret nachgewiesen bzw. anhand einer klaren Android-Änderung begründet werden.
- Änderungen sollen möglichst klein, lokal und rückverfolgbar bleiben.
- Nach jeder abgeschlossenen Änderung wird ein Build ausgeführt. Änderungen gelten erst nach erfolgreichem Build als buildseitig bestätigt.
- Relevante Funktionen werden zusätzlich auf Android 17 praktisch getestet; ein erfolgreicher Build allein beweist keine Laufzeitkompatibilität.
- Bei jeder Änderung ist zu prüfen, ob sie die spätere Anpassung an Android 18+ erleichtert oder unnötig erschwert.
- Bestehendes UI, Bedienverhalten und Funktionsumfang bleiben unverändert, sofern keine ausdrücklich beauftragte Änderung oder zwingende Plattformanpassung vorliegt.

### 13.4 Verbindliche Arbeitsanweisung für menschliche und KI-Mitwirkende

Diese Zielsetzung gilt gleichermaßen für alle Entwickler und KI-Assistenten, ausdrücklich auch für Claude:

**Android 16 ist die Mindestplattform, Android 17 die primäre Entwicklungs- und Testplattform. Der Code soll modular und mit möglichst geringem Anpassungsaufwand auf Android 18 und späteren Versionen weiterlaufen. Modernisiert werden nur klar identifizierte Altlasten und tatsächlich notwendige Komponenten. Bestehende Modularität und bewährte Shade-Funktionalität sind zu erhalten; unnötige Refactorings und ein Rewrite sind zu vermeiden.**

## 14. Entfernen des Prediction-Smali-Backports (02.12.2026)

Nach dem erfolgreichen Build 13 wurde die erste Bereinigung des Prediction-Backports durchgeführt:

- Die 28 Smali-Dateien unter `shade/smali/android/app/prediction/` wurden entfernt. Shade verwendet für seine App-Vorschläge jetzt die eigenen Java-Datenklassen unter `amirz.shade.appprediction.model`.
- Die nicht mehr benötigte `prebuilts/libs/framework.jar` wurde entfernt.
- Der Compiler-Parameter `-Xbootclasspath/p:prebuilts/libs/framework.jar` wurde aus `build.gradle` entfernt.
- Die übrige Smali-/dex2jar-Verarbeitung bleibt vorerst bestehen, da weitere Smali-Pakete (insbesondere Launcher-Client-/Overlay-Komponenten) noch Teil des Builds sind. Sie wird nicht pauschal gelöscht.

**Commit:** `d29e84dbf0ebd466995cb80f760f968f1dea0fdf`.

**Prüfstatus:** Die Änderung ist eingecheckt. Der darauf folgende Build muss noch bestätigen, dass Java-Compile und APK-Erzeugung ohne das Framework-Prebuilt funktionieren. Erst nach erfolgreichem Build wird diese Bereinigung als buildseitig bestätigt betrachtet. Ein Gerätetest der App-Vorschläge steht ebenfalls noch aus.


## 15. Status nach Build 17 und Audit der Android-internen APIs (02.12.2026)

### 15.1 Build 17 bestätigt

Build 17 wurde erfolgreich abgeschlossen:

- Commit: `ac2d49919fb11a92b18c0ce85338f707520cff8d`
- Build: [GitHub Actions – Build 17](https://github.com/Chialya/Shade/actions/runs/46850583888)
- Kompilierung: erfolgreich
- DSK-Signaturprüfung: erfolgreich
- APK-Artefakt `Shade-android17-compat-test`: erfolgreich hochgeladen
- APK-Größe: ca. 3 MB

Damit ist bestätigt, dass die Entfernung des Prediction-Smali-Backports, der `framework.jar` und des zusätzlichen Boot-Classpath-Parameters zusammen mit der Umstellung in `SimpleIconCache` buildfähig ist. Ein Laufzeittest auf Android 17 ist damit nicht ersetzt.

### 15.2 Versteckte Android-APIs: Ergebnis der Einzelprüfung

| Stelle | Befund | Entscheidung |
|---|---|---|
| `ShadeFont` – `Typeface.sSystemFontMap` | Private interne Typeface-Datenstruktur. Eine öffentliche API zum globalen Ersetzen der System-Schriftzuordnung existiert nicht. | Vorläufig erhalten. Die Funktion ist nutzerseitig relevant. Zugriff bleibt in `ShadeFont` gekapselt und muss auf Android 17 praktisch getestet werden. |
| `StatusBarTouchController` – `StatusBarManager.expandNotificationsPanel` | Versteckte Systemfunktion. Eine gleichwertige öffentliche API für gewöhnliche Drittanbieter-Launcher ist nicht vorhanden. | Vorläufig erhalten. Der Controller darf die Geste aber nicht konsumieren, wenn Reflection oder Systemdienst nicht verfügbar sind. |
| `WallpaperManagerCompatVOMR1` – `WallpaperColors.getColorHints()` | Die Methode ist eine öffentliche API ab API 31. Das aktuelle Projekt kompiliert jedoch noch gegen API 30. | Reflection bleibt bis zur Anhebung des Compile-SDK bestehen. Danach durch direkten SDK-Aufruf mit passender API-Grenze ersetzen. |
| `Utilities.getSystemProperty()` | Greift reflektiv auf die interne Klasse `android.os.SystemProperties` zu. Im untersuchten Code wird damit `sys.boot_completed` gelesen; bei nicht verfügbarem Zugriff gilt der Default bereits als abgeschlossen. | Noch nicht ändern. Vor einer Entfernung müssen alle Aufrufstellen und die Boot-Initialisierung geprüft werden. |

Quellen für die öffentliche Wallpaper-API: [Android API-Referenz – WallpaperColors](https://developer.android.com/reference/android/app/WallpaperColors). `getColorHints()` ist dort ausdrücklich ab API 31 ausgewiesen.

### 15.3 Defensive Korrektur der Statusleisten-Geste

In `StatusBarTouchController` wurde nach Build 17 eine konkrete Fehlerbehandlung ergänzt:

- Die Geste wird nur noch abgefangen, wenn sowohl die reflektierte Methode als auch der Statusleisten-Systemdienst verfügbar sind.
- Ist die versteckte API nicht verfügbar, bleibt die Geste für die normale Android-Systemverarbeitung frei.
- Der normale Pfad bleibt unverändert, wenn die API verfügbar ist.

Commit: `b077a6f9a7cafab6670525e697e572f7b8a05bfe`.

Der Code-Commit ist vorhanden. Ein eigener CI-Build für diesen Commit muss noch ausgeführt und bestätigt werden.

### 15.4 Receiver-Anpassungen vor dem Target-SDK-Wechsel

Bei der Umstellung auf API 33 oder höher müssen dynamisch registrierte BroadcastReceiver explizite Export-Flags erhalten.

Bereits identifizierte Stellen:

- `SimpleIconCache`: Empfänger für `ACTION_MANAGED_PROFILE_ADDED` und `ACTION_MANAGED_PROFILE_REMOVED`. Da diese System-Broadcasts empfangen werden müssen, ist die Export-Konfiguration gezielt zu prüfen.
- `GlobalActionService`: interner Empfänger für Shade-Aktionen `SLEEP` und `RECENTS`. Dieser soll nicht für fremde Apps exportiert werden; die vorhandene Signaturberechtigung bleibt zusätzlich zu prüfen.

Diese Anpassung wird zusammen mit der SDK-/Toolchain-Anhebung umgesetzt, weil der aktuelle Compile-SDK-Stand 30 die neueren Receiver-Flags nicht bereitstellt. Nicht vorzeitig nur den Target-SDK-Wert ändern.

### 15.5 Nächste technische Reihenfolge

1. CI-Build des Statusleisten-Guards bestätigen.
2. Gradle-/AGP-Modernisierung vorbereiten: Der aktuelle Stand AGP 3.3.3, Gradle 4.10.3, JDK 8 und Compile-SDK 30 ist der zentrale Engpass für die Android-16/17-Zielplattform.
3. Compile-SDK mindestens auf API 35, anschließend auf API 37 anheben.
4. Danach `WallpaperColors.getColorHints()` direkt über die öffentliche API verwenden.
5. Receiver-Flags ergänzen und Manifest-Merges sowie effektives min-/targetSdk kontrollieren.
6. Erst anschließend die Laufzeitabhängigkeiten der Accessibility-Dienste, Font-Anpassung und Statusleisten-Geste auf Android 17 praktisch testen.

Es werden keine versteckten APIs nur aus Prinzip entfernt. Wenn keine geeignete öffentliche Alternative existiert und die Funktion relevant ist, bleibt die Abhängigkeit gekapselt, dokumentiert und wird auf der Zielplattform getestet.


## 16. Build 20 und erste Toolchain-Migration (02.12.2026)

### 16.1 Praktischer Referenztest

Build 20 wurde erfolgreich abgeschlossen und auf einem Android-17-Gerät kurz getestet:

- Die Test-APK ließ sich parallel zur Original-App installieren.
- Die Paket-ID der Testversion enthält wieder das gewünschte Suffix `.debug`.
- Die App startete und zeigte im Kurztest keine Abstürze.
- Die Installation über den Android-Dateibrowser wurde blockiert; über DS file war sie nach Bestätigung einer Android-Warnung möglich. Das ist zunächst als Verhalten des Installations-/Schutzpfads zu behandeln, nicht als Shade-Laufzeitfehler.

Build 20 ist damit der erste praktisch gestartete Referenzstand für die weitere Modernisierung. Ein kurzer Starttest ersetzt keine vollständige Funktionsprüfung.

### 16.2 Erste kontrollierte Toolchain-Stufe

Ausgangswerte vor dieser Stufe:

- Android Gradle Plugin 3.3.3
- Gradle 4.10.3
- JDK 8 für den Gradle-Build
- Compile-SDK 30 und Build Tools 28.0.3

Erste Anpassung:

- Android Gradle Plugin wird auf 3.6.4 angehoben.
- Gradle wird auf 5.6.4 angehoben.
- JDK 8 bleibt zunächst bestehen.
- Compile-SDK, Build Tools, Java-Quellversion, AndroidX, Protobuf und die Smali-/dex2jar-Logik bleiben in dieser Stufe unverändert.
- Der CI-Workflow lädt Gradle 5.6.4 weiterhin direkt und prüft dessen SHA-256 gegen den offiziellen Wert.

Die Kombination ist laut offizieller Android-Dokumentation kompatibel: AGP 3.6.x benötigt mindestens Gradle 5.6.4. Quelle: [Android Gradle Plugin – Gradle-Kompatibilität](https://developer.android.com/build/releases/about-agp). Der offizielle SHA-256-Wert für Gradle 5.6.4 wird von Gradle veröffentlicht: [Gradle Release Checksums](https://gradle.org/release-checksums/).

**Prüfkriterien für diese Stufe:**

1. Gradle startet unter JDK 8.
2. Android- und Protobuf-Plugins konfigurieren das Projekt.
3. Smali-/dex2jar-Tasks werden weiterhin korrekt erzeugt.
4. `assembleShadeCustomUIDebug` baut die APK.
5. Die APK wird mit dem unveränderten DSK-Zertifikat signiert.
6. Das APK-Artefakt wird hochgeladen.

Erst nach erfolgreichem CI-Lauf gilt diese Toolchain-Stufe als buildseitig bestätigt. Bei Fehlern werden nur die konkret betroffenen Buildskripte angepasst. Die nächste Stufe (AGP 4.2.x / Gradle 6.7.1) beginnt erst danach.

### 16.3 Unveränderte Grenzen

In dieser ersten Stufe werden ausdrücklich noch nicht geändert:

- Application-ID und Debug-Suffix
- Signierschlüssel
- minSdk und targetSdk
- Compile-SDK und Build Tools
- App-Funktionen, UI und Launcher-Verhalten
- Smali-/DEX-Inhalte oder die eigentliche Java-Architektur


## 17. Zweite Toolchain-Stufe: AGP 4.2.2 / Gradle 6.7.1 (02.12.2026)

Nach dem erfolgreichen Build 21 wurde die nächste isolierte Stufe vorbereitet:

- Android Gradle Plugin: 3.6.4 → 4.2.2
- Gradle: 5.6.4 → 6.7.1
- Android Build Tools: 28.0.3 → 30.0.2 (Mindest-/Standardversion der AGP-4.2-Generation)
- JDK bleibt vorerst 8.
- Compile-SDK bleibt 30.
- minSdk, targetSdk, Java-Quellcode, Smali-Tasks und App-Funktionen bleiben unverändert.

Die Android-Dokumentation nennt Gradle 6.7.1 als Mindestversion für AGP 4.2.0+. Die AGP-4.2.0-Versionshinweise nennen Build Tools 30.0.2 als Mindest-/Standardversion. Quellen:
- [AGP-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [AGP 4.2.0 Release Notes](https://developer.android.com/build/releases/agp-4-2-0-release-notes)

Gradle 6.7.1 Binary-Distribution SHA-256 laut offizieller Gradle-Checksummliste:
`3239b5ed86c3838a37d983ac100573f64c1f3fd8e1eb6c89fa5f9529b5ec091d`.

**Erwarteter Prüfpunkt:** Dieser Build soll zeigen, ob das bestehende Groovy-Buildsystem, das Protobuf-Plugin 0.8.9, die dynamischen Smali-/dex2jar-Tasks und die alte AGP-Variant-API bereits mit AGP 4.2.2 / Gradle 6.7.1 funktionieren. Falls nicht, werden ausschließlich die konkret fehlerhaften Stellen angepasst. Die nächste Toolchain-Stufe beginnt erst nach erfolgreicher Signatur- und Artefaktprüfung.


## 18. Build 22: Manifest-Merger-Anforderung (02.12.2026)

Build 22 (AGP 4.2.2 / Gradle 6.7.1) erreichte die Manifest-Verarbeitung, scheiterte dort jedoch mit der Android-12+-Anforderung, dass Komponenten mit Intent-Filtern ein explizites `android:exported` benötigen.

Die Shade-spezifischen Launcher-Komponenten besitzen bereits explizite Exportwerte. Im gemeinsamen Launcher3-Basemanifest fehlte der Wert jedoch noch bei `com.android.launcher3.Launcher`. Dieser Eintrag wurde ebenfalls auf `android:exported="true"` gesetzt. Das entspricht seiner bisherigen Launcher-Rolle (HOME/LAUNCHER-Intent-Filter) und ändert nicht das Verhalten der Shade-spezifischen Launcher-Aktivität.

**Build 22:** fehlgeschlagen bei `:processShadeCustomUIDebugMainManifest`; Signaturprüfung und Artefakt-Upload wurden deshalb übersprungen.

**Korrektur:** Commit `06558944bc5b52825671749f3d2f22a1f0abea2c`. Der nächste CI-Lauf muss bestätigen, ob damit der Manifest-Merge erfolgreich ist und welche weiteren AGP-4.2-Kompatibilitätsprobleme gegebenenfalls noch auftreten.



## 19. Build 24: AGP 4.2.2 erfolgreich bestätigt (02.12.2026)

Build 24 wurde auf Commit `91f7177262f3e19bbe62553c3510e67183c02e18` erfolgreich abgeschlossen. Der CI-Lauf bestätigt:

- Gradle 6.7.1 und AGP 4.2.2 konfigurieren und bauen das Projekt.
- Der Manifest-Merge läuft nach der expliziten `android:exported`-Korrektur durch.
- Die Shade-Test-APK wird erstellt.
- Die APK-Signatur entspricht weiterhin dem festgelegten DSK-Zertifikat.
- Das Artefakt `Shade-android17-compat-debug` wurde erfolgreich hochgeladen.

Build 23 wurde abgebrochen; Build 24 ist der erfolgreiche Nachweis für diese Stufe. Die APK wurde durch CI erstellt und signiert; ein neuer Gerätetest ist damit nicht automatisch erfolgt.

## 20. Dritte Toolchain-Stufe: AGP 7.0.4 / Gradle 7.0.2 / JDK 11

Die nächste isolierte Build-Stufe hebt ausschließlich die Build-Werkzeuge an:

- Android Gradle Plugin: 4.2.2 → 7.0.4
- Gradle: 6.7.1 → 7.0.2
- JDK für Gradle: 8 → 11
- Build Tools bleiben bei 30.0.2.
- Compile-SDK bleibt bei 30.
- Protobuf-Plugin 0.8.9, Java-Quellversion 1.8, minSdk, targetSdk, Manifest und App-Code bleiben zunächst unverändert.

Die offiziellen AGP-7.0-Versionshinweise nennen JDK 11 und Gradle 7.0.2 als Anforderungen bzw. Standardkombination. Die AGP-Kompatibilitätstabelle führt Gradle 7.0 als Mindestversion; für diesen CI-Schritt wird die in den Release Notes genannte Patchversion 7.0.2 verwendet.

Quellen:
- [AGP 7.0 Release Notes](https://developer.android.com/build/releases/agp-7-0-0-release-notes)
- [AGP-/Gradle-Kompatibilität](https://developer.android.com/build/releases/about-agp)
- [Offizielle Gradle-Checksummen](https://gradle.org/release-checksums/)

SHA-256 der Gradle-7.0.2-Binärdistribution:
`0e46229820205440b48a5501122002842b82886e76af35f0f3a069243dca4b3c`.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, Protobuf-Plugin, dynamische Smali-/dex2jar-Tasks, APK-Erstellung, unveränderte DSK-Signatur und Artefakt-Upload. Bei Fehlern werden nur konkret nachgewiesene Inkompatibilitäten angepasst. Die nächste Toolchain-Stufe beginnt erst nach einem erfolgreichen CI-Lauf.



## 21. Build 25: Gradle-Task-Validierung der Smali-Klasse (02.12.2026)

Build 25 startete erfolgreich mit JDK 11, Gradle 7.0.2 und AGP 7.0.4. Die Projektkonfiguration und die Android-/Protobuf-Plugins wurden geladen. Der Build brach beim ersten Task `smali_to_dex_com_google_android_aidl` ab.

**Konkrete Ursache:** Die eigene Klasse `buildSrc/src/main/java/smali/SmaliTask.java` besitzt die Property `smaliScript` mit einem öffentlichen Getter, aber ohne Gradle-Property-Annotation. Gradle 7 validiert Task-Eigenschaften strenger und verlangt für jede erkannte Property eine Einordnung als Input, Output oder Internal.

**Gezielte Korrektur:** Der Getter `getSmaliScript()` erhält `@Internal`. Die Property ist im aktuellen Task-Code weder Eingabe noch Ausgabe der Smali-Ausführung; die tatsächlichen Quellen und das DEX-Ziel sind bereits über `@InputFiles` und `@OutputFile` gekennzeichnet. Die Smali-Verarbeitung selbst und ihre Abhängigkeiten bleiben unverändert.

Build 25 erreichte weder APK-Erstellung noch Signaturprüfung oder Artefakt-Upload. Die Korrektur muss im nächsten CI-Lauf verifiziert werden.


## 22. Build 28: Protobuf-Plugin-Task-Validierung (02.12.2026)

Nach der Korrektur des eigenen Smali-Tasks lief Build 28 weiter bis zur Ausführung des Protobuf-Tasks `:extractCustomUIProto`. Gradle 7.0.2 brach dort wegen nicht annotierter Properties der Klasse `ProtobufExtract` aus dem verwendeten Protobuf-Gradle-Plugin 0.8.9 ab: `destDir` und `isTest`.

**Gezielte Korrektur:** Das Protobuf-Gradle-Plugin wird von 0.8.9 auf 0.8.18 aktualisiert. In der Quellversion 0.8.18 sind die entsprechenden Properties bereits korrekt als `@OutputDirectory` (destDir) und `@Input` (isTest) annotiert. Damit wird die Ursache im Plugin behoben, statt fremden Plugin-Code im Projekt nachzubauen oder die Gradle-Validierung abzuschalten.

Die Protobuf-Konfiguration, Compiler-Versionen, Nano-Protobuf-Abhängigkeit, generierten Protobuf-Inhalte und App-Funktionen bleiben unverändert. Die Änderung ist zunächst auf die Plugin-Version begrenzt.

**Build 28:** fehlgeschlagen bei `:extractCustomUIProto`; APK-Erstellung, DSK-Signaturprüfung und Artefakt-Upload wurden nicht erreicht. Die Plugin-Aktualisierung muss durch den nächsten CI-Lauf bestätigt werden.

Quellen:
- [Protobuf-Gradle-Plugin 0.8.18](https://github.com/google/protobuf-gradle-plugin/releases/tag/v0.8.18)
- [Quellcode ProtobufExtract 0.8.18](https://github.com/google/protobuf-gradle-plugin/blob/v0.8.18/src/main/groovy/com/google/protobuf/gradle/ProtobufExtract.groovy)


## 23. Build 29 erfolgreich und vierte Toolchain-Stufe (02.12.2026)

### 23.1 Build 29 bestätigt

Build 29 wurde auf Commit `eddd62677eeead422ab8351f6d57cdd0ff378e83` erfolgreich abgeschlossen:

- Gradle 7.0.2 und AGP 7.0.4 konfigurieren und bauen das Projekt.
- Der eigene Smali-Task wird akzeptiert.
- Der Protobuf-Task läuft nach dem Upgrade auf Plugin 0.8.18 durch.
- Die Shade-Test-APK wird erstellt.
- Die DSK-Signaturprüfung ist erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen (ca. 3,13 MB).

Build 29 bestätigt damit die Korrektur aus Abschnitt 22. Ein erneuter Gerätetest ist damit nicht erfolgt.

### 23.2 Nächster isolierter Schritt: AGP 7.1.3 / Gradle 7.2

Für die nächste Toolchain-Stufe werden ausschließlich die Build-Werkzeuge angepasst:

- Android Gradle Plugin: 7.0.4 → 7.1.3
- Gradle: 7.0.2 → 7.2
- Android Build Tools: 30.0.2 → 30.0.3
- JDK bleibt 11.
- Compile-SDK bleibt 30.
- Protobuf-Gradle-Plugin bleibt 0.8.18.
- Protobuf-Compiler, Nano-Abhängigkeit, Java-Quellversion, minSdk, targetSdk, Manifest, App-Code und Smali-/DEX-Verarbeitung bleiben unverändert.

Die AGP-7.1-Versionshinweise nennen Gradle 7.2, Build Tools 30.0.3 und JDK 11 als Kompatibilitätsbasis. Quelle: [AGP 7.1 Release Notes](https://developer.android.com/build/releases/agp-7-1-0-release-notes). Die offizielle AGP-Kompatibilitätstabelle bestätigt Gradle 7.2 als Mindestversion für AGP 7.1: [AGP-/Gradle-Kompatibilität](https://developer.android.com/build/releases/about-agp).

SHA-256 der offiziellen Gradle-7.2-Binärdistribution:
`f581709a9c35e9cb92e16f585d2c4bc99b2b1a5f85d2badbd3dc6bff59e1e6dd`.
Quelle: [Gradle Release Checksums](https://gradle.org/release-checksums/).

**Prüfpunkte:** Gradle-/AGP-Konfiguration, Protobuf-Tasks, eigene Smali-/dex2jar-Tasks, APK-Erstellung, unveränderte DSK-Signatur und Artefakt-Upload. Bei Fehlern werden nur konkret nachgewiesene Inkompatibilitäten angepasst. Die nächste Toolchain-Stufe beginnt erst nach erfolgreichem CI-Lauf.


## 24. Build 30 erfolgreich und fünfte Toolchain-Stufe (02.12.2026)

### 24.1 Build 30 bestätigt

Build 30 wurde auf Commit `f5a00c340557f7477422560daf7ac210ba3baf01` erfolgreich abgeschlossen:

- AGP 7.1.3 und Gradle 7.2 bauen das Projekt.
- APK-Erstellung, DSK-Signaturprüfung und Artefakt-Upload waren erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` ist vorhanden (3.121.379 Bytes).

Build 30 bestätigt damit die Toolchain-Stufe aus Abschnitt 23. Ein neuer Gerätetest ist nicht erfolgt.

### 24.2 Nächster isolierter Schritt: AGP 7.2.2 / Gradle 7.3.3

Die nächste Stufe ändert ausschließlich die Build-Werkzeuge:

- Android Gradle Plugin: 7.1.3 → 7.2.2
- Gradle: 7.2 → 7.3.3
- JDK bleibt 11.
- Build Tools bleiben 30.0.3.
- Compile-SDK bleibt 30.
- Protobuf-Gradle-Plugin bleibt 0.8.18.
- Protobuf-Compiler, Nano-Abhängigkeit, Java-Quellversion, minSdk, targetSdk, Manifest, App-Code und Smali-/DEX-Verarbeitung bleiben unverändert.

Die offiziellen AGP-7.2-Versionshinweise nennen Gradle 7.3.3, Build Tools 30.0.3 und JDK 11 als Mindest- bzw. Standardkombination. Die Patchversion 7.2.2 enthält zusätzliche Fehlerkorrekturen gegenüber 7.2.0. Quelle: [AGP 7.2 Release Notes](https://developer.android.com/build/releases/agp-7-2-0-release-notes).

SHA-256 der offiziellen Gradle-7.3.3-Binärdistribution:
`b586e04868a22fd817c8971330fec37e298f3242eb85c374181b12d637f80302`.
Quelle: [Gradle Release Checksums](https://gradle.org/release-checksums/).

**Zusätzlicher Prüfpunkt:** AGP 7.2 unterstützt keine gemeinsam genutzten Source-Verzeichnisse zwischen mehreren Source-Sets mehr. Der Build wird zeigen, ob die bestehende Shade-Variant-/Source-Set-Konfiguration davon betroffen ist. Es wird nichts vorsorglich umgebaut; nur ein konkret auftretender Fehler wird gezielt korrigiert.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, Protobuf-Tasks, eigene Smali-/dex2jar-Tasks, APK-Erstellung, unveränderte DSK-Signatur und Artefakt-Upload. Die nächste Toolchain-Stufe beginnt erst nach erfolgreichem CI-Lauf.


## 25. Build 31 erfolgreich: AGP 7.2.2 / Gradle 7.3.3 (02.12.2026)

Build 31 wurde auf Commit `c1dab1b2d1e1df67ecafb40cac5f469c56784e89` erfolgreich abgeschlossen:

- AGP 7.2.2 und Gradle 7.3.3 bauen das Projekt.
- Die Shade-Test-APK wurde erstellt.
- Die DSK-Signaturprüfung war erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde erfolgreich hochgeladen (3.121.307 Bytes).

Damit ist die fünfte Toolchain-Stufe bestätigt. Ein erneuter Gerätetest ist nicht erfolgt.

### 25.1 Nächster isolierter Schritt: AGP 7.3.1 / Gradle 7.4.2

Die nächste Stufe ändert ausschließlich die Build-Werkzeuge:

- Android Gradle Plugin: 7.2.2 → 7.3.1
- Gradle: 7.3.3 → 7.4.2
- JDK bleibt 11.
- Build Tools bleiben 30.0.3.
- Compile-SDK bleibt 30.
- Protobuf-Gradle-Plugin bleibt 0.8.18.
- Protobuf-Compiler, Nano-Abhängigkeit, Java-Quellversion, minSdk, targetSdk, Manifest, App-Code und Smali-/DEX-Verarbeitung bleiben unverändert.

Die offiziellen AGP-7.3-Versionshinweise nennen Gradle 7.4, Build Tools 30.0.3 und JDK 11 als Mindest- bzw. Standardkombination. Gradle 7.4.2 ist die Patchversion dieser Gradle-Linie. Die AGP-Kompatibilitätstabelle bestätigt Gradle 7.4 als Mindestversion für AGP 7.3.

Quellen:
- [AGP 7.3 Release Notes](https://developer.android.com/build/releases/agp-7-3-0-release-notes)
- [AGP-/Gradle-Kompatibilität](https://developer.android.com/build/releases/about-agp)
- [Gradle Release Checksums](https://gradle.org/release-checksums/)

SHA-256 der offiziellen Gradle-7.4.2-Binärdistribution:
`29e49b10984e585d8118b7d0bc452f944e386458df27371b49b4ac1dec4b7fda`.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, Protobuf-Tasks, eigene Smali-/dex2jar-Tasks, APK-Erstellung, unveränderte DSK-Signatur und Artefakt-Upload. Bei Fehlern werden nur konkret nachgewiesene Inkompatibilitäten angepasst. Die nächste Toolchain-Stufe beginnt erst nach erfolgreichem CI-Lauf.


## 26. Build 32: nicht existente AGP-Patchversion korrigiert (02.12.2026)

Build 32 scheiterte während der Gradle-Konfiguration, bevor Projektkompilierung oder App-Code erreicht wurden. Gradle konnte das Artefakt `com.android.tools.build:gradle:7.3.2` weder im Maven Central noch im Google Maven Repository finden.

**Ursache:** Für die AGP-7.3-Linie wurde keine Version 7.3.2 veröffentlicht. Die offizielle Android-Gradle-Plugin-Referenz listet 7.3.1 als verfügbare Patchversion; danach folgt 7.4.2. Die zuvor eingetragene 7.3.2 war eine falsche Versionsangabe und darf nicht mit Gradle 7.3.2 verwechselt werden.

**Korrektur:** AGP wird auf die tatsächlich veröffentlichte Version 7.3.1 gesetzt. Gradle 7.4.2 bleibt unverändert, da die offizielle AGP-Kompatibilitätstabelle für AGP 7.3 Gradle 7.4 als Mindestversion nennt. JDK 11, Build Tools 30.0.3, Compile-SDK 30, Protobuf-Plugin 0.8.18 und der gesamte App-Code bleiben unverändert.

Quellen:
- [Android Gradle Plugin – verfügbare Versionen](https://developer.android.com/reference/tools/gradle-api)
- [AGP-/Gradle-Kompatibilität](https://developer.android.com/build/releases/about-agp)

Build 32 erreichte weder APK-Erstellung noch Signaturprüfung oder Artefakt-Upload. Die Korrektur wird mit dem nächsten CI-Lauf geprüft.


## 27. Build 33 erfolgreich: AGP 7.3.1 / Gradle 7.4.2 (02.12.2026)

Build 33 wurde auf Commit `ff9e825b09e4ae5296d492fcef5c6382721e0d59` erfolgreich abgeschlossen:

- AGP 7.3.1 und Gradle 7.4.2 bauen das Projekt.
- Die Shade-Test-APK wurde erstellt.
- Die DSK-Signaturprüfung war erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde erfolgreich hochgeladen (3.119.827 Bytes).

Damit ist die Toolchain-Stufe AGP 7.3 bestätigt. Ein erneuter Gerätetest ist nicht erfolgt.

### 27.1 Nächster isolierter Schritt: AGP 7.4.2 / Gradle 7.5.1

Die nächste Stufe ändert ausschließlich die Build-Werkzeuge:

- Android Gradle Plugin: 7.3.1 → 7.4.2
- Gradle: 7.4.2 → 7.5.1
- JDK bleibt 11.
- Build Tools bleiben 30.0.3.
- Compile-SDK bleibt 30.
- Protobuf-Gradle-Plugin bleibt 0.8.18.
- Protobuf-Compiler, Nano-Abhängigkeit, Java-Quellversion, minSdk, targetSdk, Manifest, App-Code und Smali-/DEX-Verarbeitung bleiben unverändert.

Die offiziellen AGP-7.4-Versionshinweise nennen Gradle 7.5, Build Tools 30.0.3 und JDK 11 als Mindest- bzw. Standardkombination. Gradle 7.5.1 erfüllt die Gradle-Mindestversion. Die AGP-Kompatibilitätstabelle bestätigt Gradle 7.5 als Mindestversion für AGP 7.4.

Quellen:
- [AGP 7.4 Release Notes](https://developer.android.com/build/releases/agp-7-4-0-release-notes)
- [AGP-/Gradle-Kompatibilität](https://developer.android.com/build/releases/about-agp)
- [Gradle Release Checksums](https://gradle.org/release-checksums/)

SHA-256 der offiziellen Gradle-7.5.1-Binärdistribution:
`f6b8596b10cce501591e92f229816aa4046424f3b24d771751b06779d58c8ec4`.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, Protobuf-Tasks, eigene Smali-/dex2jar-Tasks, APK-Erstellung, unveränderte DSK-Signatur und Artefakt-Upload. Bei Fehlern werden nur konkret nachgewiesene Inkompatibilitäten angepasst. Die nächste Toolchain-Stufe beginnt erst nach erfolgreichem CI-Lauf.


## 28. Build 34 erfolgreich und sechste Toolchain-Stufe: AGP 8.0.2 / Gradle 8.0.2 / JDK 17 (02.12.2026)

### 28.1 Build 34 bestätigt

Build 34 wurde auf Commit `27bcf4b7d8dad374e1c9eb4ed69e00871b52b908` erfolgreich abgeschlossen:

- AGP 7.4.2 und Gradle 7.5.1 bauen das Projekt.
- APK-Erstellung und DSK-Signaturprüfung waren erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen (3.106.312 Bytes).

### 28.2 Nächste isolierte Toolchain-Stufe

Die nächste Stufe wechselt auf:

- Android Gradle Plugin: 7.4.2 → 8.0.2
- Gradle: 7.5.1 → 8.0.2
- JDK für Gradle: 11 → 17
- Build Tools bleiben 30.0.3.
- Compile-SDK bleibt 30.
- Protobuf-Gradle-Plugin bleibt 0.8.18.
- Protobuf-Compiler, Nano-Abhängigkeit, Java-Quellversion, minSdk, targetSdk, Manifest-Verhalten, App-Code und Smali-/DEX-Verarbeitung bleiben ansonsten unverändert.

AGP 8.0 benötigt mindestens Gradle 8.0 und JDK 17. Für diesen Schritt werden die Patchversionen AGP 8.0.2 und Gradle 8.0.2 verwendet. Die offizielle AGP-Kompatibilitätstabelle bestätigt die Gradle-Anforderung; die AGP-8.0-Release-Notes nennen JDK 17 und Build Tools 30.0.3. Der offizielle SHA-256-Wert der Gradle-8.0.2-Binärdistribution lautet:

`ff7bf6a86f09b9b2c40bb8f48b25fc19cf2b2664fd1d220cd7ab833ec758d0d7`.

**Notwendige AGP-8-Anpassung:** AGP 8 verlangt ein explizites `namespace`. Es wird deshalb ausschließlich für die beiden Android-Module ergänzt:
- Hauptmodul: `com.android.launcher3` (entspricht dem bisherigen Manifest-Paket und dem Java-/R-Namespace).
- IconLoader-Bibliothek: `com.android.launcher3.icons` (entspricht dem bisherigen Manifest-Paket).

Application-ID, Flavor-IDs und das `.debug`-Suffix bleiben unverändert. Es werden keine targetSdk- oder Compile-SDK-Anhebungen vorgenommen.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, Namespace-Verarbeitung, Protobuf-Tasks, eigene Smali-/dex2jar-Tasks, APK-Erstellung, unveränderte DSK-Signatur und Artefakt-Upload. AGP-8- oder Gradle-8-Inkompatibilitäten werden erst nach einem konkreten CI-Fehler gezielt korrigiert.

Quellen:
- [AGP 8.0 Release Notes](https://developer.android.com/build/releases/agp-8-0-0-release-notes)
- [AGP-/Gradle-Kompatibilität](https://developer.android.com/build/releases/about-agp)
- [Gradle 8.0.2 Release Notes](https://docs.gradle.org/8.0.2/release-notes.html)
- [Gradle Release Checksums](https://gradle.org/release-checksums/)



## 29. Build 36: Protobuf-Plugin mit Gradle 8 inkompatibel – gezieltes Update (02.12.2026)

Build 36 verwendete erstmals den wiederhergestellten vollständigen Quellbaum mit AGP 8.0.2, Gradle 8.0.2 und JDK 17. Die Einrichtung der Toolchain und des DSK-Schlüssels war erfolgreich. Der Build brach anschließend bereits bei der Konfiguration des Root-Projekts ab.

**Konkrete Ursache:** Das bisher verwendete Protobuf-Gradle-Plugin 0.8.18 greift beim Verknüpfen der generierten Protobuf-Quellen auf die Property `source` eines `DefaultSourceDirectorySet` zu. Diese Property ist in der verwendeten Gradle-8-Umgebung nicht mehr verfügbar. Der Fehler tritt in `ProtobufPlugin.linkGenerateProtoTasksToSourceCompile` auf, bevor die eigentliche App-Kompilierung beginnt.

**Gezielte Korrektur:** Das Protobuf-Gradle-Plugin wird von 0.8.18 auf 0.9.4 aktualisiert. Diese Plugin-Version enthält neuere Gradle-Integrationen und ist für die nächste Prüfung mit Gradle 8 vorgesehen. Protobuf-Compiler 3.0.0-alpha-3, Nano-Protobuf-Abhängigkeit, Proto-Dateien, Source-Set-Konfiguration und generierter Anwendungscode bleiben unverändert.

Build 36 erreichte weder APK-Erstellung noch DSK-Signaturprüfung oder Artefakt-Upload. Der nächste CI-Lauf prüft ausschließlich, ob das Plugin-Update die Konfigurationsinkompatibilität behebt und die bestehenden Protobuf-Tasks weiterhin korrekt arbeiten.

Quelle:
- [Protobuf-Gradle-Plugin 0.9.4](https://github.com/google/protobuf-gradle-plugin/releases/tag/v0.9.4)



## 30. Build 37: fehlende explizite Task-Abhängigkeiten unter Gradle 8 (02.12.2026)

Build 37 hat die Projektkonfiguration und die Protobuf-Task-Erzeugung nach dem Plugin-Update auf 0.9.4 erfolgreich durchlaufen. Der Fehler trat erst bei der Ausführung von `:extractIncludeShadeCustomUIDebugProto` auf.

**Konkrete Ursache:** Der Task liest JAR-Dateien aus `build/shadelibs`, die von den dynamisch erzeugten eigenen Tasks `dex_to_jar_*` erstellt werden. Diese Produzenten waren bisher nur indirekt über eine `fileTree` als Dateien sichtbar. Gradle 8 akzeptiert diese implizite Beziehung nicht mehr und meldet fehlende Task-Abhängigkeiten. Betroffen waren drei JAR-Ausgaben der Shade-Smali-/DEX-Verarbeitung.

**Gezielte Korrektur:** In `shade/smali.gradle` wird für den Protobuf-Extract-Task `extractIncludeShadeCustomUIDebugProto` eine explizite Abhängigkeit zu allen Tasks mit dem Präfix `dex_to_jar_` deklariert. Die Task-Aktionen, Smali-Dateien, DEX-/JAR-Ausgaben und App-Inhalte bleiben unverändert. Die Abhängigkeiten werden über Gradles Task-Collection konfiguriert, damit auch dynamisch registrierte Tasks berücksichtigt werden.

Build 37 erreichte die Ressourcenverarbeitung, aber weder APK-Erstellung noch DSK-Signaturprüfung oder Artefakt-Upload. Der nächste Build prüft diese Abhängigkeitskorrektur.




## 31. Build 38: BuildConfig- und AIDL-Generierung unter AGP 8 explizit aktivieren (02.12.2026)

Build 38 hat die Gradle-Konfiguration, Protobuf-Verarbeitung, Smali-/DEX-Erzeugung und Ressourcenverarbeitung erfolgreich durchlaufen. Der Fehler trat erst bei `:compileShadeCustomUIDebugJavaWithJavac` auf.

**Konkrete Ursache:** AGP 8 aktiviert die Build-Funktionen `BuildConfig` und AIDL nicht mehr automatisch. Shade verwendet jedoch weiterhin `com.android.launcher3.BuildConfig` an mehreren Stellen und benötigt die aus `shade/aidl` generierten Schnittstellen `IBridge` und `IBridgeCallback`. Deshalb entstanden 24 Folgefehler durch fehlende generierte Klassen. Die vorhandenen Java- und AIDL-Quellen sind nicht der Auslöser.

**Gezielte Korrektur:** Im Root-`build.gradle` werden innerhalb von `android` die beiden benötigten Funktionen explizit aktiviert:

- `buildFeatures { buildConfig true }`
- `buildFeatures { aidl true }`

Keine AIDL-Datei, Java-Klasse, Paket-ID, Manifest-Einstellung oder Anwendungscode wird geändert. Die Aktivierung stellt die bisherige Build-Generierung für den bestehenden Shade-Code wieder her.

Build 38 erreichte die Java-Kompilierung, aber weder APK-Erstellung noch DSK-Signaturprüfung oder Artefakt-Upload. Der nächste CI-Lauf prüft, ob beide generierten Klassenfamilien wieder verfügbar sind und der Build anschließend weiterkommt.

Quelle:
- [Android Gradle Plugin 8.0 – Build Features und Migrationshinweise](https://developer.android.com/build/releases/agp-8-0-0-release-notes)


## 32. Build 39 erfolgreich und nächste Toolchain-Stufe: AGP 8.1.4 (02.12.2026)

### 32.1 Build 39 bestätigt

Build 39 wurde auf Commit `16b40294e3084f6735ef7597064ccabb288b4960` vollständig erfolgreich abgeschlossen:

- Gradle 8.0.2 und AGP 8.0.2 konfigurierten das Projekt.
- Java-Kompilierung einschließlich der benötigten BuildConfig- und AIDL-Generierung war erfolgreich.
- Die DSK-signierte APK wurde erstellt.
- Die DSK-Zertifikatsprüfung war erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen.

### 32.2 Isolierter nächster Schritt

Für Build 40 wird ausschließlich die nächste AGP-Unterversion vorbereitet:

- Android Gradle Plugin: 8.0.2 → 8.1.4
- Gradle bleibt 8.0.2.
- JDK bleibt 17.
- Build Tools: 30.0.3 → 33.0.1 (AGP-8.1-Standardversion).
- Compile SDK bleibt android-30.
- Protobuf-Gradle-Plugin 0.9.4, Protobuf-Compiler, Nano-Abhängigkeit, Build-Features, Source-Sets, minSdk, targetSdk und Anwendungscode bleiben unverändert.

AGP 8.1 benötigt mindestens Gradle 8.0 und verwendet Build Tools 33.0.1 als Standard. Die offizielle Kompatibilitätsdokumentation bestätigt diese Kombination. Build Tools 33.0.1 werden auch für die Signaturprüfung in CI verwendet; der Workflow installiert und nutzt daher dieselbe Version.

**Prüfpunkte:** Gradle-Konfiguration, Protobuf- und Smali-/DEX-Tasks, Java-Kompilierung, APK-Erstellung, unveränderte DSK-Zertifikatsprüfung und Artefakt-Upload. Es werden keine Laufzeit- oder Funktionsänderungen vorgenommen.

Quellen:
- [Android Gradle Plugin 8.1 – Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-1-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [Android SDK Build Tools 33.0.1](https://developer.android.com/tools/releases/build-tools)


## 33. Build 40 erfolgreich und nächste Toolchain-Stufe: AGP 8.2.2 / Gradle 8.2.1 (02.12.2026)

### 33.1 Build 40 bestätigt

Build 40 wurde auf Commit `a8f7e85af0fd96b9db262f7cac8e6f667b00fdd4` vollständig erfolgreich abgeschlossen:

- AGP 8.1.4 und Gradle 8.0.2 konfigurierten und bauten das Projekt.
- Die DSK-signierte APK wurde erstellt.
- Die DSK-Zertifikatsprüfung war erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen.

### 33.2 Nächster isolierter Toolchain-Schritt

Für Build 41 werden die zueinander passenden Versionen aktualisiert:

- Android Gradle Plugin: 8.1.4 → 8.2.2
- Gradle: 8.0.2 → 8.2.1 (offiziell veröffentlichte Patchversion)
- JDK bleibt 17.
- Build Tools: 33.0.1 → 34.0.0.
- Compile SDK bleibt android-30.
- Protobuf-Gradle-Plugin 0.9.4, Protobuf-Compiler, Nano-Abhängigkeit, Build-Features, Source-Sets, minSdk, targetSdk und Anwendungscode bleiben unverändert.

**Begründung:** AGP 8.2 benötigt mindestens Gradle 8.2, JDK 17 und Build Tools 34.0.0. Daher wird Gradle 8.2.1 statt der bisherigen 8.0.2 verwendet. Die offizielle Gradle-Prüfsumme für die Binärdistribution 8.2.1 lautet:

`03ec176d388f2aa99defcadc3ac6adf8dd2bce5145a129659537c0874dea5ad1`.

Der Workflow installiert Build Tools 34.0.0 und verwendet daraus auch `apksigner` zur DSK-Signaturprüfung. Compile-SDK, Anwendungscode und Laufzeitverhalten bleiben unangetastet.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, Protobuf- und Smali-/DEX-Tasks, Java-Kompilierung, APK-Erstellung, unveränderte DSK-Zertifikatsprüfung und Artefakt-Upload. Weitere Anpassungen erfolgen ausschließlich bei einem konkret nachgewiesenen Fehler.

Quellen:
- [AGP 8.2 Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-2-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [Gradle 8.2.1 – offizielle Release-Prüfsumme](https://gradle.org/release-checksums/)
- [Android SDK Build Tools](https://developer.android.com/tools/releases/build-tools)


## 34. Build 41 erfolgreich und nächste Toolchain-Stufe: AGP 8.3.2 / Gradle 8.4 (02.12.2026)

### 34.1 Build 41 bestätigt

Build 41 wurde auf Commit `706391828452f6c8b9d871f43f3b15f2cf0835a6` vollständig erfolgreich abgeschlossen:

- AGP 8.2.2 und Gradle 8.2.1 bauten das Projekt.
- APK-Erstellung und DSK-Zertifikatsprüfung waren erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen (3.116.721 Bytes).

### 34.2 Nächster isolierter Toolchain-Schritt

Für Build 42 wird die nächste kompatible Stufe vorbereitet:

- Android Gradle Plugin: 8.2.2 → 8.3.2
- Gradle: 8.2.1 → 8.4
- JDK bleibt 17.
- Build Tools bleiben 34.0.0.
- Compile SDK bleibt android-30.
- Protobuf-Gradle-Plugin 0.9.4, Protobuf-Compiler, Nano-Abhängigkeit, Build-Features, Source-Sets, minSdk, targetSdk und Anwendungscode bleiben unverändert.

**Kompatibilität:** AGP 8.3 benötigt mindestens Gradle 8.4; die offiziellen Release Notes nennen außerdem JDK 17 und Build Tools 34.0.0. AGP 8.3 unterstützt maximal API-Level 34, sodass das bestehende Compile-SDK 30 innerhalb des unterstützten Bereichs liegt. Für den Build wird die veröffentlichte Patchversion AGP 8.3.2 verwendet.

Die offizielle SHA-256-Prüfsumme der Gradle-8.4-Binärdistribution lautet:

`3e1af3ae886920c3ac87f7a91f816c0c7c436f276a6eefdb3da152100fef72ae`.

Der Workflow prüft die heruntergeladene Gradle-Distribution vor der Ausführung. Build Tools 34.0.0 bleiben auch für `apksigner` aktiv. Es erfolgen keine Änderungen an Anwendungscode oder Laufzeitverhalten.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, Protobuf- und Smali-/DEX-Tasks, Java-Kompilierung, APK-Erstellung, unveränderte DSK-Zertifikatsprüfung und Artefakt-Upload.

Quellen:
- [AGP 8.3 Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-3-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [Gradle Release Checksums](https://gradle.org/release-checksums/)


## 35. Build 42 erfolgreich und nächste Toolchain-Stufe: AGP 8.4.2 / Gradle 8.6 (02.12.2026)

### 35.1 Build 42 bestätigt

Build 42 wurde auf Commit `4864d5f2652b354f9beb353e9549e426e7239afb` vollständig erfolgreich abgeschlossen:

- AGP 8.3.2 und Gradle 8.4 bauten das Projekt.
- Java-Kompilierung und APK-Erstellung waren erfolgreich.
- Die DSK-Zertifikatsprüfung war erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen (3.117.146 Bytes).

### 35.2 Nächster isolierter Toolchain-Schritt

Für Build 43 werden die zueinander passenden Versionen aktualisiert:

- Android Gradle Plugin: 8.3.2 → 8.4.2
- Gradle: 8.4 → 8.6
- JDK bleibt 17.
- Build Tools bleiben 34.0.0.
- Compile SDK bleibt android-30.
- Protobuf-Gradle-Plugin 0.9.4, Protobuf-Compiler, Nano-Abhängigkeit, Build-Features, Source-Sets, minSdk, targetSdk und Anwendungscode bleiben unverändert.

**Kompatibilität:** AGP 8.4 benötigt mindestens Gradle 8.6, JDK 17 und Build Tools 34.0.0. Die offizielle AGP-Kompatibilitätstabelle bestätigt Gradle 8.6 als Mindestversion. Die Release Notes nennen API 34 als maximales unterstütztes API-Level; das vorhandene Compile-SDK 30 bleibt daher innerhalb dieses Bereichs.

Die offizielle SHA-256-Prüfsumme der Gradle-8.6-Binärdistribution lautet:

`9631d53cf3e74bfa726893aee1f8994fee4e060c401335946dba2156f440f24c`.

Der Workflow prüft die heruntergeladene Gradle-Distribution vor der Ausführung. Build Tools 34.0.0 bleiben auch für `apksigner` aktiv. Anwendungscode und Laufzeitverhalten werden nicht verändert.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, Protobuf- und Smali-/DEX-Tasks, Java-Kompilierung, APK-Erstellung, unveränderte DSK-Zertifikatsprüfung und Artefakt-Upload.

Quellen:
- [AGP 8.4 Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-4-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [Gradle 8.6 – offizielle Release-Prüfsumme](https://gradle.org/release-checksums/)


## 36. Build 43 erfolgreich und nächste Toolchain-Stufe: AGP 8.5.2 / Gradle 8.7 (02.12.2026)

### 36.1 Build 43 bestätigt

Build 43 wurde auf Commit `57861cc5afc70c400dadcb83cbd7b5d416993227` vollständig erfolgreich abgeschlossen:

- AGP 8.4.2 und Gradle 8.6 bauten das Projekt.
- Java-Kompilierung und APK-Erstellung waren erfolgreich.
- Die DSK-Zertifikatsprüfung war erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen (3.118.538 Bytes).

Hinweis zur CI-Anzeige: Der Schrittname zeigte irrtümlich weiterhin „Install verified Gradle 8.4“. Das Skript setzte jedoch `VERSION=8.6`, lud Gradle 8.6 herunter und prüfte dessen SHA-256-Prüfsumme. Für Build 44 wird die Beschriftung korrigiert.

### 36.2 Nächster isolierter Toolchain-Schritt

Für Build 44 werden die zueinander passenden Versionen aktualisiert:

- Android Gradle Plugin: 8.4.2 → 8.5.2
- Gradle: 8.6 → 8.7
- JDK bleibt 17.
- Build Tools bleiben 34.0.0.
- Compile SDK bleibt android-30.
- Protobuf-Gradle-Plugin 0.9.4, Protobuf-Compiler, Nano-Abhängigkeit, Build-Features, Source-Sets, minSdk, targetSdk und Anwendungscode bleiben unverändert.

**Kompatibilität:** AGP 8.5 benötigt mindestens Gradle 8.7, JDK 17 und Build Tools 34.0.0. Die offizielle AGP-Kompatibilitätstabelle bestätigt Gradle 8.7 als Mindestversion. AGP 8.5 unterstützt maximal API-Level 34; das bestehende Compile-SDK 30 bleibt innerhalb dieses Bereichs.

Die offizielle SHA-256-Prüfsumme der Gradle-8.7-Binärdistribution lautet:

`544c35d6bd849ae8a5ed0bcea39ba677dc40f49df7d1835561582da2009b961d`.

Der Workflow prüft die heruntergeladene Gradle-Distribution vor der Ausführung. Build Tools 34.0.0 bleiben auch für `apksigner` aktiv. Anwendungscode und Laufzeitverhalten werden nicht verändert.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, Protobuf- und Smali-/DEX-Tasks, Java-Kompilierung, APK-Erstellung, unveränderte DSK-Zertifikatsprüfung und Artefakt-Upload.

Quellen:
- [AGP 8.5 Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-5-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [Gradle 8.7 – offizielle Release-Prüfsumme](https://gradle.org/release-checksums/)


## 37. Build 44 erfolgreich und nächste Toolchain-Stufe: AGP 8.6.1 (02.12.2026)

### 37.1 Build 44 bestätigt

Build 44 wurde auf Commit `416fdb93bd27b793ea7d2ce99863adb71e3d05bf` vollständig erfolgreich abgeschlossen:

- AGP 8.5.2 und Gradle 8.7 bauten das Projekt.
- Java-Kompilierung und APK-Erstellung waren erfolgreich.
- Die DSK-Zertifikatsprüfung war erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen (3.118.840 Bytes).

### 37.2 Nächster isolierter Toolchain-Schritt

Für Build 45 wird ausschließlich das Android Gradle Plugin aktualisiert:

- Android Gradle Plugin: 8.5.2 → 8.6.1
- Gradle bleibt 8.7.
- JDK bleibt 17.
- Build Tools bleiben 34.0.0.
- Compile SDK bleibt android-30.
- Protobuf-Gradle-Plugin 0.9.4, Protobuf-Compiler, Nano-Abhängigkeit, Build-Features, Source-Sets, minSdk, targetSdk und Anwendungscode bleiben unverändert.

**Kompatibilität:** AGP 8.6 benötigt mindestens Gradle 8.7, JDK 17 und Build Tools 34.0.0. AGP 8.6 unterstützt maximal API-Level 35. Die vorhandene Kombination mit Gradle 8.7 und Build Tools 34.0.0 ist daher passend; das bisherige Compile-SDK 30 liegt innerhalb des unterstützten Bereichs. Verwendet wird die Patchversion AGP 8.6.1.

Es erfolgen keine Änderungen an Anwendungscode oder Laufzeitverhalten.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, Protobuf- und Smali-/DEX-Tasks, Java-Kompilierung, APK-Erstellung, unveränderte DSK-Zertifikatsprüfung und Artefakt-Upload.

Quellen:
- [AGP 8.6 Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-6-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)


## 38. Build 45 erfolgreich und nächste Toolchain-Stufe: AGP 8.7.3 / Gradle 8.9 (02.12.2026)

### 38.1 Build 45 bestätigt

Build 45 wurde auf Commit `b737c22ac4b25bc2873dda857585b5ad9d15fff0` vollständig erfolgreich abgeschlossen:

- AGP 8.6.1 und Gradle 8.7 bauten das Projekt.
- Java-Kompilierung und APK-Erstellung waren erfolgreich.
- Die DSK-Zertifikatsprüfung war erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen (3.117.743 Bytes).
- [GitHub Actions – Build 45](https://github.com/Chialya/Shade/actions/runs/46883521318)

### 38.2 Nächster isolierter Toolchain-Schritt

Für Build 46 werden ausschließlich Android Gradle Plugin und Gradle auf die nächste kompatible Stufe angehoben:

- Android Gradle Plugin: 8.6.1 → 8.7.3
- Gradle: 8.7 → 8.9
- JDK bleibt 17.
- Build Tools bleiben 34.0.0.
- Compile SDK bleibt android-30.
- Protobuf-Gradle-Plugin 0.9.4, Protobuf-Compiler, Nano-Abhängigkeit, Build-Features, Source-Sets, minSdk, targetSdk und Anwendungscode bleiben unverändert.

**Kompatibilität:** AGP 8.7 benötigt mindestens Gradle 8.9, JDK 17 und Build Tools 34.0.0. AGP 8.7 unterstützt maximal API-Level 35; das bestehende Compile-SDK 30 liegt innerhalb dieses Bereichs. Verwendet wird die verfügbare Patchversion AGP 8.7.3.

Die offizielle SHA-256-Prüfsumme der Gradle-8.9-Binärdistribution lautet:

`d725d707bfabd4dfdc958c624003b3c80accc03f7037b5122c4b1d0ef15cecab`.

Der Workflow prüft die heruntergeladene Gradle-Distribution vor der Ausführung. Build Tools 34.0.0 bleiben auch für `apksigner` aktiv. Anwendungscode und Laufzeitverhalten werden nicht verändert.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, Protobuf- und Smali-/DEX-Tasks, Java-Kompilierung, APK-Erstellung, unveränderte DSK-Zertifikatsprüfung und Artefakt-Upload.

Quellen:
- [AGP 8.7 Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-7-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [Gradle 8.9 – offizielle Release-Prüfsumme](https://gradle.org/release-checksums/)


## 39. Build 46 erfolgreich und nächste Toolchain-Stufe: AGP 8.8.2 / Gradle 8.10.2 (02.12.2026)

### 39.1 Build 46 bestätigt

Build 46 wurde auf Commit `3298749312fb58b691c0010feafc3fd6079bc5ae` vollständig erfolgreich abgeschlossen:

- AGP 8.7.3 und Gradle 8.9 bauten das Projekt.
- Java-Kompilierung und APK-Erstellung waren erfolgreich.
- Die DSK-Zertifikatsprüfung war erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen (3.117.868 Bytes).
- [GitHub Actions – Build 46](https://github.com/Chialya/Shade/actions/runs/46884254971)

### 39.2 Nächster isolierter Toolchain-Schritt

Für Build 47 werden Android Gradle Plugin, Gradle und Build Tools auf die nächste kompatible Stufe angehoben:

- Android Gradle Plugin: 8.7.3 → 8.8.2
- Gradle: 8.9 → 8.10.2
- Build Tools: 34.0.0 → 35.0.0
- JDK bleibt 17.
- Compile SDK bleibt android-30.
- Protobuf-Gradle-Plugin 0.9.4, Protobuf-Compiler, Nano-Abhängigkeit, Build-Features, Source-Sets, minSdk, targetSdk und Anwendungscode bleiben unverändert.

**Kompatibilität:** AGP 8.8 benötigt mindestens Gradle 8.10.2, JDK 17 und Build Tools 35.0.0. AGP 8.8 unterstützt maximal API-Level 35; das bestehende Compile-SDK 30 liegt innerhalb dieses Bereichs. Verwendet wird die Patchversion AGP 8.8.2.

Die offizielle SHA-256-Prüfsumme der Gradle-8.10.2-Binärdistribution lautet:

`31c55713e40233a8303827ceb42ca48a47267a0ad4bab9177123121e71524c26`.

Der Workflow prüft die heruntergeladene Gradle-Distribution vor der Ausführung. Auch der Pfad für `apksigner` wird auf Build Tools 35.0.0 angepasst. Anwendungscode und Laufzeitverhalten werden nicht verändert.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, SDK- und Build-Tools-Installation, Protobuf- und Smali-/DEX-Tasks, Java-Kompilierung, APK-Erstellung, unveränderte DSK-Zertifikatsprüfung und Artefakt-Upload.

Quellen:
- [AGP 8.8 Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-8-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [Gradle 8.10.2 – offizielle Release-Prüfsumme](https://gradle.org/release-checksums/)


## 40. Build 47 erfolgreich und nächste Toolchain-Stufe: AGP 8.9.2 / Gradle 8.11.1 (02.12.2026)

### 40.1 Build 47 bestätigt

Build 47 wurde auf Commit `8192574578d09bf251a62a3c1c63d95e1e06588a` vollständig erfolgreich abgeschlossen:

- AGP 8.8.2 und Gradle 8.10.2 bauten das Projekt.
- SDK-/Build-Tools-Installation und Java-Kompilierung waren erfolgreich.
- Die APK-Erstellung und DSK-Zertifikatsprüfung waren erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen (3.117.729 Bytes).
- [GitHub Actions – Build 47](https://github.com/Chialya/Shade/actions/runs/46885362550)

### 40.2 Nächster isolierter Toolchain-Schritt

Für Build 48 werden ausschließlich Android Gradle Plugin und Gradle auf die nächste kompatible Stufe angehoben:

- Android Gradle Plugin: 8.8.2 → 8.9.2
- Gradle: 8.10.2 → 8.11.1
- Build Tools bleiben 35.0.0.
- JDK bleibt 17.
- Compile SDK bleibt android-30.
- Protobuf-Gradle-Plugin 0.9.4, Protobuf-Compiler, Nano-Abhängigkeit, Build-Features, Source-Sets, minSdk, targetSdk und Anwendungscode bleiben unverändert.

**Kompatibilität:** AGP 8.9 benötigt mindestens Gradle 8.11.1, Build Tools 35.0.0 und JDK 17. AGP 8.9 unterstützt maximal API-Level 35; das bestehende Compile-SDK 30 liegt innerhalb dieses Bereichs. Verwendet wird AGP 8.9.2, dessen Fehlerkorrekturen in den offiziellen Release Notes aufgeführt sind.

Die offizielle SHA-256-Prüfsumme der Gradle-8.11.1-Binärdistribution lautet:

`f397b287023acdba1e9f6fc5ea72d22dd63669d59ed4a289a29b1a76eee151c6`.

Der Workflow prüft die heruntergeladene Gradle-Distribution vor der Ausführung. Build Tools 35.0.0 bleiben auch für `apksigner` aktiv. Anwendungscode und Laufzeitverhalten werden nicht verändert.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, SDK- und Build-Tools-Installation, Protobuf- und Smali-/DEX-Tasks, Java-Kompilierung, APK-Erstellung, unveränderte DSK-Zertifikatsprüfung und Artefakt-Upload.

Quellen:
- [AGP 8.9 Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-9-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [Gradle 8.11.1 – offizielle Release-Prüfsumme](https://gradle.org/release-checksums/)


## 41. Build 48 erfolgreich und nächste Toolchain-Stufe: AGP 8.10.2 (02.12.2026)

### 41.1 Build 48 bestätigt

Build 48 wurde auf Commit `41e2082b9986d6d13d8e40774a151da0809cd9a8` vollständig erfolgreich abgeschlossen:

- AGP 8.9.2 und Gradle 8.11.1 bauten das Projekt.
- SDK-/Build-Tools-Installation und Java-Kompilierung waren erfolgreich.
- APK-Erstellung und DSK-Zertifikatsprüfung waren erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen (3.118.883 Bytes).
- [GitHub Actions – Build 48](https://github.com/Chialya/Shade/actions/runs/46886142725)

### 41.2 Nächster isolierter Toolchain-Schritt

Für Build 49 wird ausschließlich Android Gradle Plugin aktualisiert:

- Android Gradle Plugin: 8.9.2 → 8.10.2
- Gradle bleibt 8.11.1.
- Build Tools bleiben 35.0.0.
- JDK bleibt 17.
- Compile SDK bleibt android-30.
- Protobuf-Gradle-Plugin 0.9.4, Protobuf-Compiler, Nano-Abhängigkeit, Build-Features, Source-Sets, minSdk, targetSdk und Anwendungscode bleiben unverändert.

**Kompatibilität:** AGP 8.10 benötigt mindestens Gradle 8.11.1, Build Tools 35.0.0 und JDK 17. AGP 8.10 unterstützt maximal API-Level 36. Das bestehende Compile-SDK 30 liegt innerhalb dieses Bereichs. Verwendet wird die Patchversion AGP 8.10.2.

Die Gradle-8.11.1-Binärdistribution wird weiterhin mit der offiziellen SHA-256-Prüfsumme `f397b287023acdba1e9f6fc5ea72d22dd63669d59ed4a289a29b1a76eee151c6` geprüft. Es erfolgen keine Änderungen an Anwendungscode oder Laufzeitverhalten.

**Prüfpunkte:** Gradle-/AGP-Konfiguration, SDK- und Build-Tools-Installation, Protobuf- und Smali-/DEX-Tasks, Java-Kompilierung, APK-Erstellung, unveränderte DSK-Zertifikatsprüfung und Artefakt-Upload.

Quellen:
- [AGP 8.10 Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-10-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [Gradle 8.11.1 – offizielle Release-Prüfsumme](https://gradle.org/release-checksums/)

## 42. Korrektur der AGP-Patchversion nach Build 49

Build 49 wurde am 02.12.2026 bereits während der Gradle-Projektkonfiguration abgebrochen. Ursache war ausschließlich die nicht veröffentlichte Maven-Koordinate `com.android.tools.build:gradle:8.10.2`. Die SDK-Installation, Gradle-Installation und Vorbereitung des DSK-Schlüssels waren erfolgreich; der APK-Build und die Signaturprüfung wurden nicht ausgeführt.

Die offizielle Android-Gradle-Plugin-Releaseübersicht führt für die 8.10-Reihe **8.10.1** als veröffentlichte Patchversion; eine Version 8.10.2 ist dort nicht gelistet. Deshalb wird der fehlerhafte Versionswert korrigiert, ohne einen weiteren Toolchain-Sprung vorzunehmen:

- Android Gradle Plugin: 8.10.2 (nicht verfügbar) → **8.10.1**
- Gradle: 8.11.1 (unverändert; Mindestversion für AGP 8.10)
- Build Tools: 35.0.0 (unverändert)
- JDK: 17 (unverändert)
- Compile SDK: android-30 (unverändert)
- Keine Änderung am Anwendungscode oder an Abhängigkeiten.

Der nächste Build prüft damit die tatsächlich veröffentlichte AGP-Patchversion. Erst nach einem erfolgreichen APK-Build wird mit dem nächsten Toolchain-Schritt fortgefahren.

Quellen:
- [Android Gradle Plugin – offizielle Releaseübersicht](https://developer.android.com/reference/tools/gradle-api)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)

## 43. AGP 8.11.1 und Gradle 8.13

Build 50 war erfolgreich: AGP 8.10.1 wurde aufgelöst, die Shade-APK erstellt, die DSK-Signatur geprüft und das Artefakt hochgeladen (3.118.624 Bytes).

Der nächste isolierte Toolchain-Schritt aktualisiert auf die nächste AGP-Hauptversion innerhalb der 8.x-Reihe:

- Android Gradle Plugin: 8.10.1 → **8.11.1**
- Gradle: 8.11.1 → **8.13** (AGP 8.11 benötigt mindestens 8.13)
- Build Tools: 35.0.0 (unverändert)
- JDK: 17 (unverändert)
- Compile SDK: android-30 (unverändert)
- Protobuf-Plugin 0.9.4 und alle Anwendungskomponenten unverändert.

Die offizielle AGP-Kompatibilitätstabelle nennt Gradle 8.13 als Mindestversion für AGP 8.11. AGP 8.11 unterstützt maximal API-Level 36. Die offizielle SHA-256-Prüfsumme der Gradle-8.13-Binärdistribution lautet `20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78`.

Es wird weiterhin nur die Toolchain geändert. Der Build muss erneut die Protobuf-/Smali-/DEX-Schritte, APK-Erstellung, DSK-Zertifikatsprüfung und Artefakt-Upload bestehen.

Quellen:
- [AGP 8.11 Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-11-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [Gradle 8.13 offizielle SHA-256-Prüfsumme](https://gradle.org/release-checksums/)


## 44. Build 51 erfolgreich und nächste Toolchain-Stufe: AGP 8.12.3 (02.12.2026)

### 44.1 Build 51 bestätigt

Build 51 wurde auf Commit `38bce1a91523979a99993290769a5b25df0e26e3` vollständig erfolgreich abgeschlossen:

- AGP 8.11.1 und Gradle 8.13 bauten das Projekt.
- SDK-Installation und Java-Kompilierung waren erfolgreich.
- APK-Erstellung und DSK-Zertifikatsprüfung waren erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen (3.119.236 Bytes).
- [GitHub Actions – Build 51](https://github.com/Chialya/Shade/actions/runs/46888226559)

### 44.2 Nächster isolierter Toolchain-Schritt

Für Build 52 wird ausschließlich das Android Gradle Plugin aktualisiert:

- Android Gradle Plugin: 8.11.1 → **8.12.3**
- Gradle bleibt 8.13.
- Build Tools bleiben 35.0.0.
- JDK bleibt 17.
- Compile SDK bleibt android-30.
- Protobuf-Gradle-Plugin 0.9.4 und Anwendungscode bleiben unverändert.

**Kompatibilität:** AGP 8.12 benötigt mindestens Gradle 8.13, Build Tools 35.0.0 und JDK 17. AGP 8.12 unterstützt maximal API-Level 36. Die veröffentlichte Patchversion 8.12.3 wird verwendet. Das Compile-SDK 30 bleibt innerhalb des unterstützten Bereichs.

Es erfolgt keine Änderung am Anwendungscode oder Laufzeitverhalten. Der Build prüft erneut Protobuf-/Smali-/DEX-Schritte, APK-Erstellung, DSK-Zertifikatsprüfung und Artefakt-Upload.

Quellen:
- [AGP 8.12 Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-12-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [AGP API – veröffentlichte Patchversionen](https://developer.android.com/reference/tools/gradle-api)


## 45. Build 52 erfolgreich und nächste Toolchain-Stufe: AGP 8.13.2 (02.12.2026)

### 45.1 Build 52 bestätigt

Build 52 wurde auf Commit `5fcb9ee1c053d17f82fd3e8042c4f63a3279395a` vollständig erfolgreich abgeschlossen:

- AGP 8.12.3 und Gradle 8.13 bauten das Projekt.
- Der Job „DSK-signed Shade test APK“ war erfolgreich.
- APK-Erstellung und DSK-Zertifikatsprüfung waren erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde hochgeladen (3.119.257 Bytes).
- [GitHub Actions – Build 52](https://github.com/Chialya/Shade/actions/runs/46888922527)

### 45.2 Nächster isolierter Toolchain-Schritt

Für Build 53 wird ausschließlich das Android Gradle Plugin aktualisiert:

- Android Gradle Plugin: 8.12.3 → **8.13.2**
- Gradle bleibt 8.13.
- Build Tools bleiben 35.0.0.
- JDK bleibt 17.
- Compile SDK bleibt android-30.
- Protobuf-Gradle-Plugin 0.9.4 und Anwendungscode bleiben unverändert.

AGP 8.13 benötigt mindestens Gradle 8.13, Build Tools 35.0.0 und JDK 17. Es unterstützt maximal API-Level 36.1. Die veröffentlichte Patchversion 8.13.2 wird verwendet. Das Compile-SDK 30 bleibt unverändert.

Es erfolgt keine Änderung am Anwendungscode oder Laufzeitverhalten. Der Build prüft erneut Protobuf-/Smali-/DEX-Schritte, APK-Erstellung, DSK-Zertifikatsprüfung und Artefakt-Upload.

Quellen:
- [AGP 8.13 Release Notes und Kompatibilität](https://developer.android.com/build/releases/agp-8-13-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [AGP API – veröffentlichte Patchversionen](https://developer.android.com/reference/tools/gradle-api)


## 46. Build 53 erfolgreich und Umstieg auf AGP 9.1.1 / Gradle 9.3.1

### 46.1 Build 53 bestätigt

Build 53 wurde auf Commit `c7aac73f80330de9a37509b7dc860ab99d40307c` vollständig erfolgreich abgeschlossen:

- AGP 8.13.2 und Gradle 8.13 bauten das Projekt.
- Der Job „DSK-signed Shade test APK“ war erfolgreich.
- DSK-Zertifikatsprüfung und Artefakt-Upload waren erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde mit 3.119.347 Bytes hochgeladen.
- [GitHub Actions – Build 53](https://github.com/Chialya/Shade/actions/runs/46889532788)

### 46.2 Wechsel auf die API-37-fähige Toolchain

Build 54 prüft den Wechsel auf die für Android API 37.0 freigegebene Toolchain:

- Android Gradle Plugin: 8.13.2 → **9.1.1**
- Gradle: 8.13 → **9.3.1**
- Build Tools: 35.0.0 → **36.0.0**
- JDK: 17 (unverändert)
- Compile SDK: android-30 (unverändert)
- Protobuf-Gradle-Plugin 0.9.4 und Anwendungscode unverändert.

Die offizielle AGP-9.1.1-Kompatibilitätsangabe verlangt Gradle 9.3.1, Build Tools 36.0.0 und JDK 17 und unterstützt API 37.0.

### 46.3 Übergangsweise Beibehaltung der bisherigen Build-DSL

Die Bestandsanalyse zeigt, dass Shade noch die alte Variant-API `applicationVariants` und `variantFilter` verwendet. AGP 9 aktiviert standardmäßig eine neue DSL-/Variant-API. Um diesen Toolchain-Test von einer späteren gezielten Build-Logik-Migration zu trennen, werden vorübergehend `android.newDsl=false` und `android.builtInKotlin=false` gesetzt. Das erhält die bisherige DSL und verhindert, dass die Kotlin-Unterstützung als Nebenänderung aktiviert wird.

Diese Schalter sind ausdrücklich eine Übergangslösung für den AGP-9-Test. Die alte Variant-API wird später separat modernisiert; der Anwendungscode bleibt in Java.

### 46.4 Integritätsprüfung

Die Gradle-9.3.1-Binärdistribution wird vor dem Entpacken mit der offiziellen SHA-256-Prüfsumme `b266d5ff6b90eada6dc3b20cb090e3731302e553a27c5d3e4df1f0d76beaff06` geprüft. Die Signaturprüfung verwendet anschließend `apksigner` aus Build Tools 36.0.0.

Quellen:
- [AGP 9.1.1 – Kompatibilität und API 37](https://developer.android.com/build/releases/agp-9-1-0-release-notes)
- [AGP-/Gradle-Kompatibilitätstabelle](https://developer.android.com/build/releases/about-agp)
- [Gradle 9.3.1 – offizielle SHA-256-Prüfsumme](https://gradle.org/release-checksums/)
- [AGP 9.0 – Änderungen an DSL und Variant-API](https://developer.android.com/build/releases/agp-9-0-0-release-notes)


## 47. Build 54 fehlgeschlagen: JCenter-Aufruf mit Gradle 9 entfernt

Build 54 hat AGP 9.1.1 und Gradle 9.3.1 erfolgreich geladen und den Build gestartet. Die Konfiguration brach anschließend in `build.gradle` bei `jcenter()` ab:

`Could not find method jcenter() for arguments [] on repository container`

Gradle 9 enthält diesen alten Repository-Handler nicht mehr. JCenter ist zudem seit Jahren schreibgeschützt und wird für die derzeitigen Abhängigkeiten nicht mehr benötigt.

Korrektur für Build 55:
- Den einzelnen `jcenter()`-Eintrag aus dem `allprojects.repositories`-Block entfernen.
- Maven Central und Google Maven bleiben unverändert.
- AGP 9.1.1, Gradle 9.3.1, Build Tools 36.0.0, JDK 17 und Compile SDK android-30 bleiben unverändert.
- Keine Änderung am Anwendungscode oder an der Abhängigkeitsliste.

Der Fehler trat während der Projektkonfiguration auf; Java-/Smali-/DEX-Kompilierung und APK-Erstellung wurden noch nicht erreicht.

[GitHub Actions – fehlgeschlagener Build 54](https://github.com/Chialya/Shade/actions/runs/46890233454)


## 48. Build 55 fehlgeschlagen: JavaExec-Einstiegspunkt an Gradle 9 angepasst

Build 55 hat die Gradle-9.3.1- und AGP-9.1.1-Konfiguration erreicht. Anschließend brach die Auswertung von `shade/smali.gradle` ab:

`Could not set unknown property 'main' for task ... of type org.gradle.api.tasks.JavaExec`

Die benutzerdefinierten `dex_to_jar_*`-Tasks verwenden die alte `JavaExec.main`-Eigenschaft. In der aktuellen Gradle-API wird der Einstiegspunkt über `mainClass` festgelegt.

Korrektur für Build 56:
- `main = "com.googlecode.dex2jar.tools.Dex2jarCmd"` wird durch `mainClass.set("com.googlecode.dex2jar.tools.Dex2jarCmd")` ersetzt.
- Task-Abhängigkeiten, Classpath, Argumente sowie Ein- und Ausgabedateien bleiben unverändert.
- AGP 9.1.1, Gradle 9.3.1, Build Tools 36.0.0, JDK 17 und Compile SDK android-30 bleiben unverändert.
- Keine Änderung am Anwendungscode.

Der Fehler trat beim Konfigurieren der Smali-/DEX-Build-Tasks auf; die Java-Kompilierung und APK-Erstellung wurden nicht erreicht.

[GitHub Actions – fehlgeschlagener Build 55](https://github.com/Chialya/Shade/actions/runs/46891556810)


## 49. Build 56 fehlgeschlagen: AGP 9 erzwingt eindeutige AndroidX-Namespaces

Build 56 hat die Java-/Gradle-Konfiguration und die Ressourcenverarbeitung durchlaufen. Der Manifest-Merger brach bei zwei alten AndroidX-Artefakten ab:

- `androidx.vectordrawable:vectordrawable-animated:1.0.0-beta01`
- `androidx.vectordrawable:vectordrawable:1.0.0-beta01`

Beide deklarieren denselben Namespace `androidx.vectordrawable`. Zusätzlich meldet AGP 9, dass die `package`-Attribute in `AndroidManifest-common.xml` und `AndroidManifest.xml` nicht mehr zur Namespace-Festlegung verwendet werden dürfen. Der Namespace `com.android.launcher3` ist bereits korrekt im Root-`build.gradle` festgelegt.

Korrektur für Build 57:
- AndroidX-Abhängigkeitsbasis von `1.0.0-beta01` auf die stabile Version `1.1.0` anheben. Diese Versionen der VectorDrawable-Artefakte besitzen getrennte Namespaces; die alte Doppelbelegung wird damit beseitigt.
- Die redundanten `package="com.android.launcher3"`-Attribute aus den beiden Root-Manifesten entfernen; der Gradle-Namespace bleibt unverändert.
- Keine Änderung an Application-ID, minSdk, targetSdk oder Laufzeitfunktionen.
- AGP 9.1.1, Gradle 9.3.1, Build Tools 36.0.0, JDK 17 und Compile SDK android-30 bleiben unverändert.

Der Build erreichte bereits Ressourcenverarbeitung und Manifest-Merging. Java-Kompilierung und APK-Erstellung sind noch nicht vollständig bestätigt.

[GitHub Actions – fehlgeschlagener Build 56](https://github.com/Chialya/Shade/actions/runs/46892453687)

Quellen:
- [AndroidX-Versionen und Release-Stände](https://developer.android.com/jetpack/androidx/versions)
- [VectorDrawable 1.1.0 – korrigierte Artefakte](https://developer.android.com/jetpack/androidx/releases/vectordrawable)


## 50. Build 57 fehlgeschlagen: Dynamicanimation benötigt ein neueres Compile SDK

Build 57 hat die vorherigen Probleme mit AndroidX-Namespaces und Manifesten passiert. Die AAR-Metadatenprüfung stoppte anschließend, weil `androidx.dynamicanimation:dynamicanimation:1.1.0` mindestens Compile SDK 34 verlangt, während das Projekt noch `android-30` verwendet.

Korrektur für Build 58:
- Die Dynamicanimation-Abhängigkeit wird separat auf die stabile ältere Version `1.0.0` festgelegt.
- Die übrigen AndroidX-Abhängigkeiten bleiben auf `1.1.0`, damit die korrigierten VectorDrawable-Namespaces erhalten bleiben.
- Compile SDK bleibt vorerst `android-30`; targetSdk 33 und minSdk 24 bleiben unverändert.
- Keine Änderung am Anwendungscode oder an der Laufzeitlogik.

Damit wird die AndroidX-Fehlerkorrektur beibehalten, ohne das Compile SDK bereits anzuheben. Build 58 prüft, ob die übrigen Abhängigkeiten mit dieser Kombination weiterhin kompatibel sind.

[GitHub Actions – fehlgeschlagener Build 57](https://github.com/Chialya/Shade/actions/runs/46893219234)


## 51. Build 58 erfolgreich und Umstellung auf Compile SDK 37

Build 58 wurde auf Commit `0740280854d3386b741678c4bf834ed9f6cc135e` erfolgreich abgeschlossen:

- AGP 9.1.1 und Gradle 9.3.1 bauten das Projekt.
- Die AndroidX-Abhängigkeiten mit VectorDrawable 1.1.0 und DynamicAnimation 1.0.0 wurden verarbeitet.
- APK-Erstellung und DSK-Zertifikatsprüfung waren erfolgreich.
- Das Artefakt `Shade-android17-compat-debug` wurde mit 3.141.712 Bytes hochgeladen.
- [GitHub Actions – Build 58](https://github.com/Chialya/Shade/actions/runs/46893869823)

### 51.1 Nächster isolierter Schritt: Android-17-SDK

Für Build 59 wird ausschließlich das Compile SDK auf Android 17 / API 37 angehoben:

- Compile SDK: `android-30` → `android-37`
- Android SDK Platform im CI-Workflow: API 30 → API 37
- AGP: 9.1.1 (unverändert; offiziell für API 37.0 freigegeben)
- Gradle: 9.3.1 (unverändert)
- Build Tools: 36.0.0 (unverändert; AGP-9.1.1-Standard)
- JDK: 17 (unverändert)
- minSdk: 24 und targetSdk: 33 (unverändert)
- Anwendungscode, Manifest-Verhalten und Laufzeitfunktionen bleiben unverändert.

Die Erhöhung betrifft zunächst nur die beim Kompilieren verfügbaren Android-APIs. Sie aktiviert **nicht** die Android-17-spezifischen Laufzeitverhaltensänderungen; dafür wäre eine separate targetSdk-Änderung erforderlich. Diese wird nicht vorgenommen.

Quellen:
- [Android 17 SDK einrichten – compileSdk 37](https://developer.android.com/about/versions/17/setup-sdk)
- [AGP 9.1.1 – Unterstützung von API 37.0 und Toolchain-Anforderungen](https://developer.android.com/build/releases/agp-9-1-0-release-notes)

## 52. Build 59 fehlgeschlagen: API-37-SDK-Paket heißt android-37.0

Build 59 brach im CI-Schritt zur SDK-Installation ab. Der Runner meldete:

`Failed to find package 'platforms;android-37'`

Die Android-17-Plattform wird im SDK-Repository tatsächlich unter dem Paketnamen `platforms;android-37.0` veröffentlicht. Die Installation legt sie im Verzeichnis `platforms/android-37.0` ab. Das Projekt verwendet weiterhin den von AGP erwarteten Compile-SDK-Wert 37 (`android-37`). Zwischen Paketverzeichnis und AGP-Verzeichnisnamen besteht damit eine Namensabweichung.

Korrektur für Build 60:
- SDK-Paket explizit als `platforms;android-37.0` installieren.
- Im CI-SDK-Verzeichnis einen symbolischen Link `platforms/android-37` → `android-37.0` anlegen, sofern dieser noch nicht existiert.
- Vor dem Gradle-Build prüfen, dass `platforms/android-37/android.jar` vorhanden ist.
- Build Tools 36.0.0 beibehalten; dies ist die von AGP 9.1.1 vorgegebene Standardversion.
- AGP 9.1.1, Gradle 9.3.1, JDK 17, minSdk 24 und targetSdk 33 unverändert lassen.

Der Fehler lag ausschließlich im SDK-Installationsschritt. Gradle-Konfiguration, Java-Kompilierung, APK-Erstellung und Signaturprüfung wurden noch nicht ausgeführt.

Quellen:
- [Android 17 SDK – offizieller Installationshinweis](https://developer.android.com/about/versions/17/setup-sdk)
- [AGP 9.1.1 – Unterstützung von API 37.0 und Build-Tools-Anforderungen](https://developer.android.com/build/releases/agp-9-1-0-release-notes)
- [SDK-Paket android-37.0 und Verzeichnisabweichung](https://github.com/flutter/flutter/issues/192478)
