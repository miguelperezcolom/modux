"""Film the existing access test, preserving only its public input model and decisions."""
from pathlib import Path
import sys
import tempfile

here = Path(__file__).resolve().parent
sys.path.insert(0, str(here.parents[3] / "sample/portable"))
import verify_access as test

real = here / "real"
real.mkdir(exist_ok=True)
original = test.urlopen
rows = []


def observe(req, **options):
    try:
        result = original(req, **options)
        status = result.status
    except test.HTTPError as error:
        status = error.code
        raise
    finally:
        if "status" in locals():
            body = test.json.loads(req.data)
            rows.append(f'{req.selector:14} {body.get("store", "global only"):16} {status}')
    return result


test.urlopen = observe
key = test.rsa.generate_private_key(public_exponent=65537, key_size=2048)
matrix = list(test.cases(key))
for profile in ("python-fastapi", "typescript-fastify"):
    with tempfile.TemporaryDirectory() as work:
        root = Path(work)
        rows.clear()
        test.check(profile, root, key, matrix)
        assert len(rows) == len(matrix)
        if profile == "python-fastapi":
            (real / "model.yaml").write_text((root / "model-driven-store.yaml").read_text())
            (real / "openapi.json").write_text((root / "generated/demo/openapi.json").read_text())
            first = rows.copy()
        else:
            assert first == rows
        for line in rows[:6]:
            print(profile.ljust(20), line)
