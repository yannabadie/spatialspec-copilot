#!/usr/bin/env python3
"""Relay the debug APK's Copilot requests to Gemini 4 Neon through host ADC."""

import argparse
import json
import os
import re
import secrets
import signal
import subprocess
import time
from http.server import BaseHTTPRequestHandler, HTTPServer

import google.auth
from google.auth.exceptions import GoogleAuthError
from google.auth.transport.requests import AuthorizedSession
from requests import RequestException


PACKAGE = "com.yannabadie.spatialspeccopilot"
DEVICE_PORT = "tcp:18765"
TOKEN_FILE = "no_backup/copilot-relay-token"
MODEL = "gemini-4-neon"
MAX_BODY_BYTES = 16_384


class GeminiRelay(BaseHTTPRequestHandler):
    def setup(self):
        super().setup()
        self.connection.settimeout(4)

    def log_message(self, *_):
        pass  # Keep headers, prompts and provider error bodies out of the terminal.

    def do_POST(self):
        relay = self.server
        if self.path != "/generate":
            self.reply(404)
            return
        authorization = self.headers.get("Authorization", "").encode("utf-8")
        if not secrets.compare_digest(authorization, relay.authorization):
            self.reply(401)
            return
        if relay.remaining == 0:
            self.reply(429)
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if not 0 < length <= MAX_BODY_BYTES:
                self.reply(413)
                return
            data = json.loads(self.rfile.read(length))
            contents = data["contents"]
            [message] = contents
            [part] = message["parts"]
            prompt = part["text"]
            if not isinstance(prompt, str) or not prompt:
                raise ValueError("missing text")
        except (KeyError, TypeError, ValueError, TimeoutError):
            self.reply(400)
            return

        relay.remaining -= 1
        started = time.monotonic()
        try:
            response = relay.session.post(
                relay.url,
                json={
                    "contents": [{"role": "user", "parts": [{"text": prompt}]}],
                    "generationConfig": {
                        "responseMimeType": "application/json",
                        "thinkingConfig": {"thinkingLevel": "LOW"},
                        "maxOutputTokens": 2_048,
                    },
                },
                timeout=(3, 16),
                allow_redirects=False,
            )
            response_body = response.json()
        except (RequestException, ValueError, GoogleAuthError) as error:
            print(f"Gemini relay failed ({type(error).__name__})", flush=True)
            self.reply(502)
            return
        if not isinstance(response_body, dict):
            self.reply(502)
            return
        elapsed_ms = round((time.monotonic() - started) * 1_000)
        usage = response_body.get("usageMetadata", {})
        print(
            f"{MODEL} HTTP {response.status_code} {elapsed_ms}ms "
            f"tokens={usage.get('totalTokenCount', 0)} calls_left={relay.remaining}",
            flush=True,
        )
        if not response.ok or response_body.get("modelVersion") != MODEL:
            self.reply(502)
            return
        self.reply(200, response.content)

    def reply(self, status, body=b"{}"):
        try:
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            pass


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="ADB serial of the dedicated demo emulator")
    parser.add_argument("--calls", type=int, choices=range(1, 11), default=5, help="Maximum Vertex requests")
    args = parser.parse_args()
    project = os.environ.get("GOOGLE_CLOUD_PROJECT", "")
    if not re.fullmatch(r"[a-z][a-z0-9-]{4,29}", project) or os.environ.get("GOOGLE_CLOUD_LOCATION") != "global":
        parser.error("Set an approved Vertex AI project and GOOGLE_CLOUD_LOCATION=global")

    adb = [os.environ.get("ADB_BIN", "adb"), "-s", args.serial]
    token = secrets.token_urlsafe(32)
    credentials, _ = google.auth.default(scopes=["https://www.googleapis.com/auth/cloud-platform"])

    def stop(*_):
        raise KeyboardInterrupt

    signal.signal(signal.SIGTERM, stop)
    with AuthorizedSession(credentials) as session, HTTPServer(("127.0.0.1", 0), GeminiRelay) as relay:
        relay.authorization = f"Bearer {token}".encode("ascii")
        relay.remaining = args.calls
        relay.session = session
        relay.url = (f"https://aiplatform.googleapis.com/v1/projects/{project}/locations/global/"
                     f"publishers/google/models/{MODEL}:generateContent")
        host_port = f"tcp:{relay.server_port}"
        subprocess.run([*adb, "reverse", "--no-rebind", DEVICE_PORT, host_port], check=True, timeout=8)
        try:
            subprocess.run(
                [*adb, "shell", "-T", f"run-as {PACKAGE} sh -c 'umask 077; mkdir -p no_backup && "
                 f"cat > {TOKEN_FILE}.tmp && mv {TOKEN_FILE}.tmp {TOKEN_FILE}'"],
                input=token.encode("ascii"), check=True, timeout=8,
            )
            print(f"Relay ready for {MODEL} ({args.calls} calls)", flush=True)
            relay.serve_forever()
        except KeyboardInterrupt:
            pass
        finally:
            subprocess.run([*adb, "reverse", "--remove", DEVICE_PORT], check=False, timeout=8)
            subprocess.run(
                [*adb, "shell", "run-as", PACKAGE, "rm", "-f", TOKEN_FILE, f"{TOKEN_FILE}.tmp"],
                check=False, timeout=8,
            )


if __name__ == "__main__":
    main()
