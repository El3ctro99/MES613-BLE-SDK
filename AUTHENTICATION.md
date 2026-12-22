# Existing-token Standard Auth

All channel IDs and wire bytes are hexadecimal. Sizes and sequence counts are decimal. Use the Bluetooth base UUID 0000xxxx-0000-1000-8000-00805f9b34fb. Resolve by UUID on each connection. ATT handles are device-specific.

## Host contract

Use BLUETOOTH_SCAN and BLUETOOTH_CONNECT permissions as applicable. Select the owner's brush explicitly. Check product 0x7B27 separately. LocalRead.preflight checks MiBeacon v5, auth bits 10–11 equal 2, bit 7 clear, bound bit 8 set, four bidirectional channels and a provider. The product ID alone cannot distinguish owners. Require exactly 12 nonzero-as-a-whole bytes at the integration boundary. The original constructor also permits 16 bytes, which does not establish support for using an advertising bindkey.

Connect directly over LE, discover FE95, check write-without-response and notify on 0010 (control), 0019 (login), 001A (app messages) and 001B (device messages). All four also carry replies or transport acknowledgements. Existing-token login does not use 001C. AndroidLink.setup requests MTU 247 and enables local notifications and writes 01 00 to descriptor 2902 for each channel in the order above. Wait for every completion. The original host requires negotiated MTU >=247.

Run on the main looper with one outstanding operation. Forward callbacks only from the active GATT instance, using the original object references.

| Callback | AndroidLink call |
|---|---|
| onMtuChanged | complete(gatt, status == 0 && mtu >= 247) |
| onDescriptorWrite | complete(descriptor, status == 0) |
| onCharacteristicWrite | complete(characteristic, status == 0) |
| onCharacteristicChanged | notifyValue(characteristic, value) with a stable byte array |
| disconnect, timeout, cancellation | cancel(), then disconnect and close GATT |

Up to 24 early notifications are queued by channel. Overflow cancels the link. The adapter uses suspendCoroutine and has no built-in deadline. Arm an independent watchdog before connecting (original host budget 20 s for a single probe or 60 s for the dashboard), explicitly call cancel on expiry and disarm it on completion. Coroutine timeout alone may leave a suspended operation. Do not retry on failure.

## Transport

- Sender writes 00 00 00 KIND COUNT_LE16, waits for 00 00 01 01, sends numbered parts INDEX_LE16 || bytes, then expects 00 00 01 00. Index starts at 1. Use 18 payload bytes per part except the last. Count must be 1–16. Wide login parcels of 242 bytes are simulation-only.
- For incoming multipart data reverse these roles. Validate kind, count, consecutive nonempty parts and aggregate limit. For a short incoming 00 00 02 KIND || body, send 00 00 03 00. Transport ACKs precede application verification.
- Stop on framing error, missing callback, unexpected control value, integrity failure or disconnection. Never log the transcript of a real session.

## Login sequence

1. Generate fresh 16-byte A with SecureRandom. Send 24 00 00 00 on 0010. Transfer A as kind 0B on 0019.
2. Accept kind 0D containing 16-byte device random D, then kind 0C containing the 32-byte device proof on 0019.
3. HKDF-SHA256 with IKM = BLE token, salt = A || D, info = ASCII mible-login-info without terminator, L = 40. Split the output into device AES key [0,16), app AES key [16,32), device IV prefix [32,36), app IV prefix [36,40).
4. Compare HMAC-SHA256(device key, D || A) to the device proof with MessageDigest.isEqual. On mismatch abort before sending an app proof.
5. Transfer HMAC-SHA256(app key, A || D) as kind 0A on 0019. Require 21 00 00 00 on 0010. Complete the encrypted F0 exchange before returning the session.
6. Each provider is single-use. The login finally block clears the supplied token on attempted authentication. Always wipe the caller copy on preflight failure too. Close the session to clear its key material. Keep trace callbacks disabled in production, as diagnostic messages may include settings. Never persist session keys.

See [vectors](TEST-VECTORS.md) for exact synthetic bytes.
