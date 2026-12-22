# Encrypted MIoT session

See [login and transport](AUTHENTICATION.md). Byte literals are hex. Integers wider than one byte are little-endian. All examples are synthetic.

## Record layer

Send kind 00 on 001A. Receive kind 00 on 001B. Fragment the entire protected body after encryption and reassemble before decryption. Sender parcels carry up to 18 body bytes. The receiver accepts short or multipart form and bounds the protected body to 11–261 bytes.

~~~text
body  = counter:u16 || ciphertext || tag:4
nonce = directional IV prefix:4 || 00 00 00 00 || counter:u16 || 00 00
~~~

Use AES-128-CCM with the corresponding app (outbound) or device (inbound) key, 12-byte nonce, empty associated data and 32-bit tag. TX starts at zero. This client allows TX 0 through 23 inclusive, then needs a new session. RX starts unset and accepts only strictly increasing 16-bit counters, updating after successful tag verification. Gaps are allowed. Never wrap or reuse session state. The outer counter is independent of the inner transaction ID.

## Plaintext

~~~text
length:u8 (includes itself) | 20 | tid:u8 | 00 | opcode:u8 | operation data
pair = siid:u8 | piid:u16
~~~

| Opcode | Data and handling |
|---|---|
| F0 | Open with 05 20 B1 00 F0. Accept an authenticated frame of at least five bytes with matching total length, 20, TID 177 and F0. |
| 02 | Snapshot request (also called subscription). Count then pairs sorted by SIID. Start TID at 178 and advance per request, including SET and readback. |
| 03 | Snapshot. Count then repeated pair, 00 00 metadata, value length, type, value. Only zero metadata accepted. |
| 04 | Event parser uses count and the same entries without the two metadata bytes. Synthetic decoder coverage only. No live event dispatcher. |
| 00 | SET. Count 01 then pair, 01, type, one-byte value. |
| 01 | SET reply. Require exact 0B 20 TID 00 01 01 SIID PIIDlo PIIDhi 00 00 and then verify with a fresh GET. |

The auxiliary byte after TID is fixed at zero. Miot.decode checks size, version byte, count, duplicate IDs, type, length, limits and complete consumption. It skips structurally valid unknown IDs and requires at least one known field. The caller requires exactly the requested known fields. The session examines up to five authenticated responses per request for the expected TID and opcode. Unmatched frames are discarded, so it cannot establish whether the device streams events.

## Worked examples

~~~text
GET battery + head    0c 20 b2 00 02 02 03 eb 03 04 11 04
Snapshot              16 20 b2 00 03 02 03 eb 03 00 00 01 10 2a 04 11 04 00 00 01 10 43
~~~

Type 10 is uint8. The values are 42 percent and raw 67. See [encrypted bytes](TEST-VECTORS.md). Type 00 carries a one-byte boolean. Type 30 carries uint16 LE.

Separate synthetic write test (tests/WriteChecks.kt, 7-6-85-86-86-0), after reading raw 85 at TID B2

~~~text
SET raw 86            0c 20 b3 00 00 01 07 06 00 01 10 56
Expected ACK          0b 20 b3 00 01 01 07 06 00 00 00
Readback              09 20 b4 00 02 01 07 06 00
Expected snapshot     0e 20 b4 00 03 01 07 06 00 00 00 01 10 56
~~~

## Optional writes for a later driver

Keep disabled during read validation. Require an explicit user action with the brush stopped and outside the mouth. The code cannot detect that condition. LocalWrite and ReadSession enforce the [allowlist](PROPERTIES.md), read the current value first, refuse unusual states and skip unchanged values. A write starts only with TX in 1–21. On error abort, disconnect and check later by reading. No automatic replay or rollback. Dashboard.save verifies each change, then reloads the full dashboard. Partial changes can persist. Do not write pressure protection, history, head reset, firmware or motor start commands.
