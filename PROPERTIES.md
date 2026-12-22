# MES613 property evidence

IDs and values are decimal. R/W describes this client. A dash means no implemented operation. R? means a diagnostic request exists without verified hardware success. Limits are decoder constraints, not guaranteed device capabilities. Model labels come from the EU 24peu profile. Only actual measured examples are identified as observations.

| SIID/PIID | Meaning | Type and accepted range | UI / unit | Access and evidence |
|---|---|---|---|---|
| 3/1003 | Battery | u8 0–100 | raw % | R, observed 72 in authenticated snapshot |
| 3/1034 | Charging state | u8 0–2 | 0 idle, 1 charging, 2 full | R, observed 0 only. Other labels from profile |
| 4/1041 | Head remaining indicator | u8 0–180 provisional | display raw, likely uses remaining | R, observed 179. Profile says percent but 179 contradicts it. HEAD_PERCENT is a legacy name |
| 5/1018 | Unknown custom value | u8 0–180 | raw, unknown unit | R, observed 179 separately. Equality with 4/1041 does not prove equivalence |
| 2/2 | Mode | u8 0–4 | soft, standard, deep, personal, custom respectively | R? profile only |
| 7/1 | Deep surface recognition | bool 0–1 | off/on | R? profile only |
| 7/2 | Deep duration | u16 0–65535 | raw seconds | R, included in documented verified dashboard GETs. No isolated numeric log retained here |
| 7/4 | Personal surface recognition | bool 0–1 | off/on | R/W, own client 1→0 verified, both values in Xiaomi Home traffic. Own 0→1 still needs validation |
| 7/5 | Personalized duration | u16 0–65535 | raw seconds | R, same dashboard evidence as 7/2 |
| 7/6 | Personal strength (Pressure) | u8 0–255 | normal level = raw − 80 | R/W, own 86→88→90. SET 81–90. UI anchors 1, 5, 10 verified, some intermediate values inferred |
| 7/7 | Oscillation angle setting | u8 0–255 | level 1 = 81, 5 = 85, no degrees known | R/W, own 85→81. SET only 81 or 85. Special 21 and 165 observed, meaning unknown |
| 7/8 | Speed setting | u8 0–255 | level 1 = 81, 5 = 85, no physical unit known | R/W, own 85→81. SET only 81 or 85 |

Normal existing levels for 7/6–8 are 81–90. Show other values raw and refuse edits. For angle and speed keep unverified intermediate levels raw. Surface recognition does not establish a separate Smart mode. Pressure setting and pressure protection are distinct.

Evidence comes from the original 0.4.3 baseline, 0.4.4 single-field reads, 0.4.6 write/readback notes and later dashboard documentation. The dashboard requests the first battery/head pair together, then 3/1034, 7/4, 7/5, 7/6, 7/7, 7/8 and 7/2 separately. A successful synthetic test alone never promotes a field to hardware-verified.

## Other EU profile entries

All entries below have **no SDK read or write**, no confirmed BLE mapping and no verified UI conversion. Ranges are profile values only. Strings have unspecified length. A dash denotes an unspecified unit. Do not request device identifiers.

| SIID/PIID | Candidate meaning in PIID order | Type and domain | Unit or candidate display |
|---|---|---|---|
| 1/1–5 | Manufacturer, model, serial number, firmware revision, serial alias | string | text. Firmware was read separately via FE95/0004 |
| 2/1 | Current time | u32 0–4294967295 | seconds, epoch unknown |
| 2/3 | Condition | u8 0–4 | normal, long interval, short brushing, frequent overpressure, poor cleaning |
| 5/1–3 | Custom arguments 1–3 | u32 0–4294967295 | — |
| 6/1–2 | Brushing A and B | u32 0–4294967295 | — |
| 6/3 | Brushing C | u8 0–255 | — |
| 6/4 | Brushing state | u8 0–3 | brushing, paused, timed stop, end |
| 7/3, 7/9 | Personal and custom mode flags | bool 0–1 | false/true |
| 7/10, 7/12 | Morning and evening mode | u8 0–2 | soft, standard, deep |
| 7/11, 7/13 | Morning and evening duration | u16 0–65535 | seconds |
| 7/14 | Cycle | u16 0–65535 | days |
| 7/15 | Start time | u32 0–4294967295 | — |
| 8/1–5 | Hand preference, fade-in, zone prompt, pressure protection, travel lock | bool 0–1 | polarity unverified. Keep protection unchanged |
