## What and why

<!-- One or two sentences. Link the issue if there is one. -->

## How it was tested

- [ ] `./gradlew assembleMobileDebug assembleTvDebug testMobileDebugUnitTest lintMobileDebug` passes locally
- [ ] Tried on a device or emulator (Android version: )

## Module tree (item 74)

- [ ] Does it belong here? New code sits in the right layer (UI / domain / data / core) and module
- [ ] Does it break the tree? No core → app or feature → feature dependency; `scripts/ci/module_rules.sh` and `scripts/ci/layer_rules.sh` pass

## Security checklist

- [ ] No secrets, keystores, tokens, `.env` or `local.properties` in this PR
- [ ] No new network host contacted without HTTPS
- [ ] No new exported component, permission, deep link or WebView JavaScript bridge (or explained below)
- [ ] Workflow changes keep least-privilege `permissions:` and SHA-pinned actions
- [ ] New third-party code or assets have a compatible license, listed in `NOTICE`

<!-- Security problems must NOT be reported in a PR. Use https://github.com/siamform/yumeiro/security/advisories/new -->
