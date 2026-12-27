# Four models from IntelliJ

Open a project folder in IntelliJ with the Modux plugin. The diagrams and catalogs
were saved through the visual editor. Keep the hidden `.modux` directory together
with the view. Each folder includes a starter Maven descriptor.

| Project | View | What to try |
| --- | --- | --- |
| greetings | greeting.modux-view.yaml | Submit Ana, then try leaving the mandatory name empty. |
| contacts | contacts.modux-view.yaml | Supply either a phone or an email. Try an invalid and a repeated email. |
| branches | branches.modux-view.yaml | Inspect CheckLoanApproval on Permissions. Compare the branch field in the template and the access rule. |
| tools | tools.modux-view.yaml | Review a loan as Custodian. Trace the normal approval and the separate four-hour expiry route. |

Use synthetic data in an isolated environment. The greeting and directory are public
examples. The permission probe returns a message. The loan workflow is a separate
example and does not check the actual office of a loan.

## Regression check

From the repository root, with JDK 21, Maven and Python 3.10 or later:

```sh
mvn -B -f model-driven-generator install -DskipTests -Dgpg.skip=true -Dmaven.javadoc.skip=true
mvn -B -f plugin install -DskipTests -Dgpg.skip=true -Dmaven.javadoc.skip=true
python3 -m venv .venv
.venv/bin/python -m pip install --require-hashes -r sample/visual/requirements.txt
.venv/bin/python -B sample/visual/test_check.py
.venv/bin/python -B sample/visual/check.py
```

The check uses temporary copies and the plugin version from this checkout. It
runs the generated Java tests for the first two projects, verifies the OpenAPI
permission on the Fastify operation, and checks the task, form, deadline and
branch wiring in the generated EventConductor artifacts. The CI job uses the
same Maven installation for all four projects to catch cross-feature regressions.

This exercises saved inputs. It does not automate IntelliJ, start a gateway or
execute the workflow engine. See [native journeys](../../intellij-plugin/e2e/JOURNEYS.md)
for visual authoring and [portable access](../portable/ACCESS.md) for HTTP tests.
