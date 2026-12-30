"""Compare generated Spring Boot with local,modux-strict-json with the portable profiles over HTTP."""
from contextlib import contextmanager
import json
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time
from urllib.error import HTTPError
from urllib.request import build_opener, ProxyHandler, Request


def cases(implemented):
    good = {"label": "Café", "count": 0, "active": False}
    for data in [good, dict(good, label="  🌿  ", count=-2147483648, active=True),
                 dict(good, label='a"b', count=2147483647)]:
        yield "format", data, 200, {
            "title": ("New: " if implemented else "Item: ") + data["label"] + "!",
            "total": data["count"], "enabled": data["active"]}
    for delta in [{"label": ""}, {"label": " \t"}, {"label": 3}, {"label": True},
                  {"count": None}, {"count": "1"}, {"count": 1.5}, {"count": True},
                  {"count": 2147483648}, {"active": 0}, {"active": "false"}, {"extra": True}]:
        yield "format", {**good, **delta}, 400, None
    for missing in good:
        yield "format", {k: v for k, v in good.items() if k != missing}, 400, None
    if implemented:
        for name in ("Ada", "Zoë 🌿"):
            yield "greet", {"name": name}, 200, {"message": "Hello " + name}


def capture(port, implemented):
    results = []
    client = build_opener(ProxyHandler({}))
    for route, data, status, expected in cases(implemented):
        request = Request(f"http://127.0.0.1:{port}/v1/{route}", json.dumps(data).encode(),
                          {"Content-Type": "application/json"})
        try:
            with client.open(request, timeout=10) as response:
                actual, body = response.status, json.load(response)
        except HTTPError as error:
            actual, body = error.code, None
            error.close()
        if actual != status or json.dumps(body, sort_keys=True) != json.dumps(expected, sort_keys=True):
            raise AssertionError(("Spring reference", route, data, actual, body))
        results.append((route, data, actual, body))
    return results


@contextmanager
def serve(service, log):
    subprocess.run(["mvn", "-B", "-ntp", "clean", "package", "-DskipTests"], cwd=service,
                   timeout=360, check=True)
    jar, = (service / "demo-app/target").glob("demo-app-*.jar")
    with log.open("w") as stream:
        process = subprocess.Popen(["java", "-jar", str(jar), "--spring.profiles.active=local,modux-strict-json",
                                    "--server.address=127.0.0.1", "--server.port=0"], cwd=service,
                                   stdout=stream, stderr=subprocess.STDOUT)
        try:
            for _ in range(600):
                if process.poll() is not None:
                    raise RuntimeError("Generated Spring Boot service stopped before readiness")
                text = log.read_text(errors="replace")
                match = re.search(r"Tomcat started on port (\d+)", text)
                if match and "Started DemoApplication in " in text:
                    yield int(match[1])
                    return
                time.sleep(.2)
            raise TimeoutError("Spring Boot startup")
        finally:
            process.terminate()
            try:
                process.wait(timeout=15)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()


def reference(here, generate_goal):
    with tempfile.TemporaryDirectory(prefix="spring-reference-") as directory:
        root = Path(directory).resolve()
        shutil.copy(here / "pom.xml", root)
        model = root / "model-driven-store.yaml"
        source = (here / model.name).read_text()
        if source.count("targetProfile: java-quarkus") != 1:
            raise AssertionError("Unexpected portable sample")
        model.write_text(source.replace("targetProfile: java-quarkus", "targetProfile: java-spring-boot"))
        service = root / "generated/demo"
        generate = ["mvn", "-B", "-N", "-ntp", generate_goal]
        subprocess.run(generate, cwd=root, timeout=180, check=True)
        with serve(service, root / "before.log") as port:
            before = capture(port, False)
        hook, = (service / "demo-custom").rglob("DefaultGreetSteps.java")
        code, count = re.subn(r'throw new UnsupportedOperationException\([^;]+?\);',
                              'return new GreetResult("Hello " + command.name());', hook.read_text())
        if count != 1:
            raise AssertionError("Spring hook scaffold changed")
        hook.write_text(code)
        model.write_text(model.read_text().replace("Item: {label}", "New: {label}"))
        subprocess.run(generate, cwd=root, timeout=180, check=True)
        if hook.read_text() != code:
            raise AssertionError("Spring custom hook overwritten")
        with serve(service, root / "after.log") as port:
            after = capture(port, True)
        print(f"PASS generated Spring Boot reference: {len(before) + len(after)} checks", flush=True)
        return before, after
