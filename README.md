# MES613 protocol kit for Bürstli

Protocol SDK from [El3ctro99](https://github.com/El3ctro99) for [issue 17](https://github.com/damnms/buerstli/issues/17). Copyright (C) 2026 El3ctro99.

Original contributions in this SDK are licensed under [GNU GPL version 3 only](LICENSE) (GPL-3.0-only). This applies only to the SDK. See [licensing and third-party notices](LICENSING.md) for the retained hass-miot-ble MIT and Bouncy Castle terms.

Target: Xiaomi Mijia Smart Servo-oscillation Electric Toothbrush Pro, MES613 / BHR094ZEU, xiaomi.toothbrush.24peu, MiBeacon product 0x7B27. FE95/0004 reported ASCII 2.1.3_1160 with ten trailing zero bytes. Evidence comes from one brush across several app versions. Earlier field tests did not independently record firmware for each operation.

## Start with one read

Use an already bound brush with its owner's valid 12-byte BLE login token. No pairing, cloud client, location collection, Android UI, token acquisition or persistent storage is included. Only the host app selects the brush and handles permissions, lifecycle and secrets.

1. Compile core/*.kt and android/AndroidLink.kt **in the same Kotlin module** as the driver (internal visibility). Use Kotlin 2.0.21, compile SDK 35, API 33+ and implementation("org.bouncycastle:bcprov-jdk15to18:1.84"). Keep both notices in the distributing app. Never bundle tests/.
2. Follow [GATT setup](AUTHENTICATION.md). For an explicit refresh use the following call inside a suspend function after service discovery. Supply actual advertisement flags, verified channel IDs and a disposable copy of the owner's token.

~~~kotlin
require(tokenCopy.size == 12)
val link = AndroidLink(gatt, service)
try {
    // Route callbacks to this link before calling read.
    val snapshot = LocalRead.read(link, flags, channels, StandardAuth(tokenCopy))
    // Use snapshot.values[Field.BATTERY] and snapshot.values[Field.HEAD_PERCENT].
} finally {
    tokenCopy.fill(0)
    link.cancel()
    gatt.disconnect()
    gatt.close()
}
~~~

3. Compare battery and raw head data with the brush. Later try Dashboard.load with a fresh login for eight sequential GETs. Keep LocalWrite.write, Dashboard.save and writeVerified unreachable from the first driver. Read-only here still needs transport writes and ACKs.
4. Only after independent testing, consider the restricted SET path in [MIOT-PROTOCOL.md](MIOT-PROTOCOL.md). See [PROPERTIES.md](PROPERTIES.md) for evidence and limits.

## Offline build and tests

Use JDK 17 (java on PATH), Node.js 20+ with AES-CCM, and a populated Gradle dependency cache. No npm install, Android project or Gradle wrapper needed. From this directory run

~~~sh
node test.cjs
node test.cjs --android
~~~

The second command also compiles the Android adapter against ANDROID_JAR or platforms/android-35/android.jar under ANDROID_HOME or ANDROID_SDK_ROOT. It runs JVM tests only. Temporary fixtures and classes are removed on exit. Use node test.cjs --print to inspect the generated Markdown separately.

The runner resolves the exact coordinates in the deps array of test.cjs under GRADLE_USER_HOME (default ~/.gradle). Alternatively set MES613_CP to the platform-separated classpath of these eight JARs from Maven Central, including the compiler. Required artifacts are kotlin-compiler-embeddable, kotlin-stdlib and kotlin-script-runtime 2.0.21, kotlin-reflect 1.9.20, trove4j 1.0.20200330, annotations 13.0, kotlinx-coroutines-core-jvm 1.6.4 and bcprov-jdk15to18 1.84. The kit downloads nothing.

## Evidence and scope

- core/StandardAuth.kt handles framing, authentication and encrypted traffic. Miot.kt defines the codec and policy. Dashboard.kt groups calls. The Android adapter serializes GATT. Sources were extracted from MES613 Probe 0.8.3 with English strings, a redundant historical sample removed and test paths adjusted.
- tests/ contains the original relevant Kotlin regressions and Node fixture generator adapted for isolated execution. [TEST-VECTORS.md](TEST-VECTORS.md) is a reproducible synthetic transcript. The generator requests only the 40 HKDF bytes used by Kotlin and checks decryption independently.
- Hardware evidence covers existing-token login, snapshots and selected SET/readback operations in earlier builds. The standalone kit was tested offline. No firmware control, history decoder, live zone stream or autonomous registration is provided. [PAIRING-RESEARCH.md](PAIRING-RESEARCH.md) describes the gap. [GITHUB-REPLY.md](GITHUB-REPLY.md) is a draft.
