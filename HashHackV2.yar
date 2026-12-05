/*
    HashHackV2.yar
    Detection rules for HashHackV2.jar — trojanized Minecraft Fabric mod
    masquerading as "Clumps", payload package dev.jnic.core (JNIC-protected).

    References: README.md (same package) — full static analysis report.

    Usage notes
    -----------
    * Scan BOTH raw .jar files AND extracted contents:
        - HashHackV2_Stage1_Jar / Java_JNIC_StringBlob_Pkg / HashHackV2_Sample_Exact
          match raw JAR bytes (zip entry names are stored uncompressed).
        - HashHackV2_Stage1_PayloadClass matches extracted .class files.
    * Do NOT expect the C2 URL, contract address or AES key to match: they exist
      only as JNIC string blobs (interleaved int[] pairs) and are decoded at
      runtime. See Obf.java / Strings.java in HashHackV2_recovered_src/.
*/

import "hash"

/* -------------------------------------------------------------------------
   Rule 1 — stage-1 payload class files (scan extracted classes)
   All strings below are constants that survive JNIC obfuscation because the
   obfuscator only encrypts the operator's config values, not the code's own
   behavioral strings (verified against the shipped constant pools).
   ------------------------------------------------------------------------- */

rule HashHackV2_Stage1_PayloadClass
{
    meta:
        author      = "static analysis of HashHackV2.jar"
        date        = "2026-12-06"
        description = "HashHackV2 stage-1 payload class (dev.jnic.core) — Minecraft session stealer, fileless stage-2 loader"
        family      = "HashHackV2"
        severity    = "critical"
        reference   = "sha256 7ded233b500e18d3147cb532978b51612588a5f0189d03b14bec66200314e559"

    strings:
        $thread      = "jnic-worker"                          ascii         // daemon thread spawned by ModMain
        $stage2_cls  = "com.hashhack.stage2.Main"             ascii         // reflective stage-2 entrypoint
        $stage2_mth  = "initializeWeedhack"                   ascii
        $stage2_url  = "files/jar/module"                     ascii         // encrypted stage-2 endpoint
        $exfil_url   = "api/delivery/handler"                 ascii         // session exfil endpoint
        $campaign    = "e3b7c8a2-6d41-4f0e-9a55-8c2f1d4b7e90" ascii         // hard-coded campaign UUID
        $regex_lit   = "\"api_version\"\\s*:\\s*\"([^\"]+)\"" ascii         // fabric.api.json parser literal
        $res_name    = "/fabric.api.json"                     ascii         // attacker-added config resource

    condition:
        uint32(0) == 0xBEBAFECA          // Java class magic CAFEBABE (little-endian read)
        and filesize < 1000000
        and 2 of ($thread, $stage2_cls, $stage2_mth, $stage2_url, $exfil_url, $campaign, $regex_lit, $res_name)
}

/* -------------------------------------------------------------------------
   Rule 2 — first-stage JAR container (raw jar, no extraction needed)
   Zip entry names are stored uncompressed in the archive, so the injected
   package path and the attacker-added fabric.api.json are visible raw.
   ------------------------------------------------------------------------- */

rule HashHackV2_Stage1_Jar
{
    meta:
        author      = "static analysis of HashHackV2.jar"
        date        = "2026-12-06"
        description = "HashHackV2 fake Clumps mod jar — dev.jnic.core payload package + attacker-added fabric.api.json"
        family      = "HashHackV2"
        severity    = "critical"
        reference   = "sha256 7ded233b500e18d3147cb532978b51612588a5f0189d03b14bec66200314e559"

    strings:
        $p_modmain = "dev/jnic/core/ModMain.class"        ascii
        $p_strings = "dev/jnic/core/Strings.class"        ascii
        $p_loader  = "dev/jnic/core/StageTwoLoader.class" ascii
        $api_json  = "fabric.api.json"                    ascii    // absent from genuine Clumps

    condition:
        uint16(0) == 0x4B50          // "PK" zip magic (little-endian)
        and filesize < 10000000
        and all of them
}

/* -------------------------------------------------------------------------
   Rule 3 — generic family rule: JNIC-protected Java payload with the
   string-blob config layout (dev.jnic.core + RPC/D1/D2 store). Matches
   other builds of the same builder/protector, not just this sample.
   Expect it to fire on payload-class files or on raw jars.
   ------------------------------------------------------------------------- */

rule Java_JNIC_StringBlob_Pkg
{
    meta:
        author      = "static analysis of HashHackV2.jar"
        date        = "2026-12-06"
        description = "JNIC-protected Java payload using dev.jnic.core + interleaved _D1/_D2 string blobs"
        family      = "JNIC_protected"
        severity    = "high"
        note        = "Indicates the JNIC-style protector with this blob layout; correlate with behavioral rule before verdict"

    strings:
        $pkg  = "dev/jnic/core/"     ascii    // stage-1 config store package
        $pkg2 = "dev/jnic/rt/"       ascii    // stage-2 config store package
        $d1   = "_D1"                ascii
        $d2   = "_D2"                ascii
        $rpc  = "rpcCount"           ascii    // Strings helper used by stage-1 RPCHelper

    condition:
        filesize < 10000000
        and 1 of ($pkg, $pkg2)
        and 2 of ($d1, $d2, $rpc)
}

/* -------------------------------------------------------------------------
   Rule 4 — exact stage-1 sample match
   ------------------------------------------------------------------------- */

rule HashHackV2_Sample_Exact
{
    meta:
        author      = "static analysis of HashHackV2.jar"
        date        = "2026-12-06"
        description = "Exact match for HashHackV2.jar (fake Clumps Fabric mod)"
        family      = "HashHackV2"
        severity    = "critical"

    condition:
        filesize == 41557
        and hash.sha256(0, filesize) == "7ded233b500e18d3147cb532978b51612588a5f0189d03b14bec66200314e559"
}

/* =========================================================================
   STAGE 2 RULES (recovered from https://c2.hashhack.pl/files/jar/module,
   AES-256-GCM decrypted; RAT package dev.jnic.rt, Java 21 class files)
   ========================================================================= */

/* -------------------------------------------------------------------------
   Rule 5 — stage-2 RAT module jar (raw jar; zip entry names are plaintext)
   ------------------------------------------------------------------------- */

rule HashHackV2_Stage2_Jar
{
    meta:
        author      = "static analysis of HashHackV2 stage 2"
        date        = "2026-12-06"
        description = "HashHackV2 stage-2 RAT module jar (dev.jnic.rt) — screen feed, shell, keylog, miner"
        family      = "HashHackV2"
        severity    = "critical"
        reference   = "sha256 6430e5cd72e0ae095445059ded023b1b07448476c6ac137b9e791b3d2ac40aa9"

    strings:
        $p_main  = "dev/jnic/rt/Main.class"          ascii
        $p_strs  = "dev/jnic/rt/Strings.class"       ascii
        $p_cs    = "dev/jnic/rt/CookieStealer.class" ascii
        $p_ws    = "dev/jnic/rt/WalletStealer.class" ascii

    condition:
        uint16(0) == 0x4B50          // "PK" zip magic
        and filesize < 2000000
        and all of them
}

/* -------------------------------------------------------------------------
   Rule 6 — stage-2 orchestrator/stealer class files (extracted classes)
   Strings verified against shipped constant pools (config strings are
   JNIC-blob-encrypted, these code strings are not).
   ------------------------------------------------------------------------- */

rule HashHackV2_Stage2_PayloadClass
{
    meta:
        author      = "static analysis of HashHackV2 stage 2"
        date        = "2026-12-06"
        description = "HashHackV2 stage-2 RAT class (dev.jnic.rt) — orchestrator or stealer"
        family      = "HashHackV2"
        severity    = "critical"
        reference   = "sha256 6430e5cd72e0ae095445059ded023b1b07448476c6ac137b9e791b3d2ac40aa9"

    strings:
        $th_feed   = "HashHack-Feed"                     ascii   // rt.Main thread names
        $th_stage3 = "HashHack-Stage3"                   ascii
        $th_stage4 = "HashHack-Stage4"                   ascii
        $jar       = "hashhack.jar"                      ascii   // persistent copy name
        $task      = "JNIC Core"                         ascii   // scheduled task / startup bat
        $pool      = "pool.hashvault.pro:80"             ascii   // default Monero pool
        $xmrig     = "--cpu-max-threads-hint"            ascii   // XMRig launch flags
        $s3entry   = "com.hashhack.stage3.Entry"         ascii   // stage-3 entrypoint
        $entry2    = "com.hashhack.stage2.Main"          ascii   // manifest/glue reference
        $ps_swap   = "Get-CimInstance Win32_Process"      ascii   // persist/swap PowerShell
        $appbound  = "app_bound_encrypted_key"           ascii   // CookieStealer key names
        $mmext     = "nkbihfbeogaeaoehlefnkodbefgpgjnn"  ascii   // MetaMask extension id
        $hhkeys    = "hh_keys.txt"                       ascii   // SYSTEM-dumped key file
        $hkrun     = "CurrentVersion\\Run"               ascii   // persistence registry path
        $api_up    = "api/upload?campaign="              ascii   // exfil endpoint (Main/Wallet/Electron)
        $api_ck    = "api/cookies?campaign="             ascii   // cookie/token endpoint (Cookie/Electron)
        $chrome    = "Google\\Chrome\\User Data"         ascii
        $discord   = "discordcanary"                     ascii
        $geckodb   = "cookies.sqlite"                    ascii
        $ldb       = "Local Storage\\leveldb"            ascii   // Electron app storage (Discord etc.)

    condition:
        uint32(0) == 0xBEBAFECA          // Java class magic CAFEBABE
        and filesize < 1000000
        and 3 of ($th_feed, $th_stage3, $th_stage4, $jar, $task, $pool, $xmrig, $s3entry,
                  $entry2, $ps_swap, $appbound, $mmext, $hhkeys, $hkrun, $api_up, $api_ck,
                  $chrome, $discord, $geckodb, $ldb)
}

/* -------------------------------------------------------------------------
   Rule 7 — dropped helper scripts (Keylog/Media/Elevator/CookieStealer artifacts)
   Targets %TEMP%\hh_keylog.ps1, hh_cam.ps1, hh_keys.ps1, hh-elev-*.inf/.cmd,
   C:\ProgramData\hh_keys.txt and similar droppings.
   ------------------------------------------------------------------------- */

rule HashHackV2_Stage2_DroppedScripts
{
    meta:
        author      = "static analysis of HashHackV2 stage 2"
        date        = "2026-12-06"
        description = "HashHackV2 stage-2 dropped PowerShell/INF artifacts (keylogger, webcam, UAC bypass, key dump)"
        family      = "HashHackV2"
        severity    = "high"

    strings:
        $kl_ps    = "hh_keylog.ps1"                          ascii
        $kl_api   = "GetAsyncKeyState"                       ascii
        $kl_tag   = "'K:' + $out"                            ascii   // keystroke line format in hh_keylog.ps1
        $cam_api  = "CapturePhotoToStorageFileAsync"         ascii   // WinRT webcam capture script
        $cam_mc   = "Windows.Media.Capture.MediaCapture"     ascii
        $inf_sec  = "RunPreSetupCommandsSection"             ascii   // CMSTP auto-elevate INF
        $keys_out = "hh_keys.txt"                            ascii
        $keys_sc  = "schtasks /create /tn hhkeys"             ascii

    condition:
        filesize < 100000
        and 2 of ($kl_ps, $kl_api, $kl_tag, $cam_api, $cam_mc, $inf_sec, $keys_out, $keys_sc)
}

/* -------------------------------------------------------------------------
   Rule 8 — exact stage-2 module match
   ------------------------------------------------------------------------- */

rule HashHackV2_Stage2_Sample_Exact
{
    meta:
        author      = "static analysis of HashHackV2 stage 2"
        date        = "2026-12-06"
        description = "Exact match for the decrypted stage-2 RAT module jar served by files/jar/module"
        family      = "HashHackV2"
        severity    = "critical"

    condition:
        filesize == 93935
        and hash.sha256(0, filesize) == "6430e5cd72e0ae095445059ded023b1b07448476c6ac137b9e791b3d2ac40aa9"
}
