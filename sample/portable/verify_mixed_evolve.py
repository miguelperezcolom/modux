"""Prove that a green service cannot mask a second failure or a mid-run edit."""
import json
from pathlib import Path
import tempfile

from verify_evolve import PROFILES, example, prepare, replace_once


def mixed_example():
    model = replace_once(example("python-fastapi"), "serviceIds: [demo]", "serviceIds: [demo, display]")
    model = replace_once(model, "modules:\n", """- {id: display, name: Display, port: 18102, targetProfile: typescript-fastify, moduleIds: [stock]}
modules:
- {id: stock, name: Stock, boundedContextId: items, main: true}
""")
    model = replace_once(model, "useCaseIds: [format, greet]}", """useCaseIds: [greet]}
- {id: items, name: Items, useCaseIds: [format, again]}""")
    return model + """
- id: again
  name: GreetAgain
  exposedAsRest: true
  publicAccess: true
  inputModelId: person
  outputModelId: greeting
  steps:
  - {id: again-step, name: Respond, type: Custom}
  scenarios:
  - id: another
    name: Greet another person
    when: {name: Sam}
    result: {message: Hello Sam}
"""


def verify(root):
    first = root / "generated/demo/demo-custom/python-fastapi/Greet.py"
    second = root / "generated/display/display-custom/typescript-fastify/GreetAgain.ts"
    original = mixed_example()
    model, evolve = prepare("mixed", root, original, [first, second], 3)
    for profile, hook in [("python-fastapi", first), ("typescript-fastify", second)]:
        _, pending, code = PROFILES[profile]
        hook.write_text(replace_once(hook.read_text(), pending, code))
    evolve("CRITICAL", "PASSED")
    model.write_text(replace_once(original, "Item: {label}!", "Wrong: {label}!"))
    evolve("CRITICAL", "FAILED", "display (typescript-fastify) format/empty-stock: Unexpected HTTP response")
    model.write_text(original)

    # Reproduce an edit after the first service passes. The second hook appends a comment
    # only in this temporary fixture, on its own request, without a timer or a background job.
    comment = "\n# Edited while the second service is running\n"
    edit = f'  appendFileSync({json.dumps(str(first))}, {json.dumps(comment)});'
    second.write_text('import { appendFileSync } from "node:fs";\n'
                      + replace_once(second.read_text(), "  return {message:", edit + "\n  return {message:"))
    evolve("CRITICAL", "FAILED", "Could not confirm unchanged portable sources",
           expected_edit=(first, first.read_text() + comment))


if __name__ == "__main__":
    with tempfile.TemporaryDirectory(prefix="mixed evolve ") as work:
        verify(Path(work).resolve())
