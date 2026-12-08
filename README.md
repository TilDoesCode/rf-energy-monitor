# ⚡ GridWatch

**Sichtbarkeit und Steuerung für FE/RF-Stromnetze** – ein NeoForge-Mod für Minecraft **1.21.1**, gebaut für **All the Mods 10**.
*Visibility and control for FE/RF power grids – NeoForge 1.21.1, made for ATM10. Fully translated (English / Deutsch).*

![icon](icon.png)

## Blöcke & Items

| | Funktion |
|---|---|
| **Netz-Monitor** | An eine beliebige Energieleitung anschließen, Rechtsklick: Übersicht (Erzeuger, Verbraucher, Speicher, Erzeugung/Verbrauch in FE/t, Füllstand), interaktive Subnetz-Karte, Rangliste der Subnetze, Verlaufsgraphen (5 min / 1 h / 24 h) und eine Geräteliste mit Namen. |
| **Netzwerk-Partition** | Ersetzt ein Leitungsstück und trennt das Netz in ein Subnetz. Unbegrenzter, verlustfreier Durchsatz. Name, Priorität 0–4, Kartenfarbe, Ein/Aus, Richtung. **Redstone-Eingang**: ignorieren / Signal = AUS (Standard, z. B. Hebel als Not-Aus) / Signal = AN. |
| **Stromnetz-Controller** | Alle Monitor-Ansichten plus **Lastabwurf nach Priorität** (Schwellen je Stufe + Hysterese; ohne Speicher: Erzeugung vs. Verbrauch) und **Regeln pro Subnetz**: Ingame-Uhrzeit, Echtzeit, Speicherstand, Redstone am Controller, immer an/aus – plus **maximaler Verbrauch (FE/t) pro Subnetz**. |
| **Netz-Display** | Dünnes Wandpanel, beliebig zu Rechtecken kombinierbar (bis 16×16). 17 Anzeigemodi, die sich an Größe und Seitenverhältnis anpassen (siehe unten). Einstellung per Rechtsklick mit Live-Vorschau im echten Seitenverhältnis. |
| **Netz-Analysator** | Beim Anschauen eines FE-Blocks: Name, Rolle, Speicher, Ein-/Ausgang, *„Teil von: Mobfarm“*, Priorität und Status (z. B. *Am Limit*, *Lastabwurf*). |

### Netzplan (Karte)
Das Hauptnetz ist ein Chip in der Mitte (Netto-Leistung groß, Erzeugung/Verbrauch, Füllstand). Subnetze sind Karten links und rechts davon (Farbe, Name, Priorität, Status, Netto-FE/t, Balken für Limit bzw. Verbrauchsanteil, Geräteanzahl). Leiterbahnen verbinden alles; **Punkte zeigen den echten Energiefluss** (Richtung, Tempo und Dichte nach Durchsatz), abgeschaltete Subnetze haben eine gestrichelte rote Bahn. Verschachtelte Subnetze stehen in weiter außen liegenden Spalten oder – wenn der Platz knapp ist – eingerückt unter ihrem Elternnetz. Im Monitor: Hover zeigt Details, Klick öffnet ein Detailfeld mit Verlauf und „Fokussieren“, Mausrad zoomt, Ziehen verschiebt, Doppelklick/„Einpassen“ setzt zurück.

### Display-Modi
| Modus | ab Größe | Inhalt |
|---|---|---|
| Großer Wert | 1×1 | Eine große Zahl: Netto-Leistung (Standard), Erzeugung, Verbrauch, Speicher, Füllstand oder Fluss ins Subnetz, mit Trendpfeil |
| Wert + Verlauf | 2×1 | Derselbe Wert plus Verlauf mit Min/Max |
| Speicher-Tank | 1×1 | Füllstand als Tank (senkrecht/waagerecht je nach Form), „voll/leer in …“ |
| Bilanz | 2×1 | Erzeugung gegen Verbrauch mit Netto-Wert |
| Restlaufzeit | 1×1 | „2h 13m bis leer“ / „bis voll“ / „Stabil“ |
| Statustafel | 1×2 | Alle Subnetze mit Statuslampe und Netto-FE/t, mehrspaltig auf breiten Displays |
| Warnungen | 2×1 | Lastabwurf, Limits, niedriger Speicher, abgeschaltete Subnetze – sonst „Alles in Ordnung“ |
| Geräte | 2×1 | Anzahl Erzeuger, Verbraucher, Speicher, Leitungen |
| Top-Verbraucher | 2×2 | Die größten Verbraucher mit Balken |
| Dashboard (auto) | jede | Kacheln passend zur Größe (1×1 Wert … 5×3+ mit Karte) |
| Rotation | jede | Wechselt alle 5/10/20/30 s durch ausgewählte Modi |

Dazu die bisherigen Modi Übersicht, Leistungs-/Speichergraph, Subnetz-Karte, Rangliste und Einzelnes Subnetz. Die Kopfzeile verschwindet auf kleinen Displays automatisch (oder per Schalter an/aus).

### Analysator-Bedienung
- **Schleichen + Rechtsklick auf Monitor/Controller**: koppeln.
- **Rechtsklick in die Luft**: gekoppeltes Menü drahtlos öffnen (auch aus anderen Dimensionen, solange der Chunk geladen ist).
- **Schleichen + Rechtsklick auf ein Display**: Display zeigt das gekoppelte Netz.
- **Schleichen + Rechtsklick auf einen FE-Block**: Block-Details mit Generator-Kapazität und Funkkanal-Knopf. Alle Blöcke auf einem Kanal zählen als *ein* Netz – so werden Ender-/Flux-/Wireless-Strecken (Flux Plug ↔ Point, Ender Cells, Entangloporter, IE-Drähte …) abgebildet.
- **Schleichen + Rechtsklick in die Luft**: nächster Kanal (1–32).

## Übersicht: Gesamtnetz und Netz-Auswahl
Monitor und Controller öffnen mit **Gesamtnetz (alle)**: Erzeugung, Verbrauch, Speicher und Geräte aller Netze zusammen, dazu wie viel Energie **zwischen den Netzen übertragen** wird, wie viele Subnetze an/aus sind und ein Balken „Verbrauch nach Netz“. Oben rechts wählt ein **Dropdown** zwischen *Gesamtnetz*, *Hauptnetz* und jedem Subnetz (eingerückt nach Verschachtelung); die Auswahl gilt für Übersicht, Graphen und Geräte. Wand-Displays können ebenfalls das Gesamtnetz zeigen (Standard).

## Analysator: Röntgenblick (Schleichen halten)
Mit dem Analysator in der Hand und gedrückter **Schleichen-Taste** werden alle stromführenden Blöcke im Umkreis (Standard 24 Blöcke, Config `analyzer.xrayRadius`) durch Wände hindurch umrandet – mit ihren echten Umrissen.

- **Umrissfarbe = Netz** (Farbe der Partition; Hauptnetz orange, Blöcke ohne Monitor/Controller grau, Kopplungen weiß).
- **Füllung = Rolle**: grün Erzeuger, rot Verbraucher, blau Speicher; Kabel nur als dünner Umriss.
- Abgeschaltete Netze sind blass, überbrückte Partitionen rot; Sichtbares ist kräftiger als Verdecktes.
- Im Röntgenblick zielt der Analysator auf den nächsten markierten Block in Blickrichtung – auch hinter Wänden – und zeigt dafür das normale Analysator-Fenster. Eine Legende listet die sichtbaren Netze.

## Erzeugungskapazität von Generatoren
Es gibt keinen Standard (weder FE noch die Mekanism-API), über den Generatoren ihre Nennleistung melden – FE kennt nur Speicher und Abgabegrenzen. GridWatch ermittelt die Kapazität pro Generator deshalb aus drei Quellen, in dieser Reihenfolge:

1. **Eingetragen** – ein Wert, den du selbst setzt (gewinnt immer).
2. **Laut Mod** – Nennwerte, die Mods intern kennen: Mekanism Solar/Advanced Solar (Spitzenleistung), Heat (Maximum inkl. Lava-Bonus), Bio, Wind (für die aktuelle Höhe) sowie alle Powah-Generatoren (konfigurierte Leistung je Stufe). Wird defensiv gelesen; ändert ein Mod-Update etwas, fällt es still auf „gemessen“ zurück.
3. **Gemessen** – die höchste tatsächlich erzeugte Leistung (Abgabe + Pufferänderung, damit das schnelle Leeren eines vollen Puffers nicht als Leistung zählt). Funktioniert für jede Mod; ein Generator muss dafür einmal gelaufen sein.

Eingetragene und gemessene Werte werden in der Welt gespeichert und verfallen, wenn der Block abgebaut oder ersetzt wird. Die Übersicht zeigt die **Erzeuger-Auslastung** (Erzeugung ÷ Kapazität) und wie viele Werte aus welcher Quelle stammen; die Geräteliste hat eine Spalte **Kapazität** (✎ eingetragen · ⚙ laut Mod · ~ gemessen).

**Eintragen:** Analysator + **Schleichen + Rechtsklick** auf einen Generator (im Röntgenblick auch durch Wände) oder ein Klick auf den Generator in der Geräteliste öffnet die Block-Details mit Eingabefeld (`820`, `1,2k`, `5M`), *Automatisch* und *Messung zurücksetzen*. Das Funkkanal-Zuweisen ist in dieses Fenster gewandert.

**Geräteliste sortieren:** Klick auf eine Spaltenüberschrift sortiert, ein zweiter Klick dreht die Richtung um. Die Sortierung wird pro Spieler gespeichert (`config/gridwatch-client.toml`) und schon auf dem Server angewandt.

## Ø- und Spitzenverbrauch, Wiederanlauf-Plan
Für jedes Gerät misst GridWatch den **Ø** und das **Max** über die **letzten 24 Betriebsstunden** (Verbraucher: Verbrauch, Erzeuger: Erzeugung; Speicher und Kabel nicht). Gezählt wird nur, solange das Netz des Geräts **versorgt** ist – Zeiten, in denen es aus, abgeworfen oder ohne Einspeisung war oder der Speicher des Netzes leer war, verschieben das Fenster nicht. So verfälscht ein Ausfall die Werte nicht. Max enthält auch das Auffüllen der internen Puffer einer Maschine – genau das passiert beim Wiederanlauf. Die Werte werden in der Welt gespeichert; in den Block-Details lassen sie sich zurücksetzen (z. B. nach einem Maschinen-Upgrade).

Pro Netz: **Ø** = Summe der Geräte-Ø, **Spitze** = Summe der Geräte-Maxima (Bedarf, wenn alles gleichzeitig anläuft). Angezeigt in Übersicht (an den Kacheln Erzeugung/Verbrauch), Subnetz-Seite, Karten-Detailfeld, Geräteliste (Spalten *Jetzt*, *Ø*, *Max*, sortierbar), Analysator und Block-Details.

**Wiederanlauf-Plan** (Controller → Lastabwurf): für jede Stufe L der Bedarf, wenn die Stufen 0…L laufen (dunkel Ø, hell Spitze), gegen die Erzeugungskapazität dieser Netze (weiße Linie) – inklusive eigener Generatoren von Subnetzen, die erst mit ihrer Stufe dazukommen. Hover zeigt die Netze der Stufe und eine Einschätzung: *sicher gemeinsam zuschaltbar* (Spitze passt), *nacheinander zuschalten* (nur Ø passt) oder *reicht nicht*.

**Hinweis:** Gemessen wird, was tatsächlich ankommt. In einem unterversorgten Netz (Leitungen oder Generatoren schaffen weniger, als die Maschinen wollen) liegen Ø und Max entsprechend niedriger.

## Lastabwurf-Modi
- **Speicher** (bisher): Stufen werden unter einem Füllstand der Speicherblöcke abgeworfen (ohne Speicher: Erzeugung gegen Verbrauch).
- **Kapazität**: Stufe L läuft nur, solange der erwartete Bedarf der Stufen 0…L höchstens X % der Erzeugungskapazität dieser Netze beträgt (Standard: L1 100 %, L2 95 %, L3 90 %, L4 80 %; Stufe 0 nie). Laufende Netze zählen mit max(Ø, aktuell), abgeworfene mit ihrem Ø – dadurch pendelt nichts. Abwurf sofort, Rückkehr erst unter *Grenze − Hysterese* und frühestens nach 30 s. Ohne bekannte Kapazität wird nichts abgeworfen.
- **Beides**: Die strengere Entscheidung gewinnt – empfohlen mit Solar, da die Kapazität dort die Nennleistung ist und nachts fehlt.

## Werte pro Netz: Verbrauch, Zufluss, Abfluss, Speicher
Jedes Netz (Hauptnetz und jedes Subnetz) zeigt **nur seine eigenen Geräte**: Erzeugung und Verbrauch der Geräte in genau diesem Abschnitt. Energie, die über Partitionen wandert, ist kein Verbrauch, sondern **Zufluss** bzw. **Abfluss** – gemessen am echten Durchfluss jeder Partition und pro Gegenstelle aufgeschlüsselt („↓ aus Hauptnetz 120 FE/t · ↑ an Werkstatt 30 FE/t“). Pendelt Energie über parallele Wege hin und her, wird pro Gegenstelle saldiert.

**Netto-Bilanz = Erzeugung + Zufluss − Verbrauch − Abfluss** – also das, was in den eigenen Puffern ankommt oder ihnen fehlt. Die Summe über das ganze Netz steht zusätzlich in einer Zeile „Gesamtes Netz inkl. Subnetze“.

**Gespeichert** umfasst Speicherblöcke, die internen Puffer von **Generatoren** und die Puffer von **Leitungen**. Mekanism-Kabel melden den Puffer ihres ganzen Kabelnetzes; er zählt einmal pro zusammenhängender Kabelgruppe (erweiterbar per Tag `gridwatch:shared_buffer_cables`). Eingangspuffer von Maschinen zählen nicht – das Netz kann sie nicht zurückholen. **Lastabwurf und Speicher-Regeln** richten sich nur nach den Speicherblöcken des ganzen Netzes, weil Kabel- und Generatorpuffer im Sekundentakt schwanken.

Alle Graphen zeigen beim Darüberfahren mit der Maus die genauen Werte zum jeweiligen Zeitpunkt.

## Controller-Schalter und Hebel
Ist im Controller ein Subnetz ausgewählt, steht oben rechts **Auto | An | Aus**. *An* und *Aus* übergehen Regeln, Lastabwurf, Redstone und den Schalter an der Partition; das eingestellte Limit bleibt aktiv, und die Beide-Seiten-Regel gilt weiter (ein Subnetz hinter einem abgeschalteten Elternnetz bleibt ohne Einspeisung). Der Schalter gilt, solange ein Controller im Netz ist.

**Hebel, Knöpfe und Redstone-Fackeln** lassen sich an jede Seite einer Partition setzen, die nicht von Kabeln belegt ist. Die Partition bekommt dort einen sichtbaren Redstone-Anschluss.

## Mehrere Wege, Kopplungen und Umgehungen
Ein **Subnetz** ist alles, was elektrisch zusammenhängt, wenn man die Partitionen herausnimmt. Kabel, Speicher und Funkverbindungen leiten weiter, reine Erzeuger und Verbraucher nicht. Jede Partition hat genau eine Rolle:

| Rolle | Wann | Verhalten |
|---|---|---|
| **Einspeisung** | zwischen einem Subnetz und seinem Eltern-Netz | Mehrere parallele Einspeisungen sind eine **Gruppe**: gemeinsame Einstellungen (Ändern an einer ändert alle, beim Zusammenwachsen gewinnt die zuletzt bearbeitete), Redstone an irgendeiner schaltet das ganze Subnetz, das Limit gilt für die Summe, der Durchfluss wird addiert. |
| **Kopplung** | zwischen zwei Subnetzen, die schon anders am Netz hängen | Teilt Energie zwischen den beiden (z. B. Überschuss einer Solaranlage), Richtung einstellbar (*nur A → B*, *nur B → A*, beide), eigenes Ein/Aus und Redstone. Offen nur, wenn **beide** Subnetze an sind. Beliebig viele Kopplungen pro Subnetz. |
| **Überbrückt** | beide Seiten hängen auch ohne die Partition zusammen | Status *Überbrückt* überall sichtbar, Warnung mit Ort des Umwegs; der Analysator markiert den Umweg in der Welt. Die Partition kann nichts schalten, ihre Geräte zählen zum umgebenden Netz. |
| **Einzelbetrieb** | kein Monitor/Controller im Netz | Jede Partition arbeitet nur mit ihrem eigenen Ein/Aus und Redstone. |

**Grundregel:** Eine Partition leitet nur, wenn die Subnetze auf **beiden** Seiten eingeschaltet sind. Ein abgeschaltetes Subnetz ist damit an allen Seiten getrennt – auch gegen Rückspeisung aus nachgelagerten Netzen mit eigenen Generatoren. Der Baum (Karte, Summen) folgt dem kürzesten Weg zum Hauptnetz; bei Gleichstand gewinnt die zuletzt bearbeitete Partition. Subnetze, die an sind, aber gerade keinen offenen Weg zum Hauptnetz haben, zeigen *Ohne Einspeisung*. Eine Maschine, die zwei Netze berührt, verbindet sie nicht; sie zählt zum Netz näher am Hauptnetz („auch angeschlossen an …“).

## So funktioniert die Erkennung (generisch, ohne Mod-spezifischen Code)
1. **Topologie** – Breitensuche über `Capabilities.EnergyStorage.BLOCK`. Jeder Block, der FE anbietet, wird gefunden. Leitungen und Speicher leiten die Suche weiter, Maschinen sind Endpunkte. Energie-Pipes ohne eigene Capability (z. B. Pipez) werden am Namen erkannt.
2. **Rollen** – aus Capability-Flags, Kapazität, Namen und dem gemessenen Verhalten. Überschreibbar per Datapack-Tags `gridwatch:role/cables|storage|producers|consumers|ignored`.
3. **Energiefluss** – ein Mixin wrappt jede herausgegebene `IEnergyStorage` transparent. Jeder echte `receiveEnergy`/`extractEnergy`-Aufruf aller Mods wird gezählt, inklusive Zuordnung zum gerade tickenden Block.
4. **Wireless** – automatisch, wenn sich zwei Positionen dasselbe Speicherobjekt teilen; sonst über Analysator-Funkkanäle.
5. **Mekanism-Brücke (optional)** – Mekanism transportiert Energie zwischen eigenen Blöcken nicht über FE, sondern über seine eigene Capability `mekanism:strict_energy_handler` (`IStrictEnergyHandler`, Einheit **Joule**, `long`). Ist Mekanism installiert, wird auch dieser Handler transparent gewrappt; gezählt wird in FE mit Mekanisms zur Laufzeit gelesenem Umrechnungsfaktor (`feConversionRate`, Standard 2,5 J = 1 FE, Nachkommareste werden pro Block aufaddiert). Doppelzählung ist ausgeschlossen: Mekanisms FE-Adapter (`ForgeEnergyIntegration`) ruft den inneren Joule-Handler direkt über den Provider auf, nicht über `BlockCapability.getCapability`, und Mekanism selbst fragt an Mekanism-Blöcken zuerst die Joule-Capability ab. Ohne Mekanism wird kein Mekanism-Code geladen (`compileOnly`-API, `energy/CapabilityWrappers` als Registry).

**Zählweise:** Bei Erzeugern zählt als Erzeugung nur, was mehr hinausgeht als hereinkommt (Abgabe − Aufnahme), bei Verbrauchern umgekehrt – Energie, die zwischen Kabel und Gerät hin- und herpendelt, ist kein Verbrauch und keine Erzeugung. Schiebt ein Block Energie über seine eigene Schnittstelle *und* die des Nachbarn (z. B. Cyclic), wird das nur einmal gezählt.

### Bekannte Grenzen
- **Mekanism → Mekanism** wird seit v0.2 über die Mekanism-Brücke gezählt (getestet: Generatoren → Universalkabel → Maschinen/Energiewürfel, gezählte FE stimmen exakt mit dem Speicherzuwachs des Würfels überein). Andere Mods mit eigenem Energiesystem neben FE werden weiterhin nur über FE erfasst.
- Mekanism-Maschinen und -Würfel, die **ohne Item** gesetzt werden (`/setblock`, Strukturen, Schematics), haben keine Seitenkonfiguration und bieten Energie nur für „keine Seite“ an – Kabel verbinden sich dann nicht. Normal (per Item) platziert bieten sie Energie auf allen Seiten an; der Würfel gibt standardmäßig nur über die Vorderseite ab und nimmt über die übrigen Seiten auf. GridWatch zeigt solche Blöcke trotzdem im Netz an.
- Powah-Kabel prüfen ihre Nachbarn nur bei Block-Updates. Eine Mekanism-Maschine, die neben ein **bereits liegendes** Powah-Kabel gesetzt wird, bekam im Test keine Energie (ihre Seitenkonfiguration entsteht erst nach dem Block-Update); Kabel danach legen oder ein Nachbar-Update auslösen hilft. GridWatch zählt die Maschine dann zwar zum Netz, ihre Rate bleibt aber 0. Mekanism-Kabel sind nicht betroffen.
- Quantenverschränkungsgeräte (Entangloporter) desselben Kanals werden nicht automatisch als ein Netz erkannt (ungetestet; ein gemeinsamer Puffer ist über die öffentliche API nicht sichtbar) – dafür die Analysator-Funkkanäle nutzen.
- Ferngesteuerte Menüs brauchen einen geladenen Chunk.

## Bauen & Testen
```bash
./gradlew build                  # JAR in build/libs
./gradlew test                   # Unit-Tests (Logik)
./gradlew runGameTestServer      # GameTests mit Test-Energieblöcken
./gradlew runIntegrationTest     # GameTests mit echten Mods (Jars in runs/integration/mods)
./gradlew runDemoClient          # skriptgesteuerte Demo-Welt + Screenshots (runs/demo)
```
Assets: `tools/gen_assets.py` (Texturen, Modelle, Logo) und `tools/gen_lang.py` (EN/DE).

Konfiguration: `config/gridwatch-common.toml` (Scan-Intervall, Scan-Limit, Flusszählung, Partition-Lockout, maximale Displaygröße).
