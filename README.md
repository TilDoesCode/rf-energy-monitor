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
| **Netz-Display** | Dünnes Wandpanel, beliebig zu Rechtecken kombinierbar (bis 16×16). Zeigt Übersicht, Leistungs- oder Speichergraph, Subnetz-Karte, Rangliste oder ein einzelnes Subnetz. |
| **Netz-Analysator** | Beim Anschauen eines FE-Blocks: Name, Rolle, Speicher, Ein-/Ausgang, *„Teil von: Mobfarm“*, Priorität und Status (z. B. *Am Limit*, *Lastabwurf*). |

### Analysator-Bedienung
- **Schleichen + Rechtsklick auf Monitor/Controller**: koppeln.
- **Rechtsklick in die Luft**: gekoppeltes Menü drahtlos öffnen (auch aus anderen Dimensionen, solange der Chunk geladen ist).
- **Schleichen + Rechtsklick auf ein Display**: Display zeigt das gekoppelte Netz.
- **Schleichen + Rechtsklick auf einen FE-Block**: auf den aktuellen Funkkanal legen bzw. entfernen. Alle Blöcke auf einem Kanal zählen als *ein* Netz – so werden Ender-/Flux-/Wireless-Strecken (Flux Plug ↔ Point, Ender Cells, Entangloporter, IE-Drähte …) abgebildet.
- **Schleichen + Rechtsklick in die Luft**: nächster Kanal (1–32).

## So funktioniert die Erkennung (generisch, ohne Mod-spezifischen Code)
1. **Topologie** – Breitensuche über `Capabilities.EnergyStorage.BLOCK`. Jeder Block, der FE anbietet, wird gefunden. Leitungen und Speicher leiten die Suche weiter, Maschinen sind Endpunkte. Energie-Pipes ohne eigene Capability (z. B. Pipez) werden am Namen erkannt.
2. **Rollen** – aus Capability-Flags, Kapazität, Namen und dem gemessenen Verhalten. Überschreibbar per Datapack-Tags `gridwatch:role/cables|storage|producers|consumers|ignored`.
3. **Energiefluss** – ein Mixin wrappt jede herausgegebene `IEnergyStorage` transparent. Jeder echte `receiveEnergy`/`extractEnergy`-Aufruf aller Mods wird gezählt, inklusive Zuordnung zum gerade tickenden Block.
4. **Wireless** – automatisch, wenn sich zwei Positionen dasselbe Speicherobjekt teilen; sonst über Analysator-Funkkanäle.
5. **Mekanism-Brücke (optional)** – Mekanism transportiert Energie zwischen eigenen Blöcken nicht über FE, sondern über seine eigene Capability `mekanism:strict_energy_handler` (`IStrictEnergyHandler`, Einheit **Joule**, `long`). Ist Mekanism installiert, wird auch dieser Handler transparent gewrappt; gezählt wird in FE mit Mekanisms zur Laufzeit gelesenem Umrechnungsfaktor (`feConversionRate`, Standard 2,5 J = 1 FE, Nachkommareste werden pro Block aufaddiert). Doppelzählung ist ausgeschlossen: Mekanisms FE-Adapter (`ForgeEnergyIntegration`) ruft den inneren Joule-Handler direkt über den Provider auf, nicht über `BlockCapability.getCapability`, und Mekanism selbst fragt an Mekanism-Blöcken zuerst die Joule-Capability ab. Ohne Mekanism wird kein Mekanism-Code geladen (`compileOnly`-API, `energy/CapabilityWrappers` als Registry).

### Bekannte Grenzen
- **Mekanism → Mekanism** wird seit v0.2 über die Mekanism-Brücke gezählt (getestet: Generatoren → Universalkabel → Maschinen/Energiewürfel, gezählte FE stimmen exakt mit dem Speicherzuwachs des Würfels überein). Andere Mods mit eigenem Energiesystem neben FE werden weiterhin nur über FE erfasst.
- Mekanism-Maschinen und -Würfel, die **ohne Item** gesetzt werden (`/setblock`, Strukturen, Schematics), haben keine Seitenkonfiguration und bieten Energie nur für „keine Seite“ an – Kabel verbinden sich dann nicht. Normal (per Item) platziert bieten sie Energie auf allen Seiten an; der Würfel gibt standardmäßig nur über die Vorderseite ab und nimmt über die übrigen Seiten auf. GridWatch zeigt solche Blöcke trotzdem im Netz an.
- Powah-Kabel prüfen ihre Nachbarn nur bei Block-Updates. Eine Mekanism-Maschine, die neben ein **bereits liegendes** Powah-Kabel gesetzt wird, bekam im Test keine Energie (ihre Seitenkonfiguration entsteht erst nach dem Block-Update); Kabel danach legen oder ein Nachbar-Update auslösen hilft. GridWatch zählt die Maschine dann zwar zum Netz, ihre Rate bleibt aber 0. Mekanism-Kabel sind nicht betroffen.
- Quantenverschränkungsgeräte (Entangloporter) desselben Kanals werden nicht automatisch als ein Netz erkannt (ungetestet; ein gemeinsamer Puffer ist über die öffentliche API nicht sichtbar) – dafür die Analysator-Funkkanäle nutzen.
- Ein Partition-Subnetz kann nur über die Partition versorgt werden. Eine zweite Verbindung daran vorbei wird als Warnung angezeigt.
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
