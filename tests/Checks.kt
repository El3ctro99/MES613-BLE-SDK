// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 El3ctro99.

import hu.mes613.probe.*
import kotlin.coroutines.*
fun main() {
    checkMiot()
    check(AuthCheck.run(java.io.File("research/synthetic.txt").readText()))
    println("Standard Auth + snapshot and 2 rejection tests PASS")
    check(AuthCheck.run(java.io.File("research/synthetic-wide.txt").readText(),242))
    println("Wide login parcel + snapshot and 2 rejection tests PASS (simulation only)")
    check(AuthCheck.run(java.io.File("research/synthetic-charge.txt").readText(),expected=mapOf(Field.CHARGE_STATE to 1)))
    check(AuthCheck.run(java.io.File("research/synthetic-unknown.txt").readText(),expected=mapOf(Field.UNKNOWN_1018 to 179)))
    check(!LocalRead.allowed(setOf(Field.BATTERY)))
    check(!LocalRead.allowed(setOf(Field.BATTERY,Field.CHARGE_STATE)))
    println("Two independent optional read probes + rejection tests PASS (simulation only)")
    for (field in Field.entries.filter { it.experimental }) {
        val v=when(field.wireType) { 0x00 -> 1; 0x30 -> 300; else -> 2 }
        check(AuthCheck.run(java.io.File("research/synthetic-${field.siid}-${field.piid}.txt").readText(),expected=mapOf(field to v)))
        check(!LocalRead.allowed(setOf(field,Field.CHARGE_STATE)))
    }
    println("Eight independent experimental probes and wrong token / damaged frame rejection PASS (simulation only)")
    checkWrite()
    checkDashboard()
}


fun checkMiot() {
    check(Miot.selfCheck())
    fun packet(field:Field, value:Int, op:Int):ByteArray {
        val pre=listOf(0,32,1,0,op,1,field.siid,field.piid and 255,field.piid shr 8)
        val data=pre+(if(op==3) listOf(0,0) else emptyList())+listOf(field.width,field.wireType,value and 255)+(if(field.width==2) listOf(value shr 8) else emptyList())
        return data.map{it.toByte()}.toByteArray().also{it[0]=it.size.toByte()}
    }
    fun reject(b:ByteArray) {
        check(runCatching { Miot.decode(b) }.exceptionOrNull() is IllegalArgumentException)
    }
    for (field in Field.entries) for (op in listOf(3,4)) {
        for (v in if(field.width==2) listOf(0,1,120,180,255,256,65535) else (0..field.limit).toList()) {
            val p=packet(field,v,op)
            check(Miot.decode(p)==MiotUpdate(1,op==3,mapOf(field to v)))
        }
        if(field.limit < (if(field.width==2) 65535 else 255)) reject(packet(field,field.limit+1,op))
        val msg=packet(field,1,op)
        for(i in msg.indices) reject(msg.copyOf(i))
        reject(msg+0.toByte())
        reject(msg.clone().apply{this[size-field.width-1]=0x7f})
        reject(msg.clone().apply{this[5]=2})
        reject(msg.clone().apply{this[4]=0})
        reject(msg.clone().apply{this[1]=0})
        reject(msg.clone().apply{this[6]=99})
        reject(msg.clone().apply{this[size-field.width-2]=0})
        reject((msg+msg.copyOfRange(6,msg.size)).apply{this[0]=size.toByte();this[5]=2})
    }
    reject(packet(Field.BATTERY,0,3).apply {this[9]=1})
    val ids=setOf(16,25,26,27)
    check(LocalRead.preflight(0x5910,ids,null)==LocalRead.State.PROVIDER_MISSING)
    check(LocalRead.preflight(0x5910,ids-27,null)==LocalRead.State.CHANNELS_MISSING)
    check(LocalRead.preflight(0x5810,ids,null)==LocalRead.State.NOT_BOUND)
    check(LocalRead.preflight(0x5190,ids,null)==LocalRead.State.NO_STANDARD_AUTH)
    fun exercise(valid:Boolean, partial:Boolean = false) {
        var closed=false
        val bytes = if (valid && !partial) byteArrayOf(22,32,1,0,3,2,3,-21,3,0,0,1,16,48,4,17,4,0,0,1,16,67)
            else packet(Field.BATTERY,48,if(valid)3 else 4)
        val fake=object: LocalAuth<Unit>{
            override suspend fun open(link:Unit)=object: VerifiedSession{
                override suspend fun readVerified(fields:Set<Field>):ByteArray {
                    check(fields==setOf(Field.BATTERY, Field.HEAD_PERCENT))
                    return bytes
                }
                override fun close(){ closed=true }
            }
        }
        var done=false
        val operation:suspend () -> MiotUpdate = { LocalRead.read(Unit,0x5910,ids,fake) }
        operation.startCoroutine(object:Continuation<MiotUpdate>{
            override val context=EmptyCoroutineContext
            override fun resumeWith(result:Result<MiotUpdate>){
                if(valid && !partial) check(result.getOrThrow().values==mapOf(Field.BATTERY to 48, Field.HEAD_PERCENT to 67))
                else check(result.exceptionOrNull() is IllegalArgumentException)
                done=true
            }
        })
        check(done && closed && bytes.all{it.toInt()==0})
    }
    exercise(true)
    exercise(false)
    exercise(true, partial=true)
    println("MIoT range cases, invalid frames, auth gate, simulated session and cleanup OK")
}


