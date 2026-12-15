# VPGuard protokol, verze 1

Kanál: **`vpguard:main`**. Tělo zprávy je **čisté UTF-8 JSON bez délkového prefixu** (tak ho doručuje i čte
Paper plugin messaging). Pole `type` určuje zprávu. Neznámé typy a neznámá pole se ignorují.

## Limity
| Limit | Hodnota |
|---|---|
| Serverbound (klient→server) | max. `max_message_bytes` (výchozí 30000; Minecraft tvrdě omezuje na 32767) |
| Clientbound (server→klient) | klient zahodí vše nad 16 KiB |
| Nonce | 16–64 náhodných bajtů, base64url bez paddingu |
| `ttl_ms` | 1000–120000 |
| Počet částí reportu | max. 16 |

## server → klient: `challenge`
```json
{"type":"challenge","protocol_version":1,"nonce":"<base64url>","issued_at":1760000000000,"ttl_ms":30000,"min_client_version":"1.0.0"}
```
- `nonce` je jednorázový. Klient odmítne už jednou viděný nonce (replay) a challenge chodící častěji než 4× za sekundu.
- Platnost se měří **na klientovi** od přijetí (monotónní hodinky). `issued_at` je jen informativní; klient hodiny neporovnává.
- `protocol_version` mimo rozsah podporovaný klientem se odmítne.
- `min_client_version` je nepovinné; starší klient to ohlásí v integritě (`CLIENT_OUTDATED`).

## klient → server: `report`
Seznam modů se při velikosti nad limit rozdělí na části `chunk`/`chunk_count`; všechny nesou stejný `nonce`.
`integrity` je jen v části 0.
```json
{
  "type": "report",
  "protocol_version": 1,
  "nonce": "<totéž jako v challenge>",
  "client_version": "1.0.0",
  "loader": "fabric",
  "minecraft_version": "26.3",
  "rules_version": "2026.12.1",
  "chunk": 0,
  "chunk_count": 1,
  "mods": [
    {"mod_id":"examplemod","version":"1.0.0","classification":"UNKNOWN","sha256":null,"reason":"NOT_LISTED"},
    {"mod_id":"inner","version":"2.1","classification":"UNKNOWN","sha256":"<64 hex>","reason":"NOT_LISTED","nested_in":"outer"}
  ],
  "integrity": {
    "status":"OK","jar_sha256":"<64 hex nebo null>","official_match":null,
    "config_valid":true,"rules_loaded":true,"client_version_supported":true,"problems":[]
  }
}
```
- `classification`: `TRUSTED | WHITELIST | UNKNOWN | SUSPICIOUS | BOT | BLACKLIST`.
- `sha256` je `null` u modů bez vlastního souboru (jar-in-jar, vývojové prostředí). `nested_in` je ID nadřazeného modu.
- `reason`: `HASH:<label>`, `ID_BLACKLIST`, `ID_BOT`, `PATTERN:<regex>`, `BUILTIN`, `TRUSTED_ID`, `ID_WHITELIST`, `NOT_LISTED`.
- `integrity.official_match`: `true/false`, pokud lze hash JARu porovnat s podepsaným manifestem, jinak `null` (není chyba).
- `integrity.problems`: `CONFIG_INVALID`, `RULES_NOT_LOADED`, `CLIENT_OUTDATED`, `VERSION_UNPARSEABLE`, `JAR_HASH_MISMATCH`.
- Vestavěné mody (`minecraft`, `java`) se neposílají; jsou zachyceny v hlavičce.

## server → klient: `verdict` (nepovinné)
```json
{"type":"verdict","protocol_version":1,"status":"OK|REVIEW|REJECTED","message":"max 200 znaků"}
```
Pouze zobrazí hráči (text se očistí od řídicích znaků a zkrátí). Klient z něj nic nevyvozuje.

## Povinnosti serveru
1. Generovat nonce kryptograficky náhodně, držet ho s časovou platností a **zneplatnit po prvním kompletním reportu**.
2. Přijímat části jen se shodným nonce, `chunk_count` ≤ 16, odmítnout duplicitní/chybějící části, a před parsováním kontrolovat velikost.
3. Validovat všechna pole (délky, množiny hodnot, 64 hex pro sha256).
4. **Nevěřit** klasifikaci z klienta: znovu klasifikovat podle `sha256` a `mod_id` vlastními pravidly.
   Chybějící `sha256` u modu, který ho mít měl, je signál, ne důkaz.
5. Report je jeden z důkazních signálů. Rozhodnutí o banu je vždy na serveru.
6. Zaregistrovat kanál **příchozí i odchozí** (Paper: `Messenger#registerIncomingPluginChannel` a `registerOutgoingPluginChannel`),
   jinak klient (Fabric `canSend`) report neodešle.

Ukázka (Paper, zjednodušeně):
```java
byte[] nonce = new byte[24]; new SecureRandom().nextBytes(nonce);
String n = Base64.getUrlEncoder().withoutPadding().encodeToString(nonce);
String json = "{\"type\":\"challenge\",\"protocol_version\":1,\"nonce\":\"" + n
    + "\",\"issued_at\":" + System.currentTimeMillis() + ",\"ttl_ms\":30000}";
player.sendPluginMessage(plugin, "vpguard:main", json.getBytes(StandardCharsets.UTF_8));
// onPluginMessageReceived(channel, player, bytes): bytes.length <= 32767 je zaručeno Minecraftem
```

## Co protokol nezaručuje
Klient nemá žádné tajemství (nesmí), takže nelze kryptograficky prokázat, že report vytvořil nezměněný klient.
Nonce brání pouze opakování cizí odpovědi a platnost brání odkladu. Upravený klient může poslat libovolný report;
obranou je křížová kontrola na serveru.
