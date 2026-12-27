"""Generate each runtime in a fresh copy. Only disposable custom files are edited."""
import json
import os
import re
from pathlib import Path
import shutil
import socket
import subprocess
import sys
import tempfile
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

HERE = Path(__file__).resolve().parent
JAVA = ("app/GreetHook.java", "return null;", 'return new App.GreetResponse("Hello " + request.name());')
PROFILES = {
    "java-quarkus": JAVA,
    "java-micronaut": JAVA,
    "csharp-aspnetcore": ("Greet.cs", "=> null;", '=> new GreetResponse("Hello " + request.name);'),
    "rust-axum": ("Greet.rs", "    None", '    Some(GreetResponse { field_message: format!("Hello {}", _request.field_name) })'),
    "python-fastapi": ("Greet.py", "return None", 'return {"message": "Hello " + request["name"]}'),
    "typescript-fastify": ("Greet.ts", "return null;", 'return {message: "Hello " + request.name};'),
}


def build(profile, service):
    def run(*cmd):
        subprocess.run(cmd, check=True, cwd=service)
    if profile.startswith("java-"):
        run("mvn", "-B", "clean", "package")
        return ["java", "-jar", "target/" + ("service.jar" if profile == "java-micronaut" else "quarkus-app/quarkus-run.jar")]
    if profile == "csharp-aspnetcore":
        run("dotnet", "build")
        return ["dotnet", "bin/Debug/net10.0/Service.dll"]
    if profile == "rust-axum":
        run("cargo", "build")
        return [str(Path(os.getenv("CARGO_TARGET_DIR", service / "target")) / "debug/modux-demo")]
    if profile == "python-fastapi":
        python = os.getenv("PORTABLE_PYTHON")
        if not python:
            python = str(service / ".venv/bin/python")
            if not Path(python).exists():
                run(sys.executable, "-m", "venv", ".venv")
                run(python, "-m", "pip", "install", "-r", "requirements.txt")
        return [python, "main.py"]
    run("npm", "install", "--ignore-scripts", "--no-audit", "--no-fund")
    run("npm", "run", "build")
    return ["node", "dist/main.js"]


def matches(body, definition):
    """Check the closed scalar subset emitted for this sample."""
    schema = definition["content"]["application/json"]["schema"]
    properties = schema["properties"]
    if schema["type"] != "object" or schema["additionalProperties"] or set(schema["required"]) != set(properties):
        raise AssertionError(schema)
    if type(body) is not dict or body.keys() != properties.keys():
        return False
    for name, field in properties.items():
        value = body[name]
        if type(value) is not {"string": str, "integer": int, "boolean": bool}[field["type"]]:
            return False
        if type(value) is int and not field["minimum"] <= value <= field["maximum"]:
            return False
        if "pattern" in field and not re.search(field["pattern"], value):
            return False
    return True


def exercise(profile, service, implemented):
    paths = json.loads((service / "openapi.json").read_text())["paths"]
    command = build(profile, service)
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    server = subprocess.Popen(command, cwd=service, env=dict(os.environ, PORT=str(port)))
    def check(route, data, status, expected=None):
        operation = paths[f"/v1/{route}"]["post"]
        if operation["security"] != [] or not operation["requestBody"]["required"]:
            raise AssertionError(operation)
        if matches(data, operation["requestBody"]) != (status != 400):
            raise AssertionError(("OpenAPI request mismatch", profile, route, data))
        request = Request(f"http://127.0.0.1:{port}/v1/{route}", json.dumps(data).encode(), {"Content-Type": "application/json"})
        try:
            with urlopen(request, timeout=5) as response:
                actual, body = response.status, response.read()
        except HTTPError as error:
            actual, body = error.code, error.read()
        response_spec = operation["responses"][str(actual)]
        if actual == 200 and not matches(json.loads(body), response_spec):
            raise AssertionError(("OpenAPI response mismatch", profile, route, body))
        if actual != status or (expected is not None and json.loads(body) != expected):
            raise AssertionError((profile, route, data, status, actual, body))
    try:
        for _ in range(300):
            if server.poll() is not None:
                raise RuntimeError(f"{profile} exited before readiness")
            try:
                check("greet", {}, 400)
                break
            except URLError:
                time.sleep(.1)
        else:
            raise TimeoutError(profile)
        good = {"label": "Café", "count": 0, "active": False}
        check("format", good, 200, {"title": ("New: " if implemented else "Item: ") + "Café!", "total": 0, "enabled": False})
        for bound in (-2147483648, 2147483647):
            check("format", {**good, "count": bound, "active": True}, 200,
                  {"title": ("New: " if implemented else "Item: ") + "Café!", "total": bound, "enabled": True})
        for invalid in [{"label": " "}, {"label": None}, {"count": "1"}, {"count": 2147483648},
                        {"count": -2147483649}, {"count": True}, {"active": 0}, {"unexpected": True}]:
            check("format", {**good, **invalid}, 400)
        check("greet", {"name": "Ana"}, 200 if implemented else 501, {"message": "Hello Ana"} if implemented else None)
    finally:
        server.terminate()
        try:
            server.wait(timeout=10)
        except subprocess.TimeoutExpired:
            server.kill()
            server.wait()


def verify(profile, root):
    filename, pending, code = PROFILES[profile]
    shutil.copy(HERE / "pom.xml", root)
    model = root / "model-driven-store.yaml"
    model.write_text((HERE / model.name).read_text().replace("java-quarkus", profile))
    service = root / "generated/demo"
    hook = service / "demo-custom" / ("rust" if profile == "rust-axum" else profile) / filename
    env = os.environ.copy()
    for package in ("api", "code", "file", "main", "parser", "tree", "util"):
        env["MAVEN_OPTS"] = env.get("MAVEN_OPTS", "") + f" --add-exports=jdk.compiler/com.sun.tools.javac.{package}=ALL-UNNAMED"
    for implemented in (False, True):
        subprocess.run(["mvn", "-B", "modux:generate"], cwd=root, env=env, check=True)
        if implemented and hook.read_bytes() != edited:
            raise AssertionError(f"Lost custom implementation: {profile}")
        exercise(profile, service, implemented)
        if not implemented:
            if pending not in hook.read_text():
                raise AssertionError(f"Unexpected scaffold: {hook}")
            hook.write_text(hook.read_text().replace(pending, code))
            edited = hook.read_bytes()
            model.write_text(model.read_text().replace("Item: {label}", "New: {label}"))
    print(f"PASS {profile}: 26 HTTP and OpenAPI checks and custom source preservation", flush=True)


if __name__ == "__main__":
    for target in sys.argv[1:] or PROFILES:
        with tempfile.TemporaryDirectory() as work:
            verify(target, Path(work))
