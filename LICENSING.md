# MES613-Buerstli-SDK licensing

Copyright (C) 2026 El3ctro99.

[El3ctro99](https://github.com/El3ctro99) licenses the original contributions in this SDK, including source, tests, scripts and documentation, under the GNU General Public License, version 3 only (SPDX-License-Identifier: GPL-3.0-only). The complete terms are in [LICENSE](LICENSE). The SDK is distributed without warranty to the extent permitted by law.

This grant applies exclusively to this SDK distribution. It does not cover the separate MES613 Probe application, its other sources, binaries, private captures or other projects.

## Third-party materials

- The adaptations in core/StandardAuth.kt and core/Miot.kt build on protocol/session.py, crypto.py and tlv.py from [hass-miot-ble at 397874b](https://github.com/orangeboyChen/hass-miot-ble/blob/397874b/LICENSE). Copyright (c) 2026 hass-miot-ble contributors. The upstream material retains its MIT license. Preserve its attribution and [full MIT notice](licenses/hass-miot-ble-LICENSE.txt).
- Bouncy Castle bcprov-jdk15to18 1.84 is an external dependency. Copyright (c) 2000-2023 The Legion of the Bouncy Castle Inc. Preserve the [Bouncy Castle notice](licenses/bc-LICENSE.txt) when distributing the library or substantial portions of it. No JAR is included.
- The Android SDK, JDK, Kotlin compiler and Node.js are external tools. No binaries from these tools are included. No Xiaomi Home, MiAuth or Bürstli application source is bundled.

When distributing the SDK or integrating it into Bürstli, keep the license text, applicable notices and source attributions. Follow GPLv3 section 5 for modified source versions and section 6 when distributing object code.
