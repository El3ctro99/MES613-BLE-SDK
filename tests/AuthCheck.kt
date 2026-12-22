// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 El3ctro99.

package hu.mes613.probe
import kotlin.coroutines.*

// No radio or real user data. Generated independently with Node's crypto in fixture.cjs.
internal object AuthCheck {
    fun run(script:String, loginParcelSize:Int=18, expected:Map<Field,Int> = mapOf(Field.BATTERY to 42,Field.HEAD_PERCENT to 67)):Boolean = runCatching {
        for (mode in 0..2) {
            val steps=ArrayDeque(script.trim().lines())
            val mock=object:AuthLink {
                override suspend fun setup() {}
                fun next(marker:String):ByteArray {
                    val line=steps.removeFirst()
                    check(line.substringBefore(' ')==marker)
                    return line.substringAfter(' ').chunked(2).map{it.toInt(16).toByte()}.toByteArray()
                }
                override suspend fun send(id:Int,bytes:ByteArray){
                    check(next(">$id").contentEquals(bytes))
                }
                override suspend fun receive(id:Int):ByteArray {
                    val result=next("<$id")
                    if(mode==2 && steps.size==1) result[result.lastIndex]=(result.last().toInt() xor 1).toByte()
                    return result
                }
            }
            val key=ByteArray(12){(it+1).toByte()}
            if(mode==1) key[0]=0
            val stages=mutableListOf<String>()
            val auth=StandardAuth(key,loginParcelSize,{stages.add(it); Unit}){array->array.indices.forEach{array[it]=(it+30).toByte()}}
            var done=false
            val block:suspend ()->MiotUpdate={ LocalRead.read(mock,0x5910,setOf(16,25,26,27),auth,expected.keys) }
            block.startCoroutine(object:Continuation<MiotUpdate>{
                override val context=EmptyCoroutineContext
                override fun resumeWith(result:Result<MiotUpdate>){
                    done=when(mode){
                        0 -> steps.isEmpty() && result.getOrNull()?.values==expected
                        1 -> result.exceptionOrNull() is SecurityException && steps.first().startsWith(">25 ")
                        else -> result.exceptionOrNull() is org.bouncycastle.crypto.InvalidCipherTextException
                    }
                }
            })
            check(done && key.all{it.toInt()==0})
            check(stages.any{it.startsWith("05 ")})
            check(stages.any{it.startsWith("08 ")} == (mode!=1))
            check(stages.any{it.startsWith("13 ")} == (mode==0))
        }
        true
    }.getOrDefault(false)
}
