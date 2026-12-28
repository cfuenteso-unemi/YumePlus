# :core-circuit-breaker

Responsibility: failure isolation and automatic recovery per dependency (22-Dec item 71). One breaker per key
(an extension, a source, a tracker, a website source): CLOSED lets calls through, OPEN fails fast for a cooldown,
HALF-OPEN lets one probe through; a failed probe reopens with a longer cooldown. `Backoff` gives 1 s, 2 s, 4 s,
8 s up to 30 s and honours Retry-After.

API: `Breakers` (per-key registry with `allow`, `success`, `failure`, `states`), `CircuitBreaker`, `Backoff`.

Rules: pure Kotlin/JVM (kotlinx-coroutines only, for `StateFlow`), no Android, no dependency on `:app` or any
feature (scripts/ci/module_rules.sh). Callers in `:app`: extension sweep, other sources, tracker sync.
