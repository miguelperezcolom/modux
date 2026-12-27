"""Run intentionally defective hooks only in disposable generated services."""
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

from verify import HERE, PROFILES, build, matches

GOOD = {"title": "", "total": -2147483648, "enabled": False}
INVALID = {
    "missing": {"title": "private", "enabled": True},
    "extra": {**GOOD, "debug": "private"},
    "array": [GOOD],
    "wrong-string": {**GOOD, "title": 1},
    "null-string": {**GOOD, "title": None},
    "null-int": {**GOOD, "total": None},
    "null-bool": {**GOOD, "enabled": None},
    "bool-as-int": {**GOOD, "total": True},
    "int-as-bool": {**GOOD, "enabled": 1},
    "numeric-text": {**GOOD, "total": "1"},
    "fraction": {**GOOD, "total": 1.5},
    "overflow": {**GOOD, "total": 2147483648},
    "underflow": {**GOOD, "total": -2147483649},
}


def defect(profile):
    # Statically typed hooks cannot return absent or mistyped fields. Java and
    # C# can still supply null strings. Every runtime can throw or unwind.
    if profile.startswith("java-"):
        return '''return switch (request.name()) {
            case "pending" -> null;
            case "throw" -> throw new IllegalStateException("private");
            default -> new App.GreetResponse(request.name().equals("valid") ? "" : null, Integer.MIN_VALUE, false);
        };'''
    if profile == "csharp-aspnetcore":
        return '''=> request.name switch {
        "pending" => null,
        "throw" => throw new Exception("private"),
        _ => new GreetResponse(request.name == "valid" ? "" : null!, int.MinValue, false)
    };'''
    if profile == "rust-axum":
        return '''    match _request.field_name.as_str() {
        "pending" => None,
        "throw" => panic!("private"),
        _ => Some(GreetResponse { field_title: String::new(), field_total: i32::MIN, field_enabled: false }),
    }'''
    cases = {**INVALID, "valid": GOOD, "pending": None}
    if profile == "python-fastapi":
        return f'''if request["name"] == "throw":
        raise RuntimeError("private")
    return {cases!r}[request["name"]]'''
    return f'''if (request.name === "throw") throw new Error("private");
  const cases: Record<string, unknown> = {json.dumps(cases)};
  return cases[request.name] as GreetResponse | null;'''


def verify_outputs(profile, root):
    shutil.copy(HERE / "pom.xml", root)
    model = root / "model-driven-store.yaml"
    model.write_text((HERE / model.name).read_text().replace("java-quarkus", profile)
                     .replace("outputModelId: greeting", "outputModelId: summary"))
    env = os.environ.copy()
    for package in ("api", "code", "file", "main", "parser", "tree", "util"):
        env["MAVEN_OPTS"] = env.get("MAVEN_OPTS", "") + f" --add-exports=jdk.compiler/com.sun.tools.javac.{package}=ALL-UNNAMED"
    subprocess.run(["mvn", "-B", "modux:generate"], cwd=root, env=env, check=True)
    service = root / "generated/demo"
    filename, pending, _ = PROFILES[profile]
    hook = service / "demo-custom" / ("rust" if profile == "rust-axum" else profile) / filename
    source = hook.read_text()
    if source.count(pending) != 1:
        raise AssertionError(f"Unexpected scaffold: {hook}")
    hook.write_text(source.replace(pending, defect(profile)))
    responses = json.loads((service / "openapi.json").read_text())["paths"]["/v1/greet"]["post"]["responses"]
    command = build(profile, service)
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    server = subprocess.Popen(command, cwd=service, env=dict(os.environ, PORT=str(port)))

    def check(name, expected):
        request = Request(f"http://127.0.0.1:{port}/v1/greet", json.dumps({"name": name}).encode(),
                          {"Content-Type": "application/json"})
        try:
            with urlopen(request, timeout=5) as response:
                status, body = response.status, response.read()
                assert response.headers.get("Cache-Control") == "no-store", profile
        except HTTPError as error:
            status, body = error.code, error.read()
            assert error.headers.get("Cache-Control") == "no-store", profile
        if status != expected or str(status) not in responses:
            raise AssertionError((profile, name, status, body))
        if status == 500 and json.loads(body) != {"detail": "Invalid custom response"}:
            raise AssertionError((profile, name, body))
        if status == 200 and (not matches(json.loads(body), responses["200"]) or json.loads(body) != GOOD):
            raise AssertionError((profile, name, body))

    try:
        for _ in range(300):
            if server.poll() is not None:
                raise RuntimeError(f"{profile} exited before readiness")
            try:
                check("pending", 501)
                break
            except URLError:
                time.sleep(.1)
        else:
            raise TimeoutError(profile)
        check("throw", 500)
        if profile in ("python-fastapi", "typescript-fastify"):
            for name in INVALID:
                check(name, 500)
        elif profile != "rust-axum":
            check("null-string", 500)
        check("valid", 200)
        print(f"PASS {profile}: pending, defective and valid custom results", flush=True)
    finally:
        server.terminate()
        try:
            server.wait(timeout=10)
        except subprocess.TimeoutExpired:
            server.kill()
            server.wait()


if __name__ == "__main__":
    for target in sys.argv[1:] or PROFILES:
        with tempfile.TemporaryDirectory() as work:
            verify_outputs(target, Path(work))
