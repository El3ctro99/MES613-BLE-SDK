// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 El3ctro99.

import hu.mes613.probe.*
import kotlin.coroutines.*

fun checkDashboard(){
    val initial=mapOf(Field.BATTERY to 72,Field.HEAD_PERCENT to 179,Field.CHARGE_STATE to 0,
        Field.PERSONAL_SURFACE to 0,Field.PERSONAL_DURATION to 120,Field.STRENGTH to 85,
        Field.YAWING to 85,Field.SPEED to 85,Field.DEEP_DURATION to 120)
    val edits=linkedMapOf(Field.PERSONAL_SURFACE to 1,Field.STRENGTH to 88,Field.YAWING to 81,Field.SPEED to 81)
    check(Dashboard.changes(initial,edits)==edits)
    check(Dashboard.changes(initial,mapOf(Field.STRENGTH to 85)).isEmpty())
    check(runCatching { Dashboard.changes(initial,mapOf(Field.YAWING to 165)) }.isFailure)
    check(runCatching { Dashboard.changes(initial,mapOf(Field.YAWING to 90)) }.isFailure)
    check(runCatching { Dashboard.changes(initial,mapOf(Field.PERSONAL_DURATION to 240)) }.isFailure)
    check(runCatching { Dashboard.changes(initial+(Field.YAWING to 165),mapOf(Field.YAWING to 85)) }.isFailure)
    for (f in LocalWrite.fields) {
        val ack=octets(11,32,179,0,1,1,f.siid,f.piid,f.piid shr 8,0,0)
        check(LocalWrite.matchingAck(ack,179,f))
        for (i in ack.indices) {
            check(!LocalWrite.matchingAck(ack.copyOf().apply{this[i]=(this[i].toInt() xor 1).toByte()},179,f))
        }
    }
    fun exercise(file:String,write:Boolean,ok:Boolean,tamper:Boolean=false){
        val steps=ArrayDeque(java.io.File("research/synthetic-$file.txt").readLines())
        val token=ByteArray(12){(it+1).toByte()}
        var mismatch=false
        var setupCount=0
        val mock=object:AuthLink{
            override suspend fun setup(){setupCount++}
            private fun next(marker:String):ByteArray{
                val line=steps.removeFirstOrNull() ?: run {mismatch=true;error("unexpected operation")}
                if(line.substringBefore(' ')!=marker){mismatch=true;error("wrong marker")}
                return line.substringAfter(' ').chunked(2).map{it.toInt(16).toByte()}.toByteArray()
            }
            override suspend fun send(id:Int,bytes:ByteArray){
                if(!next(">$id").contentEquals(bytes)){mismatch=true;error("wrong outgoing frame")}
            }
            override suspend fun receive(id:Int):ByteArray{
                val r=next("<$id")
                if(tamper && steps.size==1)r[r.lastIndex]=(r.last().toInt() xor 1).toByte()
                return r
            }
        }
        val auth=StandardAuth(token,random={b->b.indices.forEach{b[it]=(it+30).toByte()}})
        val ch=setOf(16,25,26,27)
        var out:Result<Map<Field,Int>>?=null
        val task:suspend ()->Map<Field,Int> = {
            if(write)Dashboard.save(mock,0x5910,ch,auth,edits) else Dashboard.load(mock,0x5910,ch,auth)
        }
        task.startCoroutine(object:Continuation<Map<Field,Int>>{
            override val context=EmptyCoroutineContext
            override fun resumeWith(result:Result<Map<Field,Int>>){out=result}
        })
        check(!mismatch && setupCount==1 && token.all{it.toInt()==0})
        val result=checkNotNull(out)
        check(result.isSuccess==ok){"Unexpected $file: $result"}
        check(steps.isEmpty()) // no subsequent SET after failure
        if(ok)check(result.getOrThrow()==if(write)initial+edits else initial)
    }
    exercise("dashboard",false,true)
    exercise("dashboard-write",true,true)
    exercise("dashboard-write-fail",true,false)
    exercise("dashboard",false,false,true)
    println("Dashboard 8 reads / one login, 4 SET + final readback / one login, stop on mismatch, integrity failure, exact ACK and allowlist PASS (synthetic)")
}
