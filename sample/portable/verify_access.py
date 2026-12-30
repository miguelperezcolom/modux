"""Generate and run the same gateway authorization contract on all six portable HTTP profiles."""
import json
import os
from pathlib import Path
import shutil
import socket
import subprocess
import sys
import tempfile
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import rsa
import jwt

from verify import HERE, PROFILES, build

ISSUER = "https://gateway.example.test"
AUDIENCE = "sales"
CATALOG = {"sales": {"v": 2, "bits": ["orders.view", None, "orders.cancel"]}}


def generate(root, profile):
    shutil.copy(HERE / "pom.xml", root)
    model = (HERE / "model-driven-store.yaml").read_text().replace("java-quarkus", profile)
    model = model.replace("label", "store").replace("publicAccess: true",
        'publicAccess: false\n  allowedScopes: ["modux-access:sales:orders.cancel:store"]', 1)
    model = model.replace("publicAccess: true",
        'publicAccess: false\n  allowedScopes: ["modux-access:sales:orders.view:*"]')
    model = model.replace("name: count,", "name: count, piiClassification: SENSITIVE,")
    model = model.replace("name: total,", "name: total, piiClassification: SENSITIVE,")
    (root / "model-driven-store.yaml").write_text(model)
    version = os.getenv("MODUX_TEST_VERSION")
    plugin = f"io.mateu.modux:modux-maven-plugin:{version}" if version else "modux"
    subprocess.run(["mvn", "-B", "-ntp", plugin + ":generate"], cwd=root, check=True)
    service = root / "generated/demo"
    spec = json.loads((service / "openapi.json").read_text())
    for path in spec["paths"].values():
        operation = path["post"]
        assert operation["security"] == [{"gateway": []}]
        assert {"401", "403"} <= operation["responses"].keys()
    assert spec["paths"]["/v1/format"]["post"]["x-modux-access"]["scopeField"] == "store"
    return service


def cases(key):
    now = int(time.time())

    def token(grants, **overrides):
        claims = dict(iss=ISSUER, aud=[AUDIENCE], sub="employee", iat=now, exp=now + 900,
                      perm={"sales": {"v": 2, **grants}})
        claims.update(overrides)
        return jwt.encode(claims, key, algorithm="RS256")

    palma = token({"store:palma": "BA"})
    both = token({"*": "AQ", "store:madrid": "BA"})
    global_cancel = token({"*": "BA"})
    yield None, "store:palma", 401
    yield palma, "store:palma", 200
    yield palma, "store:madrid", 403
    yield both, "store:madrid", 200
    yield both, "store:palma", 403
    yield global_cancel, "store:madrid", 200
    yield global_cancel, "*", 403
    yield global_cancel, "palma", 403
    yield token({"*": "Ag"}), "store:palma", 403  # retired position
    yield token({"*": "invalid!"}), "store:palma", 403
    yield token({"*": "BA", "v": 0}), "store:palma", 403
    yield token({}, perm={}), "store:palma", 403
    yield token({}, exp=now - 1), "store:palma", 401
    yield token({}, aud="inventory"), "store:palma", 401
    yield token({}, iss="https://other.example.test"), "store:palma", 401
    yield token({}, nbf=now + 600), "store:palma", 401
    yield token({}, iat=now + 600), "store:palma", 401
    yield token({"*": "BA"}, aud=AUDIENCE), "store:palma", 200
    yield token({"*": "BA"}, aud=[AUDIENCE + "/"]), "store:palma", 401
    yield token({"*": "BA"}, sub="   "), "store:palma", 401
    yield token({"*": "BA", "v": True}), "store:palma", 403
    yield token({"*": "BA=="}), "store:palma", 403
    yield token({"*": "BB"}), "store:palma", 403
    yield token({}, sub=""), "store:palma", 401
    yield token({"store:palma": "BQ"}), None, 403  # global-only custom operation
    yield both, None, 501  # authorized, hook pending


def check(profile, root, key, other):
    service = generate(root, profile)
    cmd = build(profile, service)
    # Issue fixtures after each build so a cold dependency cache cannot expire the tokens.
    matrix = list(cases(key))
    matrix.append((next(case[0] for case in cases(other) if case[2] == 200), "store:palma", 401))
    public = root / "public.pem"
    public.write_bytes(key.public_key().public_bytes(serialization.Encoding.PEM,
                                                     serialization.PublicFormat.SubjectPublicKeyInfo))
    catalog = root / "permissions.json"
    catalog.write_text(json.dumps(CATALOG))
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    env = dict(os.environ, PORT=str(port), MODUX_PUBLIC_KEY=str(public), MODUX_PERMISSIONS=str(catalog),
               MODUX_ISSUER=ISSUER, MODUX_AUDIENCE=AUDIENCE)
    server = subprocess.Popen(cmd, cwd=service, env=env)
    try:
        for index, (token, store, expected) in enumerate(matrix):
            payload = {"name": "Ana"} if store is None else {"store": store, "active": True, "count": 2}
            path = "greet" if store is None else "format"
            headers = {"Content-Type": "application/json"}
            if token:
                headers["Authorization"] = "Bearer " + token
            req = Request(f"http://127.0.0.1:{port}/v1/{path}", json.dumps(payload).encode(), headers)
            for _ in range(150):
                if server.poll() is not None:
                    raise RuntimeError(profile + " failed to start")
                try:
                    with urlopen(req, timeout=5) as response:
                        status, body = response.status, json.load(response)
                        assert response.headers.get("Cache-Control") == "no-store", profile
                except HTTPError as error:
                    status, body = error.code, json.loads(error.read() or b"null")
                    assert error.headers.get("Cache-Control") == "no-store", profile
                    if status == 401:
                        assert error.headers["WWW-Authenticate"] == "Bearer"
                except URLError:
                    if index:
                        raise
                    time.sleep(.1)
                    continue
                break
            else:
                raise TimeoutError(profile)
            assert status == expected, (profile, index, status, expected, body)
            if status == 200:
                assert body == {"title": "Item: " + store + "!", "total": 2, "enabled": True}
            if status in (401, 403):
                assert body == {"detail": "Authentication required" if status == 401 else "Permission denied"}
    finally:
        server.terminate()
        server.wait(timeout=10)
    catalog.write_text(json.dumps({"sales": {"v": 2, "bits": ["orders.view", "orders.cancel", "orders.cancel"]}}))
    failed = subprocess.run(cmd, cwd=service, env=env, timeout=30,
                            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    if failed.returncode == 0:
        raise AssertionError(profile + " accepted ambiguous permissions")
    print(f"PASS {profile}: {len(matrix)} access decisions, ambiguous catalog rejected", flush=True)


if __name__ == "__main__":
    signing_key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    other = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    if set(sys.argv[1:]) - PROFILES.keys():
        raise SystemExit("Unknown profile")
    for target in sys.argv[1:] or PROFILES:
        with tempfile.TemporaryDirectory() as work:
            check(target, Path(work), signing_key, other)
