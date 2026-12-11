# Security Policy

## Reporting a vulnerability

Please report suspected vulnerabilities **privately**, not as a public issue or discussion, so that users can update before the issue becomes known.

Use **Security** → **Report a vulnerability** in this repository, or go directly to <https://github.com/ldproxy/xtraplatform-cli/security/advisories/new>. Only you and the maintainers can see the report; a GitHub account is required.

Helpful details:

* affected tool (`xtracfg`, `xtractl`) and version, and whether you use the binary or the Docker image;
* a description of the vulnerability and its impact;
* steps, a command or a configuration that reproduces it;
* a suggested fix, if you have one.

We will acknowledge the report, assess it and agree on the next steps with you: the fix, the release and the date of disclosure. Please do not publish details before then.

## Scope

* **This repository:** the command line tools `xtracfg` and `xtractl`, their binaries and Docker images, and `libxtracfg`. Security fixes are made for the current release line.
* **Related repositories:** issues in [ldproxy](https://github.com/ldproxy/ldproxy) and [xtraplatform](https://github.com/ldproxy/xtraplatform) are reported the same way in their own repositories. If you are unsure where an issue belongs, report it in [ldproxy](https://github.com/ldproxy/ldproxy/security/advisories/new).
* **Third-party components** such as Go modules or libraries from Maven Central: please report to the respective project. If such an issue affects xtraplatform-cli in a way that needs a change here, report that here too.
