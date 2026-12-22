// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 El3ctro99.

import hu.mes613.probe.*
import kotlin.coroutines.*

fun checkWrite() {
    check(LocalWrite.packet(Field.STRENGTH,86,179).contentEquals(octets(12,32,179,0,0,1,7,6,0,1,16,86)))
    check(LocalWrite.packet(Field.PERSONAL_SURFACE,1,179).contentEquals(octets(12,32,179,0,0,1,7,4,0,1,0,1)))
    for (f in Field.entries) for (value in -1..256) {
        val expected = when(f) {
            Field.PERSONAL_SURFACE -> value in 0..1
            Field.STRENGTH -> value in 81..90
            Field.YAWING, Field.SPEED -> value in listOf(81,85)
            else -> false
        }
        check(LocalWrite.allowed(f,value)==expected)
        check(runCatching { LocalWrite.packet(f,value,179) }.isSuccess==expected)
    }
    fun exercise(spec:String, f:Field, value:Int, ok:Boolean, tamper:Boolean=false) {
        val steps=ArrayDeque(java.io.File("research/synthetic-write-$spec.txt").readLines())
        val key=ByteArray(12){(it+1).toByte()}
        var mismatch=false
        val mock=object:AuthLink {
            override suspend fun setup() {}
            fun next(marker:String):ByteArray {
                val line=steps.removeFirstOrNull() ?: error("End of fixture")
                if(line.substringBefore(' ')!=marker) { mismatch=true; error("Wrong frame marker") }
                return line.substringAfter(' ').chunked(2).map{it.toInt(16).toByte()}.toByteArray()
            }
            override suspend fun send(id:Int,bytes:ByteArray){
                if(!next(">$id").contentEquals(bytes)) { mismatch=true; error("Wrong outgoing frame") }
            }
            override suspend fun receive(id:Int):ByteArray {
                val b=next("<$id")
                if(tamper && steps.size==1) b[b.lastIndex]=(b.last().toInt() xor 1).toByte()
                return b
            }
        }
        val trace=mutableListOf<String>()
        val auth=StandardAuth(key,trace={trace.add(it);Unit},random={b->b.indices.forEach{b[it]=(it+30).toByte()}})
        var out:Result<MiotUpdate>?=null
        val task:suspend () -> MiotUpdate = { LocalWrite.write(mock,0x5910,setOf(16,25,26,27),auth,f,value) }
        task.startCoroutine(object:Continuation<MiotUpdate>{
            override val context=EmptyCoroutineContext
            override fun resumeWith(result:Result<MiotUpdate>){out=result}
        })
        val result=checkNotNull(out)
        check(!mismatch)
        check(result.isSuccess==ok) { "Unexpected result $spec: $result" }
        if(ok) {
            check(result.getOrThrow().values==mapOf(f to value))
            check(steps.isEmpty())
        } else check(trace.none{it.startsWith("SET VERIFIED")})
        check(key.all{it.toInt()==0})
        if(spec=="7-6-85-85-85-0" || spec=="7-7-165-85-85-0") check(trace.none{it.startsWith("SET REQUEST")})
    }
    exercise("7-6-85-86-86-0",Field.STRENGTH,86,true)
    exercise("7-4-0-1-1-0",Field.PERSONAL_SURFACE,1,true)
    exercise("7-7-85-81-81-0",Field.YAWING,81,true)
    exercise("7-8-81-85-85-0",Field.SPEED,85,true)
    exercise("7-6-85-86-85-0",Field.STRENGTH,86,false)
    exercise("7-6-85-85-85-0",Field.STRENGTH,85,true)
    exercise("7-7-165-85-85-0",Field.YAWING,85,false)
    exercise("7-6-85-86-86-1",Field.STRENGTH,86,false)
    exercise("7-6-85-86-86-0",Field.STRENGTH,86,false,true)
    println("SET encoder, allowlist, 4 roundtrips, no-op, special value refusal, readback mismatch, wrong TID, damaged reply PASS (synthetic)")
}
