# Security Policy

## Supported versions

Only the latest release of Modux (the generator, the Maven plugin and the IntelliJ plugin)
receives security fixes. Please upgrade to the most recent release.

## Reporting a vulnerability

Please **do not open a public issue**. Report it privately through GitHub's private
vulnerability reporting:
<https://github.com/miguelperezcolom/modux/security/advisories/new>

Include the affected component (generator server, Maven plugin, IntelliJ plugin, editor,
generated code), steps to reproduce, the version or commit, and your view of the impact.

We acknowledge reports within 72 hours, assess severity with CVSS, and aim to ship a fixed
release within **7 days for critical, 30 days for high and 90 days for medium** issues (low:
the next convenient release). Fixes are prepared in a private advisory, which is published
(with a CVE where one applies) once the release is out. We credit reporters unless they ask
us not to.

## How security is handled

The secure development lifecycle — requirements, the threat model, the checks CI runs and the
release checklist — is described at
<https://modux.mateu.io/reference/secure-development-lifecycle/>.
Everything in one page (reporting, patches, advisories, CI checks, verification):
<https://modux.mateu.io/reference/security/>. What generated applications get, and what stays
your job: <https://modux.mateu.io/reference/generated-app-security/>.

## Out of scope

- The example and sample applications (`sample/`, `media/`) and the code they generate.
- Vulnerabilities in dependencies already reported by Dependabot: a pull request with the
  upgrade is welcome instead.
