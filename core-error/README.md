# :core-error

Responsibility: name what went wrong. `YuError` turns a `Throwable` into a typed error (kind: network, auth,
storage, player, extension, parse, unknown; severity: info, warning, error, fatal) from class names along the cause
chain and well-known message parts only.

API: `YuError.of(error, uncaught, isExtension)`, `YuError.kind(...)`, `YuError.severity(...)`, `YuError.Typed`.

Rules: pure Kotlin/JVM, no Android calls, no dependency on `:app` or any feature (scripts/ci/module_rules.sh).
Used by the crash handler, the diagnostics log and the feature health card in `:app`.
