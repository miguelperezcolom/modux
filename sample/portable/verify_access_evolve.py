"""Exercise both a scoped and a global grant under Evolve without any external identity provider."""
from pathlib import Path
import tempfile

from verify_evolve import PROFILES, example, prepare, replace_once


def verify(profile, root):
    original = example(profile).replace('Café', 'store:palma')
    original = original.replace('publicAccess: true',
        'publicAccess: false\n  allowedScopes: ["modux-access:sales:orders.cancel:label"]', 1)
    original = replace_once(original, 'publicAccess: true',
        'publicAccess: false\n  allowedScopes: ["modux-access:sales:orders.view:*"]')
    filename, pending, code = PROFILES[profile]
    hook = root / "generated/demo/demo-custom" / ("rust" if profile == "rust-axum" else profile) / filename
    model, evolve = prepare(profile, root, original, [hook], 2)
    hook.write_text(replace_once(hook.read_text(), pending, code))
    evolve("COORDINATED", "PASSED")
    model.write_text(original.replace("store:palma", "store:madrid"))
    evolve("CRITICAL", "PASSED")
    evidence = (root / "target/modux-evolve.json").read_text()
    if "protected scenarios: 2," not in evidence or "store:madrid" in evidence:
        raise AssertionError("Expected two verified operations without scenario data in the report")


if __name__ == "__main__":
    for target in PROFILES:
        with tempfile.TemporaryDirectory(prefix="portable access ") as work:
            verify(target, Path(work).resolve())
