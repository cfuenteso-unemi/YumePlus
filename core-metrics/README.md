# :core-metrics

Responsibility: the counting rules for failure metrics. `HealthWindow` turns a list of error times into Healthy /
Degraded / Failing for a time window; `CrashStreak` counts starts that crashed before the app was ready and says when
Safe Mode turns on.

API: `HealthWindow.count(at, now, windowMs)`, `HealthWindow.level(at, now, windowMs, failingAt)`, `HealthWindow.Level`,
`CrashStreak.next(crashedStarts, safeAfter)`.

Rules: pure Kotlin/JVM, no Android calls, no dependency on `:app` or any feature (scripts/ci/module_rules.sh).
Used by `FeatureContainment` and `StartupGuard` in `:app` (Settings > Diagnostics, Safe Mode). Tests:
`app/src/test/.../r74/R74CoreMetricsTest.kt`.
