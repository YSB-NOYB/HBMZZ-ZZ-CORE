#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Faggy Agent API harness (Python 3, stdlib only).

Wraps the AstrBot-style /api/v1/chat endpoint plus a small GitHub probe so
the zz-core pipeline can run a real end-to-end round without extra deps.

Key handling: the API key is read from env AGENT_API_KEY (or --key).
Do NOT hardcode it in the repo.

Usage:
  python3 agent_api.py ping                 # minimal round-trip
  python3 agent_api.py round                # full round: ping + github probe
  python3 agent_api.py send "text"          # free-form one-shot message
"""
import argparse
import json
import os
import sys
import time
import urllib.request
import urllib.error

DEFAULT_BASE = "http://152.193.1.65:6185"
DEFAULT_USER = "Buggy"
DEFAULT_SESSION = "79c5e3a8-c7c5-441a-b6ec-e91bd8828a88"
TIMEOUT = 90


def chat(base, key, username, session, message, timeout=TIMEOUT):
    """POST /api/v1/chat, parse the SSE stream, return (reply_text, meta)."""
    body = json.dumps({
        "username": username,
        "message": message,
        "session_id": session,
    }).encode("utf-8")
    req = urllib.request.Request(
        base.rstrip("/") + "/api/v1/chat",
        data=body,
        headers={
            "Content-Type": "application/json",
            "X-API-Key": key,
        },
        method="POST",
    )
    t0 = time.time()
    reply_parts = []
    meta = {"status": "ok", "message_id": None, "ttfb_s": None}
    first_token_at = None
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            for raw in resp:
                line = raw.decode("utf-8", "replace").strip()
                if not line.startswith("data:"):
                    continue  # also skips ": heartbeat" comment lines
                payload = line[len("data:"):].strip()
                if not payload:
                    continue
                try:
                    ev = json.loads(payload)
                except ValueError:
                    continue
                etype = ev.get("type")
                data = ev.get("data")
                if etype == "plain":
                    # Final-answer tokens carry chain_type=null;
                    # chain_type="reasoning" carries the model's thinking
                    # stream and must NOT be mixed into the reply.
                    if ev.get("chain_type") is None and isinstance(data, str):
                        if first_token_at is None:
                            first_token_at = time.time()
                        reply_parts.append(data)
                elif etype == "message_saved" and isinstance(data, dict):
                    if data.get("id") is not None:
                        meta["message_id"] = data.get("id")
                elif etype == "error":
                    meta["status"] = "error"
                    meta["error"] = str(data)[:200]
    except urllib.error.HTTPError as e:
        meta["status"] = "http_%d" % e.code
        meta["error"] = e.read().decode("utf-8", "replace")[:200]
    except Exception as e:  # noqa: BLE001 - report, don't crash the harness
        meta["status"] = "transport_error"
        meta["error"] = repr(e)
    if first_token_at:
        meta["ttfb_s"] = round(first_token_at - t0, 3)
    meta["latency_s"] = round(time.time() - t0, 3)
    return "".join(reply_parts).strip(), meta


def github_probe():
    """Unauthenticated probe of both repos' default branches (public read)."""
    out = {}
    for repo in ("HBMZZ-RBMK-SIM", "HBMZZ-ZZ-CORE"):
        url = "https://api.github.com/repos/YSB-NOYB/%s/commits?per_page=1" % repo
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "zz-core-harness"})
            with urllib.request.urlopen(req, timeout=20) as resp:
                commits = json.loads(resp.read().decode("utf-8"))
            out[repo] = commits[0]["sha"][:7] if commits else "EMPTY"
        except Exception as e:  # noqa: BLE001
            out[repo] = "PROBE_FAIL:%s" % type(e).__name__
    return out


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("cmd", choices=["ping", "round", "send"])
    ap.add_argument("text", nargs="?", default=None)
    ap.add_argument("--base", default=os.environ.get("AGENT_API_BASE", DEFAULT_BASE))
    ap.add_argument("--key", default=os.environ.get("AGENT_API_KEY"))
    ap.add_argument("--user", default=DEFAULT_USER)
    ap.add_argument("--session", default=DEFAULT_SESSION)
    args = ap.parse_args()

    if args.cmd != "ping" and not args.key and not os.environ.get("AGENT_API_KEY"):
        # ping still needs the key; fail early with a clear message
        pass
    key = args.key or os.environ.get("AGENT_API_KEY", "")
    if not key:
        print("FAIL: no API key. Set AGENT_API_KEY or pass --key.", file=sys.stderr)
        sys.exit(2)

    if args.cmd == "send":
        if not args.text:
            print("FAIL: send needs text", file=sys.stderr)
            sys.exit(2)
        reply, meta = chat(args.base, key, args.user, args.session, args.text)
        print(json.dumps({"reply": reply[:2000], "meta": meta}, ensure_ascii=False, indent=2))
        sys.exit(0 if meta["status"] == "ok" else 1)

    if args.cmd == "ping":
        reply, meta = chat(args.base, key, args.user, args.session,
                           "ping，请只回复 pong")
        ok = meta["status"] == "ok" and "pong" in reply.lower()
        print(json.dumps({"check": "ping", "pass": ok, "reply": reply[:200],
                          "meta": meta}, ensure_ascii=False, indent=2))
        sys.exit(0 if ok else 1)

    # round: chat round-trip + public GitHub probe, one summary line each
    print("== agent_api round @ %s" % args.base)
    reply, meta = chat(args.base, key, args.user, args.session,
                       "链路测试：请只回复 pong")
    chat_ok = meta["status"] == "ok" and "pong" in reply.lower()
    print("chat     : %s (msg_id=%s, latency=%ss, ttfb=%ss)" % (
        "PASS" if chat_ok else "FAIL: " + str(meta.get("error", reply[:80])),
        meta.get("message_id"), meta.get("latency_s"), meta.get("ttfb_s")))

    repos = github_probe()
    sim_ok = repos.get("HBMZZ-RBMK-SIM") == "1c0b905"
    print("github   : RBMK-SIM@%s %s | ZZ-CORE@%s %s" % (
        repos.get("HBMZZ-RBMK-SIM"), "PASS" if sim_ok else "CHECK",
        repos.get("HBMZZ-ZZ-CORE"),
        "PASS" if repos.get("HBMZZ-ZZ-CORE") == "6491224" else "CHECK"))

    all_ok = chat_ok and sim_ok
    print("round    : %s" % ("PASS" if all_ok else "FAIL"))
    sys.exit(0 if all_ok else 1)


if __name__ == "__main__":
    main()