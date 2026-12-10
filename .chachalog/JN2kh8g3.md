---
# Allowed version bumps: patch, minor, major
html-filtering: minor
---

Added attribute prefixes such as `data-*` to the filtering rules, and allowed `data-*` and `aria-*` attributes in the default configuration.
The `data-hx-*` attributes of htmx are always removed. A configuration that allows one, or whose prefix is not made of letters, digits, `-` and `_` before its final `-*`, is refused.
