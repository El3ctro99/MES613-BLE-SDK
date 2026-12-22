// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 El3ctro99.

package hu.mes613.probe

// Adapted from orangeboyChen/hass-miot-ble, protocol/tlv.py (397874b).
// Copyright (c) 2026 hass-miot-ble contributors. MIT, see licenses/hass-miot-ble-LICENSE.txt.
enum class Field(val siid: Int, val piid: Int, val limit: Int, val wireType: Int = 0x10,
                 val experimental: Boolean = false, val label: String = "") {
    BATTERY(3, 1003, 100), HEAD_PERCENT(4, 1041, 180), UNKNOWN_1018(5, 1018, 180), CHARGE_STATE(3, 1034, 2),
    MODE(2, 2, 4, experimental = true, label = "Current mode"),
    DEEP_SURFACE(7, 1, 1, 0x00, true, "Deep surface recognition"),
    DEEP_DURATION(7, 2, 65535, 0x30, true, "Deep duration (s)"),
    PERSONAL_SURFACE(7, 4, 1, 0x00, true, "Personal surface recognition"),
    PERSONAL_DURATION(7, 5, 65535, 0x30, true, "Personal duration (s)"),
    STRENGTH(7, 6, 255, experimental = true, label = "Pressure (raw)"),
    YAWING(7, 7, 255, experimental = true, label = "Oscillation angle (raw)"),
    SPEED(7, 8, 255, experimental = true, label = "Speed (raw)");
    val width: Int get() = if (wireType == 0x30) 2 else 1
}

data class MiotUpdate(val transaction: Int, val snapshot: Boolean, val values: Map<Field, Int>)

object Miot {
    // Only the inside of a verified message. Never pass raw GATT notifications here.
    fun decode(frame: ByteArray): MiotUpdate {
        require(frame.size in 6..255)
        var at = 0
        fun next(): Int {
            require(at < frame.size)
            return frame[at++].toInt() and 255
        }
        require(next() == frame.size && next() == 0x20)
        val transaction = next()
        require(next() == 0)
        val op = next()
        require(op == 3 || op == 4)
        val count = next()
        require(count > 0)
        val values = mutableMapOf<Field, Int>()
        val seen = mutableSetOf<Pair<Int, Int>>()
        repeat(count) {
            val service = next()
            val property = next() or (next() shl 8)
            require(seen.add(service to property))
            // Unknown status metadata: accept only the two zero bytes seen in fixtures.
            if (op == 3) require(next() == 0 && next() == 0)
            val length = next()
            val type = next()
            require(length > 0 && at + length <= frame.size)
            val key = Field.entries.find { it.siid == service && it.piid == property }
            if (key == null) {
                at += length
            } else {
                require(length == key.width && type == key.wireType)
                var value = next()
                if (length == 2) value = value or (next() shl 8)
                require(value <= key.limit)
                values[key] = value
            }
        }
        require(at == frame.size && values.isNotEmpty())
        return MiotUpdate(transaction, op == 3, values.toMap())
    }

    // Test literals only. Never return sample values to the activity.
    fun selfCheck(): Boolean = runCatching {
        val sample = byteArrayOf(22,32,1,0,3,2, 3,-21,3,0,0,1,16,42, 4,17,4,0,0,1,16,67)
        check(decode(sample) == MiotUpdate(1,true,mapOf(Field.BATTERY to 42,Field.HEAD_PERCENT to 67)))
        val event = byteArrayOf(12,32,7,0,4,1,5,-6,3,1,16,-76)
        check(decode(event) == MiotUpdate(7,false,mapOf(Field.UNKNOWN_1018 to 180)))
        check(runCatching { decode(event.copyOf(11)) }.isFailure)
        true
    }.getOrDefault(false)
}

/** A provider must bind the session to the selected device and authenticate
 * every message before delivery. No credentials ship with the application. */
interface LocalAuth<Link> {
    suspend fun open(link: Link): VerifiedSession
}
interface VerifiedSession : java.io.Closeable {
    suspend fun readVerified(fields: Set<Field>): ByteArray
    suspend fun writeVerified(field:Field, value:Int):MiotUpdate = error("Write unsupported")
}

// Only the documented personal-mode switch and the normal UI levels observed in the capture.
object LocalWrite {
    val fields = setOf(Field.PERSONAL_SURFACE,Field.STRENGTH,Field.YAWING,Field.SPEED)
    // Pressure endpoints and several intermediate levels were measured. Angle and speed
    // only have level 1 and 5 explicitly confirmed in both UI/capture; keep those options for now.
    fun values(field:Field):List<Int> = when(field) {
        Field.PERSONAL_SURFACE -> listOf(0,1)
        Field.STRENGTH -> (81..90).toList()
        Field.YAWING, Field.SPEED -> listOf(81,85)
        else -> emptyList()
    }
    fun allowed(field:Field,value:Int) = value in values(field)
    fun normalRead(field:Field,value:Int) = field in fields &&
        if(field == Field.PERSONAL_SURFACE) value in 0..1 else value in 81..90
    fun label(field:Field,value:Int):String = if(field==Field.PERSONAL_SURFACE)
        (if(value==1) "On" else "Off") else "${value-80}/10 (raw: $value)"
    fun packet(field:Field,value:Int,tid:Int):ByteArray {
        require(allowed(field,value) && tid in 0..255)
        return octets(12,32,tid,0,0,1,field.siid,field.piid,field.piid shr 8,1,field.wireType,value)
    }
    // Exact successful reply pattern observed for all four fields in real tests.
    // Readback remains mandatory; never retry automatically.
    fun matchingAck(bytes:ByteArray,tid:Int,field:Field):Boolean =
        bytes.contentEquals(octets(11,32,tid,0,1,1,field.siid,field.piid,field.piid shr 8,0,0))
    suspend fun <T> write(link:T,flags:Int,channels:Set<Int>,provider:LocalAuth<T>,field:Field,value:Int):MiotUpdate {
        require(allowed(field,value))
        check(LocalRead.preflight(flags,channels,provider)==LocalRead.State.READY)
        return provider.open(link).use { it.writeVerified(field,value).also { result ->
            check(result.snapshot && result.values == mapOf(field to value))
        } }
    }
}

object LocalRead {
    val baseline = setOf(Field.BATTERY, Field.HEAD_PERCENT)
    fun allowed(fields: Set<Field>) = fields == baseline || fields == setOf(Field.UNKNOWN_1018) || fields == setOf(Field.CHARGE_STATE) ||
        (fields.size == 1 && fields.single().experimental)

    enum class State { NO_STANDARD_AUTH, NOT_BOUND, CHANNELS_MISSING, PROVIDER_MISSING, READY }

    fun preflight(flags: Int, bidirectional: Set<Int>, provider: LocalAuth<*>?): State = when {
        flags ushr 12 != 5 || ((flags ushr 10) and 3) != 2 || flags and 128 != 0 -> State.NO_STANDARD_AUTH
        flags and 256 == 0 -> State.NOT_BOUND
        !bidirectional.containsAll(setOf(0x10,0x19,0x1a,0x1b)) -> State.CHANNELS_MISSING
        provider == null -> State.PROVIDER_MISSING
        else -> State.READY
    }

    suspend fun <T> read(link: T, flags: Int, channels: Set<Int>, provider: LocalAuth<T>, fields: Set<Field> = baseline): MiotUpdate {
        require(allowed(fields))
        check(preflight(flags,channels,provider) == State.READY)
        return provider.open(link).use { session ->
            val bytes = session.readVerified(fields)
            try {
                Miot.decode(bytes).also { require(it.snapshot && it.values.keys == fields) }
            } finally { bytes.fill(0) }
        }
    }
}

