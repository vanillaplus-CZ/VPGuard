# Architektura

```
            ┌───────────────────────── common (čistá Java) ─────────────────────────┐
 loader ──► │ PlatformBridge ◄── VPGuardCore ──► ModScanner → HashScanner → ModClassifier(RuleSet)
 adapter    │                       │                                    │
            │                       ├─► ClientHandshake ─► ReportManager ┤→ sendToServer(bytes)
            │                       ├─► IntegrityChecker ◄─ UpdateManager (podepsaný manifest)
            │                       └─► NotificationManager ─► PlayerNotifier (chat)
            └────────────────────────────────────────────────────────────────────────┘
```

| Modul | Odpovědnost |
|---|---|
| `ModScanner` (rozhraní) | vrací `ModInfo` (id, název, verze, soubor, nadřazený mod, builtin); implementace per loader |
| `HashScanner` | SHA-256 streamováním, cache podle cesty+velikosti+mtime (i na disku), limit 512 MiB |
| `RuleSet` / `ModClassifier` | validovaná pravidla z `vpguard-rules.json`; pořadí: hash → blacklist id → bot → podezřelý vzor → builtin → trusted → whitelist → UNKNOWN |
| `IntegrityChecker` | platnost konfigurace a pravidel, verze klienta vůči serveru, SHA-256 vlastního JARu vs. podepsaný manifest |
| `ClientHandshake` | validace challenge, jednorázový nonce, TTL na monotónních hodinách, replay paměť, rate limit |
| `ReportManager` | verzovaný report, dělení na části pod limit, žádná osobní data |
| `NotificationManager` | lokalizované (cs/en) zprávy; text ze serveru se čistí a zkracuje |
| `UpdateManager` | HTTPS, Ed25519 podpis, ochrana proti rollbacku (`sequence`) i downgradu verze, SHA-256+velikost, karanténa, nic nespouští |
| `VPGuardCore` | propojení; jedno worker vlákno; nikdy nevyhazuje výjimky z handleru zpráv |

## Rozhodnutí
- **Common bez Minecraftu**: vše podstatné je testovatelné JUnitem. Loader kód je tenký (id, cesty, odeslání bajtů, chat).
- **Raw-bytes payload** (`VPGuardPayload`): shodný s tím, co čte/píše Paper plugin messaging.
- **Quilt**: Quilt Loader spouští mody ve formátu Fabric a Quilt Standard Libraries pro 26.x neexistují, proto je
  Quilt build Fabric zdroj zabalený jako samostatný artefakt; za běhu se detekuje `quilt_loader` a reportuje `loader: "quilt"`.
- **Klíč pro podpisy není v repozitáři**: bez `vpguard-update-key.pub` jsou aktualizace vypnuté (žádný zdánlivě fungující placeholder).
- **Pravidla** jsou záměrně zabalena v JARu. Výchozí seznam je ukázkový (známé hack klienty podle ID, vzory názvů, prázdné `known_hashes`);
  skutečné seznamy hashů a whitelistu spravuje server/administrátor a doplní se do `vpguard-rules.json` při buildu.

## Limity a poctivé poznámky
- Klient lze obejít (úprava JARu, falešný klient, proxy). Self-check odhalí náhodné poškození a naivní úpravy; není to ochrana.
- Klasifikace podle ID modu se dá spoofovat; spolehlivější je SHA-256, které musí server porovnat sám.
- Jar-in-jar mody nemají vlastní hash (jen mod ID a nadřazený mod); cheat schovaný uvnitř jiného JARu se projeví změnou hashe nadřazeného souboru.
- Hash se počítá z JARu na disku, ne z načtených tříd.
