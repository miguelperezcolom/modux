"""Regression tests for the portable model inventory gate."""
import contextlib
import io
import json
from pathlib import Path
import tempfile
import unittest
from defusedxml import ElementTree
from unittest.mock import patch

import inventory


class CandidateVersions(unittest.TestCase):
    def test_examples_follow_the_candidate_artifacts(self):
        here = Path(__file__).resolve().parent
        root = here.parents[1]
        ns = {"m": "http://maven.apache.org/POM/4.0.0"}

        def version(pom, path="m:version"):
            value = ElementTree.parse(pom).findtext(path, namespaces=ns)
            self.assertTrue(value, f"Missing candidate version in {pom}")
            return value

        expected = version(root / "model-driven-generator/pom.xml")
        self.assertEqual(expected, version(root / "plugin/pom.xml"))
        self.assertEqual(expected, version(here / "pom.xml",
                         "m:build/m:plugins/m:plugin[m:artifactId='modux-maven-plugin']/m:version"))
        for example in here.glob("*/pom.xml"):
            if ElementTree.parse(example).find("m:properties/m:modux.version", ns) is not None:
                self.assertEqual(expected, version(example, "m:properties/m:modux.version"), str(example))


ROADMAP = """
## Coverage inventory

| Workstream | Model collections | Required test |
| --- | --- | --- |
| Operations | orders | Place an order. |
| Reporting | reports | Read an order. |

## Contracts
"""


def model():
    return {
        "properties": {
            "orders": {"type": "array", "items": {"$ref": "#/$defs/Order"}},
            "reports": {"$ref": "#/$defs/Report"},
        },
        "$defs": {
            "Order": {"type": "object", "required": ["status", "id"], "properties": {
                "id": {"type": "integer"},
                "status": {"$ref": "#/$defs/Status"},
                "parent": {"$ref": "#/$defs/Order"},
                "details": {"properties": {"title": {"type": "string"}}},
            }},
            "Report": {"properties": {"status": {"$ref": "#/$defs/Status"}}},
            "Status": {"type": "string", "enum": ["paid", "open"]},
        },
    }


class InventoryTest(unittest.TestCase):
    def test_shared_and_recursive_definitions_inherit_owners_and_tests(self):
        report, snapshot = inventory.inventory(model(), ROADMAP)
        self.assertEqual(["Operations"], report["definitionOwners"]["Order"])
        self.assertEqual(["Operations", "Reporting"], report["definitionOwners"]["Status"])
        self.assertEqual("Read an order.", report["acceptanceTests"]["Reporting"])
        self.assertIn("definition/Order/details", json.loads(snapshot))

    def test_docs_and_unordered_sets_do_not_cause_drift(self):
        schema = model()
        schema["$defs"]["Order"]["description"] = "Example"
        schema["$defs"]["Order"]["required"].reverse()
        schema["$defs"]["Status"]["enum"].reverse()
        schema["$defs"] = dict(reversed(list(schema["$defs"].items())))
        self.assertEqual(inventory.inventory(model(), ROADMAP), inventory.inventory(schema, ROADMAP))

    def test_nested_additions_removals_types_and_constraints_change_the_snapshot(self):
        _, expected = inventory.inventory(model(), ROADMAP)
        for mutation in [
            lambda fields: fields.update(quantity={"type": "integer"}),
            lambda fields: fields.pop("id"),
            lambda fields: fields["id"].update(type="string"),
            lambda fields: fields["id"].update(minimum=1),
            lambda fields: fields["details"]["properties"].pop("title"),
            lambda fields: fields["details"].update(required=["title"]),
            lambda fields: fields["status"].update(**{"$ref": "#/$defs/Report"}),
        ]:
            schema = model()
            mutation(schema["$defs"]["Order"]["properties"])
            self.assertNotEqual(expected, inventory.inventory(schema, ROADMAP)[1])

    def test_incomplete_or_duplicate_roadmap_rows_are_rejected(self):
        for roadmap in [
            ROADMAP.replace("orders", "missing"),
            ROADMAP.replace("orders", "orders reports"),
            ROADMAP.replace("Operations", "Reporting"),
            ROADMAP.replace("Place an order.", ""),
            ROADMAP.replace("Operations", ""),
        ]:
            with self.assertRaises(ValueError):
                inventory.inventory(model(), roadmap)

    def test_unreachable_and_broken_definitions_cannot_be_baselined(self):
        schema = model()
        schema["$defs"]["Unused"] = {"$ref": "#/$defs/Unused"}
        with self.assertRaisesRegex(ValueError, "unreachable"):
            inventory.inventory(schema, ROADMAP)
        for ref in ["#/$defs/Missing", "other.json"]:
            schema = model()
            schema["properties"]["reports"]["$ref"] = ref
            with self.assertRaisesRegex(ValueError, "reference"):
                inventory.inventory(schema, ROADMAP)

    def test_enum_drift_exits_nonzero_until_explicit_refresh(self):
        with tempfile.TemporaryDirectory() as d:
            base = Path(d) / "baseline.json"
            schema = Path(d) / "schema.json"
            roadmap = Path(d) / "ROADMAP.md"
            roadmap.write_text(ROADMAP)
            schema.write_text(json.dumps(model()))
            errors = io.StringIO()
            with (patch.multiple(inventory, SCHEMA=schema, ROADMAP=roadmap, BASELINE=base),
                  contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(errors)):
                self.assertEqual(0, inventory.main(["--write"]))
                previous = base.read_bytes()
                changed = model()
                changed["$defs"]["Status"]["enum"].append("cancelled")
                schema.write_text(json.dumps(changed))
                self.assertEqual(1, inventory.main([]))
                self.assertIn("definition/Status", errors.getvalue())
                self.assertIn("cancelled", errors.getvalue())
                self.assertEqual(previous, base.read_bytes())
                self.assertEqual(0, inventory.main(["--write"]))
                self.assertEqual(0, inventory.main([]))


if __name__ == "__main__":
    unittest.main()
