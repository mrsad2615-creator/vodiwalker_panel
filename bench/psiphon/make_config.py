#!/usr/bin/env python3
"""Builds the Psiphon config JSON for one benchmark variant.

The base is a copy of AetherST's PsiphonController.buildPsiphonConfig() — the keys and values the app sends to
psiphontunnel-2.0.41 — as of 1.18.5 (remote server list on, three tunnels); --no-list and --set TunnelPoolSize=null give the 1.18.4 config. --mirror checks the
copy against the Kotlin source so the two cannot drift unnoticed. Variants add or replace keys (--set key=json).
DataRootDirectory, LocalSocksProxyPort and UpstreamProxyURL are the bench's own (the app sets them at runtime too).

Usage: make_config.py --out config.json --data-root DIR --socks-port 1080 --upstream http://127.0.0.1:3128
                       [--no-list] [--set TunnelPoolSize=3] [--mirror PsiphonController.kt]
"""
import argparse
import base64
import json
import re
import sys

# --- copy of buildPsiphonConfig (PsiphonController.kt) ---------------------------------------------
REMOTE_SERVER_LIST_SIGNATURE_PUBLIC_KEY = (
    "MIICIDANBgkqhkiG9w0BAQEFAAOCAg0AMIICCAKCAgEAt7Ls+/39r+T6zNW7GiVpJfzq/xvL9SBH5rIFnk0RXYEYavax3WS6HOD35eTAqn8AniOwiH+DOkvgSKF2caqk/y1dfq47Pdymtwzp9ikpB1C5OfAysXzBiwVJlCdajBKvBZDerV1c"
    "MvRzCKvKwRmvDmHgphQQ7WfXIGbRbmmk6opMBh3roE42KcotLFtqp0RRwLtcBRNtCdsrVsjiI1Lqz/lH+T61sGjSjQ3CHMuZYSQJZo/KrvzgQXpkaCTdbObxHqb6/+i1qaVOfEsvjoiyzTxJADvSytVtcTjijhPEV6XskJVHE1Zgl+7rATr/"
    "pDQkw6DPCNBS1+Y6fy7GstZALQXwEDN/qhQI9kWkHijT8ns+i1vGg00Mk/6J75arLhqcodWsdeG/M/moWgqQAnlZAGVtJI1OgeF5fsPpXu4kctOfuZlGjVZXQNW34aOzm8r8S0eVZitPlbhcPiR4gT/aSMz/wd8lZlzZYsje/Jr8u/Ytlwjj"
    "reZrGRmG8KMOzukV3lLmMppXFMvl4bxv6YFEmIuTsOhbLTwFgh7KYNjodLj/LsqRVfwz31PgWQFTEPICV7GCvgVlPRxnofqKSjgTWI4mxDhBpVcATvaoBl1L/6WLbFvBsoAUBItWwctO2xalKxF5szhGm8lccoc5MZr8kfE0uxMgsxz4er68"
    "iCID+rsCAQM="
)

# The server list Psiphon's own clients fetch (signed; the key above verifies it). tunnel-core wants the URL
# base64-obfuscated inside a TransferURL object (common/parameters/transferURLs.go, DecodeAndValidate).
PSIPHON_SERVER_LIST_URL = "https://s3.amazonaws.com//psiphon/web/mjr4-p23r-puwl/server_list_compressed"


def transfer_url(url):
    return [{"URL": base64.b64encode(url.encode()).decode()}]


BASE = {
    "PropagationChannelId": "FFFFFFFFFFFFFFFF",
    "SponsorId": "1111111111111111",
    "EgressRegion": "",
    "EstablishTunnelTimeoutSeconds": 120,
    "ClientVersion": "1",
    "TunnelProtocol": "",
    "RemoteServerListURLs": transfer_url(PSIPHON_SERVER_LIST_URL),
    "RemoteServerListSignaturePublicKey": REMOTE_SERVER_LIST_SIGNATURE_PUBLIC_KEY,
    "ServerEntrySignaturePublicKey": "sHuUVTWaRyh5pZwy4UguSgkwmBe0EHtJJkoF5WrxmvA=",
    "ExchangeObfuscationKey": "DpXzloJk1Hw6aSzmKKky0xcahsEHubch81Mi6K0XMlU=",
    "EmitBytesTransferred": True,
    "DeviceRegion": "IR",
    "ConnectionWorkerPoolSize": 12,
    "TunnelPoolSize": 3,
}


def kotlin_keys(path):
    src = open(path, encoding="utf-8").read()
    body = src[src.index("private fun buildPsiphonConfig"):]
    body = body[: body.index("json.toString()")]
    keys = set(re.findall(r'json\.put\("([A-Za-z]+)"', body))
    keys.discard("DataRootDirectory")  # the bench passes its own
    keys.discard("LocalSocksProxyPort")
    keys.discard("UpstreamProxyURL")
    return keys


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--data-root", required=True)
    ap.add_argument("--socks-port", type=int, default=1080)
    ap.add_argument("--upstream", default="")
    ap.add_argument("--set", action="append", default=[], help="key=json, e.g. TunnelPoolSize=3; key=null removes")
    ap.add_argument("--mirror", default="")
    ap.add_argument("--list", action="store_true", help="remote server list on (the base config has it since 1.18.5)")
    ap.add_argument("--no-list", action="store_true", help="the 1.18.4 config: no remote server list")
    ap.add_argument("--diagnostics", action="store_true",
                    help="bench only: EmitDiagnosticNotices=true, so the core reports the protocols it tried and the server list fetch (diagnostic notices are off by default)")
    args = ap.parse_args()

    cfg = dict(BASE)
    if args.no_list:
        cfg.pop("RemoteServerListURLs", None)
    if args.diagnostics:
        cfg["EmitDiagnosticNotices"] = True
    for item in args.set:
        key, _, value = item.partition("=")
        value = json.loads(value)
        if value is None:
            cfg.pop(key, None)
        else:
            cfg[key] = value
    cfg["DataRootDirectory"] = args.data_root
    cfg["LocalSocksProxyPort"] = args.socks_port
    if args.upstream:
        cfg["UpstreamProxyURL"] = args.upstream

    if args.mirror:
        theirs = kotlin_keys(args.mirror)
        mine = set(BASE) - {"DataRootDirectory", "LocalSocksProxyPort", "UpstreamProxyURL"}
        drift = (theirs ^ mine) - {"RemoteServerListURL"}  # the stale key the app sent until 1.18.4
        if drift:
            print("MIRROR DRIFT between the bench base config and %s: %s" % (args.mirror, sorted(drift)))
            sys.exit(3)
        kotlin_src = open(args.mirror, encoding="utf-8").read()
        for k in sorted(theirs & mine):
            if k in ("RemoteServerListSignaturePublicKey", "RemoteServerListURLs"):
                continue
            m = re.search(r'json\.put\("%s",\s*([^)]*)\)' % k, kotlin_src)
            if m:
                lit = m.group(1).strip()
                if lit.startswith('"') and lit.endswith('"') and json.loads(lit) != BASE[k]:
                    print("MIRROR VALUE DRIFT on %s: kotlin=%s bench=%r" % (k, lit, BASE[k]))
                    sys.exit(3)
        print("mirror ok: %d keys match %s" % (len(theirs & mine), args.mirror))

    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(cfg, f, indent=1)
    print("config written: %s (%d keys)" % (args.out, len(cfg)))


if __name__ == "__main__":
    main()
