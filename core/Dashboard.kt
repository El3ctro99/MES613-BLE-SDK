// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 El3ctro99.

package hu.mes613.probe

/** Keep the exact, individually verified GET requests. One authenticated session,
 * no new batch wire format. A failed operation closes the session; no replay. */
object Dashboard {
    val groups = listOf(LocalRead.baseline, setOf(Field.CHARGE_STATE),
        setOf(Field.PERSONAL_SURFACE), setOf(Field.PERSONAL_DURATION),
        setOf(Field.STRENGTH), setOf(Field.YAWING), setOf(Field.SPEED),
        setOf(Field.DEEP_DURATION))
    val fields: Set<Field> = groups.flatten().toSet()
    private suspend fun read(session:VerifiedSession, fields:Set<Field>):Map<Field,Int> {
        val raw=session.readVerified(fields)
        return try {
            Miot.decode(raw).also { require(it.snapshot && it.values.keys==fields) }.values
        } finally { raw.fill(0) }
    }
    suspend fun <T> load(link:T, bits:Int, channels:Set<Int>, auth:LocalAuth<T>):Map<Field,Int> {
        check(LocalRead.preflight(bits,channels,auth)==LocalRead.State.READY)
        return auth.open(link).use { session ->
            val result=linkedMapOf<Field,Int>()
            for (group in groups) result.putAll(read(session,group))
            result.toMap()
        }
    }
    fun changes(snapshot:Map<Field,Int>, desired:Map<Field,Int>):Map<Field,Int> {
        require(desired.keys.all { it in LocalWrite.fields })
        return desired.filter { (f,v) ->
            val old=requireNotNull(snapshot[f])
            require(LocalWrite.normalRead(f,old))
            require(LocalWrite.allowed(f,v))
            old!=v
        }
    }
    suspend fun <T> save(link:T,bits:Int,channels:Set<Int>,auth:LocalAuth<T>,
                        changes:Map<Field,Int>):Map<Field,Int> {
        require(changes.isNotEmpty() && changes.size<=4 && changes.all { (f,v)->LocalWrite.allowed(f,v) })
        check(LocalRead.preflight(bits,channels,auth)==LocalRead.State.READY)
        return auth.open(link).use { session ->
            for ((f,v) in changes) {
                val update=session.writeVerified(f,v)
                check(update.snapshot && update.values==mapOf(f to v))
            }
            // Refresh the complete dashboard: other fields can change as a side effect.
            val snapshot=linkedMapOf<Field,Int>()
            for(group in groups) snapshot.putAll(read(session,group))
            check(changes.all { (f,v)->snapshot[f]==v })
            snapshot.toMap()
        }
    }
}
