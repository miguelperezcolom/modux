"""Film a request before and after the sample runner implements its disposable hook."""
import json
import os
from pathlib import Path
import shutil
import socket
import subprocess
import sys
import tempfile
import time
from urllib.error import HTTPError
from urllib.request import Request, urlopen

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[3] / "sample/portable"))
import verify


def capture(profile, service, phase):
    command = verify.build(profile, service)
    hook = service / "demo-custom" / profile / "Greet.py"
    (HERE / "real" / f"{phase}.py").write_bytes(hook.read_bytes())
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    server = subprocess.Popen(command, cwd=service, env=dict(os.environ, PORT=str(port)),
                              stdout=subprocess.DEVNULL)
    try:
        for _ in range(150):
            if server.poll() is not None:
                raise RuntimeError("Service stopped before readiness")
            try:
                with socket.create_connection(("127.0.0.1", port), timeout=1):
                    break
            except OSError:
                time.sleep(.1)
        else:
            raise TimeoutError(profile)
        paths = json.loads((service / "openapi.json").read_text())["paths"]
        lines = []
        for route, data, expected in [
            ("format", dict(label="Coffee", count=2, active=True), 200),
            ("greet", dict(name="\u00a0"), 400),
            ("greet", dict(name="Ana"), 501 if phase == "before" else 200),
        ]:
            payload = json.dumps(data)
            path = f"/v1/{route}"
            request = Request(f"http://127.0.0.1:{port}{path}", payload.encode(), {"Content-Type": "application/json"})
            try:
                with urlopen(request, timeout=5) as response:
                    status, body = response.status, response.read()
            except HTTPError as error:
                status, body = error.code, error.read()
            operation = paths[path]["post"]
            if status != expected or str(status) not in operation["responses"]:
                raise AssertionError((phase, path, status, body))
            if verify.matches(data, operation["requestBody"]) != (status != 400):
                raise AssertionError((phase, path, payload))
            if status == 200 and not verify.matches(json.loads(body), operation["responses"]["200"]):
                raise AssertionError((phase, path, body))
            lines.extend([f"POST {path}  {payload}", f"{status}  {body.decode()}"])
        (HERE / "real" / f"{phase}.txt").write_text("\n".join(lines) + "\n")
    finally:
        server.terminate()
        try:
            server.wait(timeout=10)
        except subprocess.TimeoutExpired:
            server.kill()
            server.wait()


def record(root):
    profile = "python-fastapi"
    filename, pending, code = verify.PROFILES[profile]
    shutil.copy(verify.HERE / "pom.xml", root)
    model = root / "model-driven-store.yaml"
    model.write_text((verify.HERE / model.name).read_text().replace("java-quarkus", profile))
    service = root / "generated/demo"
    env = os.environ.copy()
    for package in ("api", "code", "file", "main", "parser", "tree", "util"):
        env["MAVEN_OPTS"] = env.get("MAVEN_OPTS", "") + f" --add-exports=jdk.compiler/com.sun.tools.javac.{package}=ALL-UNNAMED"

    def generate():
        subprocess.run(["mvn", "-B", "modux:generate"], cwd=root, env=env, check=True)

    generate()
    capture(profile, service, "before")
    hook = service / "demo-custom" / profile / filename
    implementation = hook.read_text().replace(pending, code)
    hook.write_text(implementation)
    model.write_text(model.read_text().replace("Item: {label}", "New: {label}"))
    for _ in range(2):
        generate()
        if hook.read_text() != implementation:
            raise AssertionError("Regeneration overwrote Greet")
    capture(profile, service, "after")


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as work:
        record(Path(work))
