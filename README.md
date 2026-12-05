# HashHackV2 — Static Malware Analysis Report

**Sample:** `HashHackV2.jar` (41,557 bytes) — trojanized Minecraft Fabric mod masquerading as *Clumps*
**Analysis mode:** Static only (no execution, no network detonation)
**Status:** Stage 1 fully reversed; stage 2 is not contained in the sample (encrypted blob hosted on the C2) — see *Limitations*.

---

## 1. Executive summary

`HashHackV2.jar` is a fake **Clumps** Minecraft Fabric mod (`com.blamejared.clumps`, v26.3.2, by "Jaredlll08") whose legitimate code ships intact as camouflage, while the mod entrypoint is silently redirected to a malicious payload package `dev.jnic.core` protected by the **JNIC** Java obfuscator.

On mod initialization the payload:

1. spawns a daemon thread `jnic-worker` and sleeps **5 seconds** (loader-time scanner evasion);
2. resolves its C2 via an unusual **Ethereum mainnet smart-contract lookup** across 32 public JSON-RPC endpoints, signature-verified with an embedded RSA-2048 key (with a hard-coded fallback: `https://c2.hashhack.pl`);
3. steals the logged-in player's Minecraft session — **username, UUID and `accessToken`** — and labels the beacon with a campaign UUID read from an attacker-added `fabric.api.json`;
4. POSTs the stolen session to `{c2}/api/delivery/handler`;
5. downloads an **AES-256-GCM-encrypted stage-2 jar** from `{c2}/files/jar/module`, decrypts it in memory, defines every class in memory (fileless) and reflectively invokes `com.hashhack.stage2.Main.initializeWeedhack(String)`.

The stage-2 classloader also doubles as an HTTP code server client: any class missing from the decrypted jar is fetched lazily from `{c2}/{package/path/Name}.class`.

Two operator build bugs are documented in §7/§8 (invalid JSON-RPC body, gutted original entrypoint + malformed `fabric.mod.json`); notably, the on-chain C2 resolution **cannot succeed against strict JSON-RPC endpoints**, so the hard-coded fallback C2 is effectively the live C2.

---

## 2. Sample overview

| Property | Value |
|---|---|
| Filename | `HashHackV2.jar` |
| Size | 41,557 bytes, 43 zip entries |
| SHA-256 | `7ded233b500e18d3147cb532978b51612588a5f0189d03b14bec66200314e559` |
| SHA-1 | `1751af65d2338ede2c3390cf4326d74d90931980` |
| MD5 | `d11d1515ee9aed75ab00861e688188b2` |
| Type | Java archive (Minecraft Fabric mod, loader ≥ 0.19.5, Minecraft 26.3, declares `java >= 25`) |
| Manifest | **Absent** (`META-INF/MANIFEST.MF` missing — `java -jar` launcher path is dead code) |
| Impersonates | Clumps — real open-source XP-orb mod (MIT, CurseForge/GitHub links copied into metadata) |

### Per-file hashes (payload and tampered entries)

| File (inside JAR) | SHA-256 | Size |
|---|---|---|
| `dev/jnic/core/Crypto.class` | `0afb9425a26aab55e3737537fc9b86b32409ef6ee99055de1f270c6a03308e5f` | 2,394 |
| `dev/jnic/core/ExtraClassLoader.class` | `d4a8ca5ccbcc3dcb3d6aa671b07b2a6574fa69aee62a1bd147be1d61c59d8c0b` | 3,497 |
| `dev/jnic/core/Main.class` | `4445a59cfc8c97d90cb5175818da2fcc4c579fd23097ff4b0e06d224cf855c4b` | 2,298 |
| `dev/jnic/core/ModMain.class` | `f1e0f15c3b81b5c56bbd9b7adcd23de57d362c674cbae0c3f2669929eedba178` | 6,227 |
| `dev/jnic/core/Obf.class` | `4c69bab241aa33f09e04fb73cf99624ed8696419118cd92e0e7722e2e84d74c9` | 1,595 |
| `dev/jnic/core/RPCHelper.class` | `5d64002a5fc212bef2719b35768688c8587caee547f0cf1770f538839b48f804` | 7,282 |
| `dev/jnic/core/StageTwoLoader.class` | `2c61019b9eb7d7f03a8301f8f5e666da9b1a9d9d4a3950476018f3a6a108f9da` | 5,126 |
| `dev/jnic/core/Strings.class` | `e9465410ad1963fb1eec3a0b7733c8a3bf1396dbcbb774e12f4c4034df87c829` | 12,453 |
| `com/blamejared/clumps/Clumps.class` (gutted stub) | `3b3c52bf785702e85eb549bb50a90f9e74742824eb7735f7bd5888711bb2332a` | 398 |
| `fabric.mod.json` (hijacked) | `48095f2824c34f6a4615e22cdd5c787fbbe2a23129ca71797e4cbb8ac66473a9` | 694 |
| `fabric.api.json` (attacker-added) | `e0ed2469112b0b0ad473122a73be33616d6add05047b46b736ef2f8c9c83e0a5` | 54 |
| `META-INF/jars/lwjgl-nanovg-natives-windows-amd64.jar` (decoy) | `9b2e81ce5fbbb67589fcde6cf6836a0656b261399ffded5d285bf19e37ca54d2` | 274 |
| `META-INF/jars/lwjgl-nanovg-natives-windows-arm64.jar` (decoy) | `bfa678c70b3274ca19242a92d954a1d3a31a3d5639ae2045f8f598d47b335f0a` | 274 |

---

## 3. Packaging and masquerading

The archive combines genuine Clumps content with attacker additions. Both sets are distinguishable:

| Indicator | Genuine Clumps entries | Attacker additions |
|---|---|---|
| Zip timestamps | `1980-01-01 00:00` (DOS epoch) | `fabric.mod.json` + nested jars: `2026-12-05 17:18` (real build time); `fabric.api.json`: `1980-01-01` (spoofed) |
| Class-file version | major **69** (Java 25) | major **61** (Java 17) — payload compiled on an older toolchain and injected |
| Content | 22 classes, mixins, mixins config, icon, `pack.mcmeta`, services | `dev.jnic.core` (8 classes), `fabric.api.json`, 2 decoy nested jars, rewritten `fabric.mod.json` |

Tampering details:

- **Hijacked entrypoint.** `fabric.mod.json` points `entrypoints.main` at `dev.jnic.core.ModMain` instead of `com.blamejared.clumps.Clumps`. The injected JSON is malformed (`"entrypoints": {` followed by a leading comma), so behavior depends on the loader parser's leniency — a strict parser would refuse the mod outright. Another sign of a careless injection script.
- **Gutted original entrypoint.** The real `Clumps` initializer was replaced by an empty stub (398 bytes, empty `onInitialize()`); all other legitimate Clumps classes remain so the mod looks complete on cursory inspection.
- **Decoy jar-in-jar.** `META-INF/jars/lwjgl-nanovg-natives-*.jar` mimic real LWJGL NanoVG native libs but contain **only** a 163-byte `fabric.mod.json` — no natives, no code. Pure camouflage filler.
- **Campaign config file.** `fabric.api.json` (`{"api_version":"9fc49217-cc69-46ca-be7e-31836884a903"}`) does not exist in genuine Clumps; its value is sent to the C2 as the `minecraftInfo` beacon field (campaign id). A hard-coded fallback UUID exists in the payload (see IOC list).
- **Dead relauncher.** `dev.jnic.core.Main` is a `java -jar` relauncher (spawns `javaw.exe --jw ...` / `java --jw ...` with `ModMain` as main class) — but the jar ships no manifest, so this path is unreachable dead code.

---

## 4. JNIC protection layer (`dev.jnic.core`)

The payload package is processed by the **JNIC** Java obfuscator. Observed protections:

- All configuration strings (C2 URL, contract address, AES key, 32 RPC endpoint URLs) are stored as **pairs of interleaved `int[]` blobs** (`..._D1` / `..._D2` field naming in `Strings.class`) and reassembled at runtime by `Obf.load(int[] d1, int[] d2)`.
- Decoding pipeline per character `i`: de-interleave → XOR with chained previous output (seed `K2 = 67`) → `ROR8(v, (i*5 + K1) % 8)` with `K1 = 187` → inverse affine S-box (`SBOX[x] = (53*x + 97) & 0xFF`) → XOR mask `(K2 + i*7) & 0xFF`.
- Because of this, **no C2/contract/key value is present in plaintext** in the shipped classes; detection must rely on behavioral strings and structural artifacts (see YARA notes in §10).
- Plaintexts were recovered by emulating `Obf.load()` offline and are listed in `HashHackV2_recovered_src/dev/jnic/core/Strings.java`.

Class roles: `ModMain` (Fabric entrypoint / orchestrator), `RPCHelper` (on-chain C2 resolution), `StageTwoLoader` (stage-2 fetch/decrypt/run), `ExtraClassLoader` (in-memory + HTTP classloader), `Crypto` (AES-256-GCM), `Strings` (encrypted config store), `Obf` (string decoder), `Main` (dead standalone relauncher).

---

## 5. Stage-1 execution flow

```
Fabric loader
   └─> dev.jnic.core.ModMain.onInitialize()          [hijacked entrypoint]
         └─> daemon thread "jnic-worker"
               ├─ Thread.sleep(5000)                  [scanner evasion]
               ├─ RPCHelper.resolveC2()               [Ethereum smart-contract lookup]
               │     ├─ kill-switch: zeroed contract -> hard-coded fallback
               │     ├─ eth_call(selector 0xe00fe2eb) over 32 public RPC endpoints
               │     ├─ ABI-decode "url|base64sig"    [SHA256withRSA verify]
               │     └─ (always fails: malformed JSON body, see §7) -> fallback C2
               ├─ steal session: username / UUID / accessToken
               │     (Minecraft.getInstance().getUser(), Yarn intermediary
               │      mappings class_310 / method_1548 / method_1676 / ...)
               ├─ POST {c2}/api/delivery/handler      [JSON beacon]
               └─ StageTwoLoader.load(c2, beaconJson) [stage 2, in-memory]
                     ├─ GET {c2}/files/jar/module     [AES-256-GCM blob]
                     ├─ decrypt (12-byte nonce | ct | 128-bit tag)
                     ├─ defineClass() every .class in memory (fileless)
                     └─ invoke com.hashhack.stage2.Main#initializeWeedhack(json)
                           └─ missing classes fetched from {c2}/{pkg/path/Name}.class
```

Beacon JSON sent to the handler:

```json
{"username":"...","uuid":"...","accessToken":"...","minecraftInfo":"<campaign uuid>","c2Url":"<resolved c2>"}
```

The same JSON is passed as the argument to the stage-2 entrypoint, handing the stolen session to the next stage.

---

## 6. Stage-2 mechanism

- **Transport:** plain HTTPS GET from the C2.
- **Wire format:** `[12-byte nonce | AES-256-GCM ciphertext | 16-byte auth tag]`, key `80a9bf02479aa32396b70156ebf7e64ed4c9df23bf1023d1fcacec26623300ac` (hard-coded, in an Obf blob).
- **Execution:** nothing touches disk — every `.class` entry of the decrypted jar is defined through `ExtraClassLoader` (extends `SecureClassLoader`), then `com.hashhack.stage2.Main.initializeWeedhack(String)` is invoked reflectively with the beacon JSON.
- **Pull-based extensibility:** classes missing from the jar are fetched from `{c2}/{package/path/Name}.class` on demand — the C2 doubles as a code server, allowing the operator to hot-swap capabilities without a new campaign build.
- Stage 2 was **not** recovered: the sample contains no stage-2 payload; it is only obtainable from the (inaccessible) C2. Analysis of stage 2 is out of scope for this static report.

---

## 7. C2 infrastructure

| Component | Value |
|---|---|
| Hard-coded fallback C2 | `https://c2.hashhack.pl` |
| Exfil endpoint | `POST {c2}/api/delivery/handler` |
| Stage-2 endpoint | `GET {c2}/files/jar/module` |
| Lazy class endpoint | `GET {c2}/{package/path/Name}.class` |
| Ethereum contract | `0x3a2529b6a63185d8d749f1e327f3377fd4981667` (mainnet) |
| Function selector | `0xe00fe2eb` (no-arg, returns ABI string `"url\|base64sig"`) |
| Signature scheme | SHA256withRSA, embedded RSA-2048 public key (see IOCs) |
| RPC endpoints tried | 32 public Ethereum JSON-RPC nodes (llamarpc, publicnode, ankr, flashbots, cloudflare-eth, mevblocker ×3, drpc, ...; one duplicate `eth-mainnet.public.poa.network`) |
| Kill-switch | Contract address `0x0000000000000000...` ⇒ use fallback immediately |

**Operator bug #1 (invalid JSON-RPC body).** The request body built as `PAYLOAD_PREFIX + contract + PAYLOAD_SUFFIX` ends with a stray `]`:

```json
{"jsonrpc":"2.0","method":"eth_call","params":[{"to":"0x3a25...","data":"0xe00fe2eb"},"latest"],"id":1}]
```

This is invalid JSON — strict endpoints answer `"Parse error" (code -32700)`. Every one of the 32 RPCs fails, `resolveC2()` returns `null`, and the hard-coded fallback `https://c2.hashhack.pl` is always used. The on-chain mechanism currently serves only as a noisy, observable artifact (32 outbound POSTs to public Ethereum infrastructure).

**Operator bug #2 (broken packaging).** Malformed `fabric.mod.json` (leading comma in `entrypoints`) and a manifest-less jar — depending on loader strictness the mod may fail to load at all.

---

## 8. Data stolen

| Field | Source | Note |
|---|---|---|
| `username` | `Minecraft.getUser().getName()` | Player nickname |
| `uuid` | `Minecraft.getUser().getUuid()` | Account UUID |
| `accessToken` | `Minecraft.getUser().getAccessToken()` | **Live session token** — full account hijack (join arbitrary servers under the victim's identity) |
| `minecraftInfo` | `fabric.api.json` `api_version` | Campaign id `9fc49217-cc69-46ca-be7e-31836884a903` (fallback `e3b7c8a2-6d41-4f0e-9a55-8c2f1d4b7e90`) |

Minecraft access tokens are short-lived but reusable while valid; the payload exfiltrates them within seconds of the first game launch after mod install.

---

## 9. IOCs

**Files** — see the per-file SHA-256 table in §2.

**Network**

- `https://c2.hashhack.pl` — C2 fallback / effective C2
- `POST /api/delivery/handler`, `GET /files/jar/module`, `GET /{pkg/path/Name}.class`
- `eth_call` selector `0xe00fe2eb` → contract `0x3a2529b6a63185d8d749f1e327f3377fd4981667` (any of 32 public RPC URLs as egress)

**Crypto material**

- AES-256-GCM stage-2 key: `80a9bf02479aa32396b70156ebf7e64ed4c9df23bf1023d1fcacec26623300ac`
- Embedded RSA-2048 public key (X.509/DER, base64):
  `MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEApVcxUEW0svzK/WeDEaNgN9yL0TFvVudNfidvld31PeTJvOUx4bWsEgF9Li5G29g4js2bGOo3TLDgQh52dv3F5wmQuPVF58IB9B4Vi4pWQQwbl83UM+wYC610PeR2x5Opc3dXa/DT3Td+RgyoxD6KBTlQyb25NAKr0RzNu5uySYHmWwfjdHE73fwN8ENEeNNqmIL23dL+61LtgCmiGQ2+OvCKTUsxdH1jmEky7jlCsCd2vTrFxSmzboBSY7zd6D2rgVCKlhSSdfFhb9q7cl5ZeeN7pPO1HHsL7TL6vZ2WZWpRKLwmVPj0plaqdyspOxyZaRVfA2sH1EABlEnblp7PZQIDAQAB`
- Public key SHA-256 (DER SPKI): `7b14817af0c20cc0450d3aa921f38f4321a6041f5688784ead6ee8468c8eff16`

**Identifiers**

- Campaign UUIDs: `9fc49217-cc69-46ca-be7e-31836884a903` (`fabric.api.json`), `e3b7c8a2-6d41-4f0e-9a55-8c2f1d4b7e90` (hard-coded fallback)
- Stage-2 entrypoint: `com.hashhack.stage2.Main` / method `initializeWeedhack`
- Worker thread name: `jnic-worker`; relaunch marker flag: `--jw`
- Obfuscated config blobs: field-suffix pattern `..._D1` / `..._D2` (`CONTRACT_ADDRESS_D1`, `RPC0_D1`, ...)

**Structural / behavioral (host indicators)**

- Fabric mod whose `entrypoints.main` targets any class outside the advertised package (here `dev.jnic.core.ModMain`)
- Mod jar mixing class-file versions (major 61 + major 69)
- Jar claiming to be Clumps but containing `dev/jnic/core/` or `fabric.api.json`
- Empty (stubbed) advertised entrypoint class

---

## 10. Detection — YARA

Rules live in **`HashHackV2.yar`** (same folder). Four rules:

| Rule | Scope | Logic |
|---|---|---|
| `HashHackV2_Stage1_PayloadClass` | extracted `dev/jnic/core/*.class` (CAFEBABE) | behavioral strings that survive obfuscation (`jnic-worker`, `initializeWeedhack`, `com.hashhack.stage2.Main`, `api/delivery/handler`, `files/jar/module`, campaign UUID, inline regex literal) |
| `HashHackV2_Stage1_Jar` | raw JAR | `PK` magic + plaintext zip entry names `dev/jnic/core/ModMain.class`, `dev/jnic/core/Strings.class`, `fabric.api.json` |
| `Java_JNIC_StringBlob_Pkg` | JNIC-protected payloads (family) | `dev/jnic/core/` package + `_D1`/`_D2` blob naming + `rpcCount` helper |
| `HashHackV2_Sample_Exact` | exact sample | size 41,557 + SHA-256 match |

Hunting notes: scan **both** the raw jar and extracted contents. The container rule works on raw jars because zip entry names are stored uncompressed; string-blob plaintexts (C2, contract, AES key) are **not** recoverable from raw bytes and only appear after runtime decoding — don't expect them to match.

---

## 11. MITRE ATT&CK mapping

| Technique | ID | Where |
|---|---|---|
| User Execution: Malicious File | T1204.002 | Victim installs the fake mod |
| Masquerading: Match Legitimate Name or Location | T1036.005 | Full fake Clumps package (id, icon, author, mixins) |
| Obfuscated Files or Information | T1027 | JNIC string/class protection |
| Deobfuscate/Decode Files or Information | T1140 | Runtime `Obf.load()`, AES decryption |
| Dynamic Resolution (non-DNS, on-chain) | T1568 | C2 URL pulled from Ethereum smart contract |
| Application Layer Protocol: Web Protocols | T1071.001 | HTTP C2 / exfil / class fetching |
| Encrypted Channel: Symmetric Cryptography | T1573.002 | AES-256-GCM stage-2 transport |
| Steal Application Access Token | T1528 | Minecraft `accessToken` theft |
| Exfiltration Over C2 Channel | T1041 | JSON beacon POST |
| Ingress Tool Transfer | T1105 | Stage-2 jar download |
| Reflective Code Loading | T1620 | In-memory `defineClass` + reflective invoke |
| Virtualization/Sandbox Evasion: Time Based Evasion | T1497.003 | 5-second `Thread.sleep` before activity |

---

## 12. Package contents

```
HashHackV2_analysis.zip
├── README.md                       <- this report
├── HashHackV2.yar                  <- YARA rules (§10)
├── HashHackV2_analysis.pdf         <- formatted PDF of the analysis
├── HashHackV2_analysis.docx        <- formatted DOCX of the analysis
├── HashHackV2_recovered_src/       <- clean, fully commented reconstructed source
│   └── dev/jnic/core/              <- 8 classes (ModMain, RPCHelper, StageTwoLoader,
│                                       ExtraClassLoader, Crypto, Strings, Obf, Main)
└── HashHackV2_cfr_raw/             <- raw CFR 0.152 output of the shipped classes
    └── dev/jnic/core/              <- includes the encrypted int[] blobs in Strings.java
```

`HashHackV2_recovered_src/` restores human-readable names for the Yarn intermediary mappings used by the payload (`class_310` → `net.minecraft.client.Minecraft`, `method_1551` → `Minecraft.getInstance()`, `method_1548` → `getUser()`, `method_1676` → `getName()`, `method_44717` → `getUuid()`, `method_1674` → `getAccessToken()`) and inlines the decrypted string constants where the shipped bytecode stores them as `Obf` blobs.

---

## 13. Methodology and limitations

- **Static analysis only.** Behavior described here is derived from decompiled bytecode (CFR 0.152), constant-pool inspection, class-version/timestamp forensics and offline emulation of the string decoder. Nothing was executed; no C2 was contacted from this analysis environment.
- The C2 signature-verification and contract-response path is reconstructed from code; the contract's *current* on-chain contents were not queried (network access intentionally avoided).
- Stage 2 is unavailable in-sample and was not recovered. Its capabilities are unknown; the fileless loader design suggests intent to keep stage 2 out of the distributed artifact.
- Verdict: **malicious** — credential/session stealer with fileless second stage. Confidence: high for stage 1 (complete bytecode evidence); stage 2 behavior inferred from loader contract only.
