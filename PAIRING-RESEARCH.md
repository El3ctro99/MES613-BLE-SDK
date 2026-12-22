# Registration research only

This kit implements existing-token login only. No registration state machine, certificate, DID, captured key material or real trace is included. Do not remove a binding or reset a brush to test this driver.

## Observations

- MiBeacon V5 product 0x7B27 advertised 0x5910 in the bound state and 0x5A30 during pairing. These are observed flag words, not authorization to register. All three owner-reported Bürstli captures had no MiBeacon object and zero GATT notifications. No 0013/0014 characteristic appeared in the supplied GATT inventory. The generic [Bürstli Xiaomi notes](https://github.com/damnms/buerstli/blob/main/docs/XIAOMI.md) cover other models too.
- During confirmed brushing with Xiaomi Home, 123 FE95/001B notifications arrived at mean intervals of 0.995 s. Each was followed by a phone write on that channel. The retained timing sample was truncated. This cannot identify measurement fields or distinguish an earlier subscription from polling or unsolicited push. An authenticated idle observation with transport ACKs and no further GETs could distinguish some cases.
- A successful Xiaomi Home registration occurred on connection four of the analyzed sequence. Connection five used a distinct token login. Selected observations follow. Frame indices refer to the private analysis only.

| Stage | Observation |
|---|---|
| 1059–1086 | CCCDs for 001B, 001A and 001C. On 001C, query 00 returned 00 02 03 08. Field 08 was paged at offsets 0,17,34,51. Its meaning is unknown. Field 03 returned nrf52840. |
| 1098–1107 | 0010 A4, then 0019 offer 00 00 04 00 06 F2 and reply 00 00 05 00 06 F2. Bidirectional 244-byte tests with 04 01 / 05 01 and 240 F2 bytes. MTU 247 supports 244 ATT value bytes and 242 payload bytes after the sequence number. Role of 06 uncertain. |
| 1110–1113 | 0010 A2, 0019 short kind 00 carrying 02 00 00 00 and 20 bytes treated as the DID. Transport ACK followed. FE95/0004 is the firmware string. |
| 1115–1124 | 0010 operation 15 then 0019 kind 03, 64 bytes each way. Consistent with P-256 public points for ECDH. Wire lengths alone do not prove key derivation. |
| 1126–1133 | 0010 operation 13 **before** the 0019 kind 00 transfer. One numbered part with 92 opaque data bytes, accepted. |
| 1134–1140 | Separate kind 07, 242 + 137 bytes. A 379-byte DER X.509 v3 certificate, subject Mijia Cloud, issuer Mijia Root, P-256 public key, ECDSA with SHA-256. Structural parse only. |
| 1141 onward | 0010 indication of success (11 00 00 00 via notification), firmware reread, later token login. |

## Where the local attempt stopped

The earlier 0.8.0 attempt stalled after the key header. In 0.8.1 the owner reported reaching local ECDH/HKDF and candidate creation. The client timed out waiting for READY for the type 00 header of a proposed 24-byte encrypted DID, before its planned operation 13. It used 18-byte parts and lacked the separate certificate stage. A candidate is not evidence that the brush accepted a token. The subsequent 0.8.2 hardware preflight verified information and size negotiation only, ending before key exchange. The 0.8.3 guard changes were simulated.

## Unresolved

The internal layout and authorization of the 92 bytes, certificate chain trust, required order across firmware versions and need for an online service remain unverified. HCI cannot establish whether a cloud request occurred. The certificate alone does not provide signing authority. No supported account-free provisioning route has been demonstrated. A one-time owner-authorized Xiaomi sign-in could be evaluated if an official transfer or provisioning interface becomes available and Bürstli's policy allows it. The intended steady state is offline, without Xiaomi Home or location collection. No such onboarding flow is included.

Existing-token login has no registration step. An immediate Xiaomi Home reconnect on the unchanged binding was not documented under controlled conditions. Test sequentially on an already provisioned brush, releasing GATT between clients. Stop if either client requests pairing. A later re-pairing may invalidate earlier tokens.
