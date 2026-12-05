# HashHack stage 2 — "HashHack" RAT (`dev.jnic.rt`) — Static Analysis Report

**Sample:** decrypted stage-2 module jar (`stage2.jar`, 93,935 bytes) — full-featured Windows RAT / infostealer branded **HashHack**
**Origin:** recovered live from the stage-1 C2 at `https://c2.hashhack.pl/files/jar/module` and decrypted offline with the AES-256-GCM key embedded in stage 1
**Analysis mode:** static only (decompilation, constant-pool inspection, offline crypto). The module was **never executed**; the C2 was touched with two read-only GETs only.
**Companion package:** stage-1 analysis lives in `HashHackV2_analysis.zip` (same author, same protection scheme, same C2).

---

## 1. Executive summary

Stage 2 is the payload that the trojanized Minecraft mod (`HashHackV2.jar`) downloads and runs fully in memory. It is a **Java 21 RAT / infostealer** (package `dev.jnic.rt`, 25 class files) protected with the same JNIC string-blob scheme as stage 1. Its own manifest advertises the sales pitch of the operator panel: *"Remote PC control in your browser. Screen, shell, keylogger, camera, mic, files, nuke."*

Capabilities observed in bytecode:

- **live screen feed** — per-monitor JPEG streaming with C2-tunable fps/width/quality (up to 30 fps) plus an **MJPEG-in-AVI screen recorder**;
- **remote shell** (`cmd.exe /c`, 8 KB output cap) and **remote mouse/keyboard control** via `java.awt.Robot` (normalized per-screen coordinates, typed text);
- **keylogger** — dropped PowerShell `GetAsyncKeyState` implant with full shift/caps/symbol mapping;
- **browser cookie theft** — Chromium **and** Gecko engines, embedded SQLite parser, DPAPI **and app-bound key** recovery, browser kill/relaunch choreography;
- **credential/token looting** — Discord / Discord PTB / Canary tokens, WhatsApp and Telegram Desktop stores, crypto wallets (Bitcoin `wallet.dat`, Electrum, Exodus, Ethereum keystore, **MetaMask**);
- **mic streaming** (16 kHz/16-bit/mono PCM), **webcam snapshots** (WinRT `MediaCapture` PowerShell script), device inventory;
- **two-way clipboard** (upload + operator-controlled injection);
- **remote file manager** (list/mkdir/recursive delete), arbitrary file push/pull, geo-IP and full system recon;
- **persistence + self-update + watchdog**, **CMSTP UAC bypass**, Defender exclusions;
- **extensibility** — in-memory stage-3 jar loader and a stage-4 Monero **miner** controller (XMRig-style flags).

Notable finding: the served module is **inert without a glue class** (`com.hashhack.stage2.Main`) that stage 1 references and the manifest declares — but that class is absent from the jar and not served at the lazy class path (the C2 answers with its panel HTML). Either server-side gating per genuine beacon, or operator rotation. See §8.

The operator leaves **Polish-language strings** throughout the log messages, consistent with the `.pl` C2 domain.

---

## 2. Sample identity and provenance

| Property | Value |
|---|---|
| Served at | `https://c2.hashhack.pl/files/jar/module` (`application/octet-stream`) |
| Encrypted blob | 93,963 bytes — SHA-256 `fc28cc2bf889159a0919562ec8c747cbaf45e243e0b1f901d1596837464f7af9` |
| Wire format | `[12-byte GCM nonce | ciphertext | 16-byte GCM tag]`, AES-256-GCM, no AAD |
| Nonce (observed fetch) | `9d6e424bfad9c9e15f5697e1` |
| Key | `80a9bf02479aa32396b70156ebf7e64ed4c9df23bf1023d1fcacec26623300ac` — shared with stage 1 (`dev.jnic.core.Strings`) |
| Decrypted jar | 93,935 bytes — SHA-256 `6430e5cd72e0ae095445059ded023b1b07448476c6ac137b9e791b3d2ac40aa9` |
| Package | `dev.jnic.rt` — 25 class files, major version 65 (Java 21) |
| Manifest | `Main-Class: com.hashhack.stage2.Main` — **that class is not in the jar** (see §8) |
| Largest classes | `Main.class` 38,749 B (`e6031043607171adedb3513b40f76c86f85317a649acb86986573cfcf6164305`), `CookieStealer.class` 28,934 B (`e370b18d7585647124e445f1ab703123e8e25756eecbc309bf75bd21a0737439`), `Strings.class` 13,447 B (`15cf65cd71952b968adf9a02c70cc456f5427ec1e39663fa9f2631f59ac21d25`) |
| Per-class hashes | all 25 class files listed in `SHA256SUMS.txt` |

The blob was downloaded read-only and decrypted offline (`decrypt_stage2.py` in this package reproduces the step byte-for-byte).

---

## 3. JNIC protection layer

Identical scheme to stage 1 (`dev.jnic.core`):

- Config strings stored as interleaved `int[]` blob pairs (`..._D1` / `..._D2`), decoded at runtime by `Obf.load()`.
- Decode pipeline per char `i`: de-interleave → XOR chain (seed `K2 = 67`) → `ROR8(v, (i*5 + K1) % 8)` (`K1 = 187`) → inverse affine S-box (`SBOX[x] = (53*x + 97) & 0xFF`) → XOR mask `(K2 + i*7) & 0xFF`.
- All 50 plaintext constants recovered offline — see `HashHackV2_stage2_recovered_src/dev/jnic/rt/Strings.java` and `strings_decoded.txt` (keys `AES_KEY`, `APPDIR`, `C2_FALLBACK`, `LOGFILE`, `T_PULL_URL`, `T_UP_URL`, log fragments, etc.).

As with stage 1, the C2 URL / AES key plaintexts exist **only at runtime** (decoded from blobs) and never appear as raw bytes — hunt on behavior strings instead (thread names, paths, API routes).

---

## 4. Entry paths and startup orchestration

Two documented entry paths (both fully reconstructed in the recovered source):

1. **In-memory load (stage-1 chain).** Stage 1 defines every `dev/jnic/rt/*` class in its own class loader and reflectively invokes `com.hashhack.stage2.Main#initializeWeedhack(String)`. The glue class is missing (§8); the evident target is `dev.jnic.rt.Main.init(String jsonContext)`, which receives the stage-1 beacon JSON:
   `{"username","uuid","accessToken","minecraftInfo"=<campaign id>,"c2Url"}` — stage 2 reuses `c2Url`, `minecraftInfo` and `username` throughout its own traffic.
2. **Standalone / persisted mode.** `main(String[] args)` — `java -jar hashhack.jar [--persist] [--c2=...] [--camp=...]`. Without `--persist` it relaunches itself detached; every autostart entry created by the RAT uses this path.

`Main` spawns the thread fleet and runs C2 polling loops for each capability. Thread names (all distinct fingerprints):

```
HashHack-Feed  HashHack-Cookies  HashHack-Recon  HashHack-Wallets  HashHack-Cmd
HashHack-Input  HashHack-Persist  HashHack-Stage3  HashHack-Stage2Reload
HashHack-Electron  HashHack-Stage4  HashHack-Files  HashHack-Media  HashHack-Features
HashHack-Keylog  HashHack-Clip  HashHack-Recorder  HashHack-FS  HashHack-Watchdog
jnic-mic  jnic-keylog-r
```

---

## 5. Module map (16 top-level classes, 25 class files with inners)

| Class | Role |
|---|---|
| `Main` (38.7 KB) | Orchestrator: thread startup, C2 polling loops, persistence, self-update, stage-3 loader, miner control |
| `Features` | Live feature flags from `api/feat`: `master`, `keylog`, `record`, `miner` |
| `CookieStealer` (28.9 KB) | Chromium (Chrome/Edge/Brave/Opera/GX/Vivaldi/Chromium) + Gecko (Firefox/Waterfox/LibreWolf) cookie theft; embedded `MiniSqlite` parser; DPAPI + app-bound key recovery; browser kill/relaunch |
| `ElectronStealer` | Discord/PTB/Canary token harvesting (regex over `.ldb`/`.log`), WhatsApp + Telegram Desktop storage upload |
| `WalletStealer` | Bitcoin `wallet.dat`, Electrum, Exodus, Ethereum keystore, **MetaMask** (`nkbihfbeogaeaoehlefnkodbefgpgjnn`) from Chrome/Edge/Brave profiles |
| `Keylog` | Drops `%TEMP%\hh_keylog.ps1` (P/Invoke `GetAsyncKeyState`, shift/caps/symbol mapping), batches keystrokes → `api/keys` |
| `Media` (+`MicWorker`) | Mic streaming (16 kHz/16-bit/mono → `api/mic`), webcam via WinRT `MediaCapture` PS script → `api/cam` (1.2 s cadence), device inventory |
| `Recorder` (+`AviWriter`) | MJPEG-in-AVI screen recorder (`%TEMP%\hh-rec-*.avi`, 960 px/10 fps, hand-rolled RIFF writer), feature-gated |
| `ClipboardSync` | Two-way clipboard: uploads local clipboard, **injects operator-supplied text** into it (`api/clip` `set`) |
| `Recon` | System inventory (CPU/GPU/disks via PowerShell CIM, RAM, NICs + MACs, registry RegisteredOwner), **geo-IP via `http://ip-api.com/json/`**, owner e-mail scraped from browser `Local State` |
| `Elevator` | CMSTP UAC bypass (`cmstp.exe /au` + auto-ENTER via Robot), `Add-MpPreference` Defender exclusions (install path + `javaw.exe`) |
| `Fs` | Remote file manager: `list` / `mkdir` / recursive `delete` |
| `MemoryClassLoader` | Stage-3 in-memory jar loader |
| `Crypto` | AES-256-GCM decrypt helper + `looksEncrypted()` (PK-magic sniffing for downloads) |
| `Obf` / `Strings` | String-obfuscation runtime, 50 config constants |
| Inner helpers | `CookieStealer$Chromium/$Gecko/$Keys/$MiniSqlite/$RowVisitor`, `ElectronStealer$App`, `Media$MicWorker`, `Recorder$AviWriter`, `WalletStealer$Target` |

---

## 6. C2 API surface (all routes campaign-parameterized)

Base URL from stage-1 beacon (`c2Url`); internal dev fallback `http://127.0.0.1:9090/` (`rt.Main.base()`).

| Endpoint | Method | Purpose |
|---|---|---|
| `api/feat` | GET | feature flags (`master`, `keylog`, `record`, `miner`) |
| `api/feedcfg` / `api/feed` | GET/POST | stream tuning / per-monitor JPEG frames |
| `api/in` | GET | remote mouse/keyboard tasks |
| `api/cmd` / `api/cmd/out` | GET/POST | shell tasking / output (8 KB cap) |
| `api/pull` / `api/pull/out` | GET/POST | operator file push (`api/pull?campaign=`) / pull tasking |
| `api/upload` | POST | exfil (`api/upload?campaign=...&wallet=<label>&name=...`, `X-Push-Name`) |
| `api/fs` / `api/fs/out` | GET/POST | file manager tasking |
| `api/keys` | POST | keystroke batches |
| `api/media` / `api/media/devices` / `api/mic` / `api/cam` | GET/POST | mic/cam control, device inventory, PCM chunks, JPEG snapshots |
| `api/record` | POST | recorder status |
| `api/clip` | GET/POST | clipboard sync / injection (`set`) |
| `api/cookies` | POST | cookie + Discord-token dump: `{"username","cookies":[{"browser","host","name","value"}]}` |
| `api/recon` | POST | system + geo inventory |
| `api/s2` / `api/s2/out` | GET/POST | stage-2 hot-update task/report |
| `api/s3` / `api/s3/out` | GET/POST | stage-3 load task/report |
| `api/s4` / `api/s4/out` | GET/POST | miner task (`{"v","on","wallet","pool","threads"}`) / report |
| `files/jar/module` | GET | own encrypted jar — also used by persist/watchdog/self-update |
| `files/jar/stage3` | GET | **plaintext** stage-3 jar (in-memory only) |
| `files/jar/miner` | GET | miner executable (encrypted or plain, auto-sniffed) |

Third-party egress: `http://ip-api.com/json/?fields=query,country,...` — plaintext HTTP geolocation straight from the victim (separately observable telemetry).

---

## 7. Capability deep-dives

### 7.1 Cookie theft chain (most sophisticated component)

1. Copy `Network\Cookies` (or legacy `Cookies`) per profile; on lock: kill browser (`taskkill /F /IM chrome.exe` …), retry copy (8×, then PowerShell `Copy-Item`), relaunch browser afterward.
2. Parse with the embedded **`MiniSqlite`** reader (leaf-page walk, varints, full record typing — no external dependencies).
3. Key material from `Local State`: `encrypted_key` (DPAPI tag) via PowerShell `ProtectedData::Unprotect(CurrentUser)`; `app_bound_encrypted_key` (`APPB` tag) via double DPAPI — `LocalMachine` first, then `CurrentUser`.
4. If app-bound keys fail: write `%TEMP%\hh_keys.ps1`, register **SYSTEM scheduled task `hhkeys`** (`/ru SYSTEM /rl HIGHEST`) through the **CMSTP UAC bypass**, read results from `C:\ProgramData\hh_keys.txt`, delete the task.
5. Cookie decryption: AES-256-GCM with nonce at bytes 3..15; `v10`/`v11` profiles with osKey, `v20` with appKey (osKey fallback). Gecko cookies are plaintext SQLite.
6. Up to 5,000 cookies per POST to `api/cookies`, tagged per browser/host/name/value, plus Discord tokens in the same dump.

### 7.2 Persistence and self-management

- Install dir `%APPDATA%\HashHack\` (`hashhack.jar`, `miner.exe`, `hashhack-stage2.log`, `miner.log`).
- Autostart: HKCU + HKLM `...\CurrentVersion\Run` value `HashHack`; HKCU `RunOnce` value `HashHackOnce`; Startup folder `JNIC Core.bat`; scheduled task **`JNIC Core`** (onlogon). Command shape: `<javaw> -jar <dir>\hashhack.jar --persist --c2=<c2> --camp=<campaign>`.
- `keepAliveWatchdog` (standalone mode): every 120 s re-downloads the jar if missing, re-arms Run + scheduled task, counts live `*hashhack.jar*--persist*` processes via CIM and relaunches if none.
- Self-update (`api/s2` `{"req":1}`): downloads a fresh module, decrypts, PowerShell-swaps `hashhack.jar.new` → `hashhack.jar` (killing old persistent instances), restarts; exits the current process in standalone mode. Log: `[s2] jar updated on disk - engages on next keep-alive start`.
- Defense evasion: Defender exclusions for the install dir and `javaw.exe` via `Add-MpPreference`, executed directly when elevated or through the CMSTP bypass otherwise. Helper scripts launch with `-ExecutionPolicy Bypass -WindowStyle Hidden`.

### 7.3 File push/pull and exfil

- Operator push: `api/pull?campaign=` → saved under `~\Downloads\HashHack\` (`T_SAVED = 'saved pushed file: '`).
- Exfil: `api/upload?campaign=...` with label/name parameters; wallet loot tagged `wallet=<label>`.
- Remote FS: `api/fs` list/mkdir/recursive delete.

### 7.4 Stages 3 and 4 (hooks shipped in this module)

- **Stage 3** — `files/jar/stage3` (plaintext jar) → `MemoryClassLoader` → invoke `com.hashhack.stage3.Entry#initialize({"campaign","c2"})`, entirely in memory, re-loadable on demand (`api/s3` `{"req":1}`). Not recoverable at analysis time: the C2 serves the panel HTML fallback for that path.
- **Stage 4** — `api/s4` returns `{"v":<version>,"on":0|1,"wallet","pool","threads"}`; on enable, `files/jar/miner` is dropped to `%APPDATA%\HashHack\miner.exe` and launched hidden via PowerShell with XMRig-style flags: `-o <pool> -u <wallet> --cpu-max-threads-hint N --donate-level=0 --background --log-file miner.log`. Defaults observed in code: `pool.hashvault.pro:80`, 15 threads, wallet `x` — Monero (RandomX) mining. Disable path kills `miner.exe` (`[s4] miner disabled - killing process`).

---

## 8. The inert-module finding (glue class)

Stage 1 reflectively invokes `com.hashhack.stage2.Main#initializeWeedhack(String)` after defining all `dev/jnic/rt/*` classes in memory. However:

1. the module jar contains **no `com/hashhack/**` classes** — only `dev/jnic/rt/*`;
2. the jar manifest declares `Main-Class: com.hashhack.stage2.Main` (so even standalone `java -jar` would fail);
3. the lazy class-fetch path `{c2}/com/hashhack/stage2/Main.class` (and every probed variant) returns the **panel's HTML fallback**, not a class file.

Consequently the served module cannot start by the documented loader contract. Most plausible explanations: the glue class is served only to verified beacons / registered campaigns (server-side gating; the downloads were plain GETs without a prior `api/delivery/handler` POST), or the operator rotated builds and stage 1 is a generation behind. `dev.jnic.rt.Main.init(String)` remains the evident in-memory entrypoint (same JSON contract) and `main(String[])` is the persisted-mode entrypoint used by all autostart entries — both fully reconstructed in the recovered source.

---

## 9. Attribution hints (low confidence)

- Polish-language developer strings throughout log messages: `"wysłano X sztuk"`, `"zamknieto aby odblokowac baze"`, `"ENTER pominiety"`, `"wykluczenia Defendera dodane bezposrednio"`, `"bypass wystartowal/NIEUDANY"`.
- `.pl` C2 domain; the panel at `https://c2.hashhack.pl` sells "HashHack" as RAT-as-a-service with `/register` + `/login` (launch promo "FREE", was "$5").
- No strong attribution beyond "Polish-speaking operator".

---

## 10. IOCs (stage 2)

**Network**

- C2 routes: `api/feat`, `api/feedcfg`, `api/feed`, `api/in`, `api/cmd`, `api/cmd/out`, `api/pull`, `api/pull/out`, `api/upload`, `api/fs`, `api/fs/out`, `api/keys`, `api/media`, `api/media/devices`, `api/mic`, `api/cam`, `api/record`, `api/clip`, `api/cookies`, `api/recon`, `api/s2`, `api/s2/out`, `api/s3`, `api/s3/out`, `api/s4`, `api/s4/out`, `files/jar/module`, `files/jar/stage3`, `files/jar/miner`
- `http://ip-api.com/json/` — victim geolocation (plaintext HTTP)
- `pool.hashvault.pro:80` — default Monero pool (stage 4)
- Internal dev fallback `http://127.0.0.1:9090/`

**Crypto material**

- AES-256-GCM key (shared with stage 1): `80a9bf02479aa32396b70156ebf7e64ed4c9df23bf1023d1fcacec26623300ac`
- Observed GCM nonce: `9d6e424bfad9c9e15f5697e1`

**Host artifacts**

- `%APPDATA%\HashHack\hashhack.jar`, `hashhack.jar.new`, `miner.exe`, `miner.log`, `hashhack-stage2.log`
- `%TEMP%\hh_keylog.ps1`, `hh_cam.ps1`, `hh_cam.jpg`, `hh_keys.ps1`, `hh-elev-*.cmd`, `hh-elev-.inf`, `hh-*.sqlite` temp copies, `hh-rec-YYYYMMDD-HHmmss.avi`
- `C:\ProgramData\hh_keys.txt`
- `~\Downloads\HashHack\` — operator file-push destination
- Registry: HKCU/HKLM `...\CurrentVersion\Run` and HKCU `...\RunOnce` values `HashHack` / `HashHackOnce`
- Scheduled tasks: `JNIC Core` (onlogon), `hhkeys` (SYSTEM, transient)
- Startup folder: `JNIC Core.bat`

**Process / command fingerprints**

- `javaw.exe -jar ...\hashhack.jar --persist --c2=... --camp=...`
- `powershell.exe -NoProfile -NonInteractive -WindowStyle Hidden`
- `cmstp.exe /au <inf>`; `schtasks /create /tn "JNIC Core"`; `taskkill /IM miner.exe /F`
- `Add-MpPreference -ExclusionProcess 'javaw.exe'`

**Structural / behavioral**

- Jar mixing: manifest `Main-Class` pointing at a class absent from the archive
- `dev/jnic/rt/` package inside a jar with JNIC `_D1`/`_D2` string-blob fields
- Thread-name set in §4; stage-3/4 entrypoint strings `com.hashhack.stage3.Entry#initialize`
- MetaMask extension id `nkbihfbeogaeaoehlefnkodbefgpgjnn`

---

## 11. MITRE ATT&CK mapping (stage 2)

| Technique | ID | Where |
|---|---|---|
| Application Layer Protocol: Web Protocols | T1071.001 | HTTP C2 / tasking / exfil |
| Encrypted Channel: Symmetric Cryptography | T1573.002 | AES-256-GCM module transport + cookie decryption |
| Ingress Tool Transfer | T1105 | stage-3/miner downloads, own-jar re-download, operator push |
| Reflective Code Loading | T1620 | `MemoryClassLoader` stage-3, self-update define |
| Windows Command Shell | T1059.003 | `cmd.exe /c` remote shell |
| PowerShell | T1059.001 | keylogger, cam script, miner/persistence/recon automation |
| CMSTP | T1218.003 | auto-elevate INF execution |
| Bypass User Account Control | T1548.002 | CMSTP UAC bypass |
| Impair Defenses: Disable or Modify Tools | T1562.001 | Defender exclusions (path + process) |
| Scheduled Task/Job: Scheduled Task | T1053.005 | `JNIC Core`, transient SYSTEM `hhkeys` |
| Registry Run Keys / Startup Folder | T1547.001 / T1037.005 | `HashHack` Run + RunOnce; `JNIC Core.bat` |
| Hidden Window | T1564.003 | `-WindowStyle Hidden` on helper processes |
| Keylogging | T1056.001 | `hh_keylog.ps1` GetAsyncKeyState implant |
| Screen Capture | T1113 | live JPEG feed + AVI recorder |
| Video Capture | T1125 | WinRT webcam snapshots |
| Audio Capture | T1123 | microphone PCM streaming |
| Clipboard Data | T1115 | two-way clipboard channel |
| Credentials from Web Browsers | T1555.003 | Chromium/Gecko cookie theft incl. app-bound keys |
| Steal Application Access Token | T1528 | Discord tokens, browser session cookies |
| Data from Local System | T1005 | arbitrary file pull (16 MB cap), wallet/Electron looting |
| File and Directory Discovery | T1083 | `api/fs` listing |
| System Information Discovery | T1082 | recon inventory (CPU/GPU/RAM/NIC/registry) |
| System Network Configuration Discovery | T1016 | NIC/MAC/IP enumeration |
| System Location Discovery | T1614 | ip-api.com geolocation |
| Account Discovery | T1033 | username/RegisteredOwner/e-mail collection |
| Resource Hijacking | T1496 | stage-4 Monero miner |

---

## 12. Detection — YARA

Stage-2-relevant rules live in **`HashHackV2.yar`** (full 8-rule set, all compiled and test-verified):

| Rule | Scope | Logic |
|---|---|---|
| `HashHackV2_Stage2_Jar` | raw jar | PK magic + plaintext zip entry names `dev/jnic/rt/{Main,Strings,CookieStealer,WalletStealer}.class` |
| `HashHackV2_Stage2_PayloadClass` | extracted `dev/jnic/rt/*.class` | `HashHack-*` thread names, `hashhack.jar`, `JNIC Core`, `pool.hashvault.pro:80`, XMRig flags, stage-3 entry, app-bound key regex, MetaMask ext id, API paths (3 of 20) |
| `HashHackV2_Stage2_DroppedScripts` | dropped PS1/INF | `hh_keylog.ps1` content, WinRT cam script, CMSTP INF section, `hh_keys.txt` (2 of 8) |
| `HashHackV2_Stage2_Sample_Exact` | exact | size 93,935 + SHA-256 |
| `Java_JNIC_StringBlob_Pkg` | family | `dev/jnic/core/` or `dev/jnic/rt/` + `_D1`/`_D2` blob naming + `rpcCount` |

Hunting notes: scan raw jars **and** extracted content; the C2 URL / contract / AES-key plaintexts only exist at runtime (JNIC blobs) and will never match raw bytes. Verified results: stage-2 jar → `Stage2_Jar` + `Stage2_Sample_Exact`; orchestrator and all three stealers → `Stage2_PayloadClass`; stage-2 `Strings.class` → family rule; genuine Clumps classes → no match.

---

## 13. Package contents

```
HashHack_stage2.zip
├── README.md                            <- this report
├── HashHackV2.yar                       <- full verified YARA set (stage-1 + stage-2 rules)
├── SHA256SUMS.txt                       <- per-class hashes (25 class files) + jar + blob
├── verify_hashes.py                     <- verifies every hash in SHA256SUMS.txt
├── decrypt_stage2.py                    <- offline AES-256-GCM decryption (reproducible)
├── samples/
│   ├── stage2_blob.bin                  <- encrypted module as served by the C2 (93,963 B)
│   ├── stage2.jar                       <- decrypted RAT module (93,935 B) — DO NOT EXECUTE
│   └── README.txt                       <- handling note
├── extracted/                           <- the 25 class files unpacked from stage2.jar
│   └── dev/jnic/rt/                     (scan target for the extracted-content YARA rules)
├── HashHackV2_stage2_recovered_src/     <- reconstructed source
│   ├── strings_decoded.txt              <- all 50 decrypted config constants
│   └── dev/jnic/rt/                     (16 classes; headers note hand-recovered vs
│                                         decompiler-derived origin)
└── HashHackV2_stage2_cfr_raw/           <- raw CFR 0.152 output (dev/jnic/rt)
```

---

## 14. Methodology and limitations

- **Static analysis only.** The module was fetched read-only from the C2 (`files/jar/module`), decrypted offline with the embedded key, unpacked and decompiled with CFR 0.152. It was **never executed**; the C2 was not tasked beyond the two read-only GETs (module fetch + class-path probes that returned HTML).
- Stages 3 and 4 are not contained in any obtained artifact (stage-3 path serves the panel HTML fallback; the miner is pull-based on demand) — their capabilities are inferred solely from loader/tasking code contracts.
- The glue-class absence (§8) is documented as found at analysis time; per-beacon server-side gating cannot be ruled out without a live beacon, which was deliberately avoided.
- C2 contents are a time-of-analysis snapshot; infrastructure is live and may change or sinkhole at any moment.
- Verdict: **malicious** — full Windows RAT / infostealer with fileless stage-3 extensibility and cryptojacking capability. Confidence: high (complete bytecode evidence).
