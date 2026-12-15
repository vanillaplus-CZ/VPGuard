# Sestavení

## Požadavky
- JDK 25 (Gradle si ho umí stáhnout přes toolchain/foojay; `common` používá JDK 21+)
- Gradle 9.6.0 (wrapper není v repozitáři, vygenerujte ho: `gradle wrapper --gradle-version 9.6.0`)
- Přístup k: `maven.fabricmc.net`, `maven.neoforged.net`, `maven.minecraftforge.net`, Maven Central, Gradle Plugin Portal

## Příkazy
```
./gradlew :common:test                  # jen testy jádra
./gradlew :fabric:build                 # Fabric
./gradlew :quilt:build                  # Quilt
./gradlew :neoforge:build               # NeoForge
./gradlew :forge:build                  # Forge
./gradlew build -Ploaders=fabric,quilt  # jen vybrané loadery (ostatní se vůbec nenastavují)
```
Výstup: `<loader>/build/libs/vpguard-client-<verze>-<loader>-26.3.jar` (jádro `common` je v JARu zabaleno).

## Verze (gradle.properties)
Zjištěno z oficiálních stránek Fabric/Forge a changelogů projektů pro 26.3:

| Položka | Hodnota |
|---|---|
| Fabric Loom | `net.fabricmc.fabric-loom` 1.17 (bez mappingů, 26.x není obfuskované) |
| Fabric Loader / API | 0.19.5 / 0.165.0+26.3 |
| NeoForge / ModDevGradle | 26.3.0.98 / 2.0.147 |
| Forge / ForgeGradle | 66.1.8 / [7.0.17,8) |
| Java | 25 |

Konkrétní patch verze mohly mezitím vyjít novější; pokud Gradle některou nenajde, upravte ji v `gradle.properties`.

## Známá rizika při prvním buildu
Adaptéry nebyly v mém prostředí zkompilovány. Nejpravděpodobnější místa, kde se může API lišit:
- **Fabric/Quilt:** názvy `PayloadTypeRegistry.clientboundPlay()/serverboundPlay()` (starší Fabric API: `playS2C()/playC2S()`).
- **NeoForge:** `ClientPacketDistributor.sendToServer`, `IModFileInfo.getFile().getFilePath()`.
- **Forge:** celé síťové API (`ChannelBuilder`/`EventNetworkChannel`), EventBus 7 (`...Event.BUS.addListener`), `minecraft.dependency(...)` v ForgeGradle 7, `FMLEnvironment.dist`.
- **Všechny:** `Identifier` (dříve `ResourceLocation`) a `mc.gui.getChat().addMessage`.

Pošlete mi výstup chyb a opravím je. Změny jsou lokalizované do `*Platform.java`, `*Networking.java` a hlavních tříd loaderu.

## Podepisování aktualizací
```
./gradlew :common:signManifest -Pargs="genkey vpguard.priv vpguard.pub"
cp vpguard.pub common/src/main/resources/vpguard-update-key.pub     # veřejný klíč patří do klienta
./gradlew :common:signManifest -Pargs="sign vpguard.priv payload.json manifest.json"
```
Privátní klíč (`*.priv`) je v `.gitignore` a nesmí do repozitáře. Bez bundlovaného klíče jsou aktualizace vypnuté.
Ukázkový payload: `examples/manifest-payload.example.json`. Manifest nahrajte na HTTPS URL a tu zadejte do
`config/vpguard/config.json` (`update_manifest_url`).
