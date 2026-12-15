# VPGuard Client

Klientský bezpečnostní mod pro server **VanillaPlus**. Zjistí načtené mody, spočítá SHA-256 jejich souborů,
klasifikuje je a výsledek pošle VPGuard Paper pluginu přes kanál `vpguard:main`. Hráči vždy transparentně
ukáže, co se odesílá a co kontrola našla.

- Minecraft **26.3**, Java **25**, Gradle **9.6.0** (viz `BUILD.md`)
- Loadery: Fabric, Quilt, NeoForge, Forge
- Klient **nikdy nic nemaže, neupravuje ani neblokuje** a nerozhoduje o banu. Neznámé mody jen označí pro moderátora.

## Struktura

```
common/        čistá Java (bez Minecraftu): scanner, hash, klasifikace, protokol, update, testy (JUnit 5)
mc-shared/     Minecraft-only třídy (chat, payload) kompilované do každého loaderu
fabric-shared/ Fabric API síťová vrstva sdílená Fabric a Quilt
fabric/ quilt/ neoforge/ forge/   tenké adaptéry pro loadery
docs/          ARCHITECTURE.md, PROTOCOL.md
examples/      ukázkový payload podepsaného manifestu
```

## Co je ověřeno a co ne

| Část | Stav |
|---|---|
| `common` (58 JUnit testů, vč. end-to-end testu s falešným loaderem) | zkompilováno a otestováno |
| Fabric, Quilt, NeoForge, Forge adaptéry | **napsáno proti API 26.3, v sandboxu nezkompilováno** (bez přístupu k Maven repozitářům loaderů) |

Adaptéry je nutné sestavit lokálně (`BUILD.md`). Nejméně ověřený je Forge (ForgeGradle 7 / EventBus 7).
Dokud `./gradlew build` neprojde a nezkusíte připojení na server, nepovažujte loader za otestovaný.

## Rychlý start

```
gradle wrapper --gradle-version 9.6.0
./gradlew :common:test          # testy jádra
./gradlew build                 # všechny loadery (nebo -Ploaders=fabric)
```
JAR soubory: `<loader>/build/libs/vpguard-client-1.0.0-<loader>-26.3.jar`.

## Bezpečnostní model (stručně)

Klientská kontrola jde obejít (upravený klient může poslat cokoliv). Report je **jeden z důkazních signálů**;
server ho musí ověřovat (vlastní hash seznamy, křížová kontrola, chování hráče). Podrobně v `docs/ARCHITECTURE.md`.
