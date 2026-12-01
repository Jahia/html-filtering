---
# Allowed version bumps: patch, minor, major
html-filtering: major
---

Changed the default strategy to `DISABLED`, so the module changes no content until an administrator selects `REJECT` or `SANITIZE` (#190).

The new `DISABLED` strategy stores HTML content unchanged, and the GraphQL validation still applies the rules. A platform that relied on the default strategies, `REJECT` in edit and `SANITIZE` in live, gets no filtering after the upgrade. To keep them, create a global custom configuration with these strategies before you upgrade, as the documentation explains. The log warns about each custom or site configuration that uses `DISABLED`, and custom code that handles each strategy value must also handle `DISABLED`.
