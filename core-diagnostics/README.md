# :core-diagnostics

Responsibility: the pure pieces of diagnostics that need no Android calls.
- `TombstoneText`: reads a native crash tombstone (signal, abort message, top frames) into short readable text.
- `DrawCounter`: counts recompositions/draws per screen key (one map lookup and an increment), drained by the
  memory watch in `:app`.

API: `TombstoneText.*`, `DrawCounter.hit(key)`, `DrawCounter.drain()`, `DrawCounter.resetForTests()`.

Rules: pure Kotlin/JVM, no Android calls, no dependency on `:app` or any feature (scripts/ci/module_rules.sh).
The Android-bound diagnostics (crash handler, diagnostics log, memory watch, feature containment) stay in `:app`
until the next update's module split (item 74 plan, yumeiro-docs).
