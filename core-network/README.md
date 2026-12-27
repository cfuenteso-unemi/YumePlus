# :core-network

Responsibility (first part, 22-Dec item 74): the address rules every network path shares. `AddressRules` says whether
an address is the user's own network (loopback, private, CGNAT, link-local, unique-local IPv6, multicast) and whether a
host name is a LAN name.

API: `AddressRules.isBogon(InetAddress)`, `AddressRules.isPrivate(InetAddress)`, `AddressRules.isLocalName(String)`.

Rules: pure Kotlin/JVM, no Android calls, no dependency on `:app` or any feature (scripts/ci/module_rules.sh).
Used by `SmartDns` (DNS rebinding guard, LAN names) and `PublicOnly` (script requests never reach the user's network)
in `:app`. Tests: `app/src/test/.../r74/R74CoreNetworkTest.kt`.

Next update: the OkHttp client setup (`NetworkClient`, `PublicOnly` itself, proxy config) moves here; then the
`ui/image/ImageHttp.kt` exception in `scripts/ci/layer_rules.sh` goes away.
