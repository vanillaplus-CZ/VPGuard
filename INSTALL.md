# Instalace (hráč)

1. Nainstalujte Minecraft **26.3** s vaším loaderem: Fabric Loader ≥ 0.19.5 (+ **Fabric API**), Quilt Loader ≥ 0.30.1
   (+ **Fabric API**, Quilted Fabric API pro 26.x neexistuje), NeoForge ≥ 26.3.0.95 nebo Forge ≥ 66.0.13. Java 25.
2. Vložte JAR `vpguard-client-<verze>-<loader>-26.3.jar` pro svůj loader do složky `mods`.
3. Po připojení na server se v chatu zobrazí, co bylo odesláno a co kontrola našla.

Konfigurace: `config/vpguard/config.json`

| Klíč | Význam |
|---|---|
| `language` | `cs` nebo `en` |
| `notify_on_clean` | zobrazit hlášku, i když je vše v pořádku |
| `max_message_bytes` | max. velikost jedné zprávy (4096–30000) |
| `update_check_enabled` / `update_manifest_url` | kontrola aktualizací (HTTPS, podepsaný manifest) |

Stažené aktualizace se ukládají do `config/vpguard/updates/` a **nikdy se nespouští ani neinstalují automaticky**;
soubor do `mods` nahradíte ručně. Neplatná konfigurace se nahradí výchozími hodnotami a server se o tom dozví
(`CONFIG_INVALID`); váš soubor se nepřepisuje.

## Co se odesílá
ID modu, verze, klasifikace, SHA-256 souboru, kód důvodu, ID nadřazeného modu (jar-in-jar), verze klienta, loader,
verze Minecraftu a výsledek kontroly integrity. **Neodesílají se** cesty, uživatelská jména, názvy souborů ani obsah.

## Server
Server musí mít zaregistrovaný kanál `vpguard:main` (příchozí i odchozí), jinak klient nic neodešle (`PROTOCOL.md`).
