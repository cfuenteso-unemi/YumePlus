# :core-common

Responsibility: small shared helpers every layer may use, with no Android calls and no feature knowledge.
- `RegexCache`: patterns that depend on a runtime value, compiled once per value in a bounded LRU (128).

API: `RegexCache.get(pattern, options)`, `RegexCache.clear()`, `RegexCache.size()`.

Rules: pure Kotlin/JVM, no Android calls, no dependency on `:app` or any feature (scripts/ci/module_rules.sh).
