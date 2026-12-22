// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 El3ctro99.

package hu.mes613.probe

import android.annotation.SuppressLint
import android.bluetooth.*
import java.util.UUID
import kotlin.coroutines.*

// Main-looper only. One outstanding GATT operation; notifications can race write completion.
@SuppressLint("MissingPermission")
internal class AndroidLink(val gatt:BluetoothGatt,val service:BluetoothGattService, private val trace:(String)->Unit={}, ids:List<Int> = listOf(0x10,0x19,0x1a,0x1b)):AuthLink {
    private val paths=ids.associateWith {
        checkNotNull(service.getCharacteristic(UUID.fromString("000000${it.toString(16)}-0000-1000-8000-00805f9b34fb")))
    }
    private var stopped=false
    private var completion:Continuation<Unit>?=null
    private var expected:Any?=null
    private var waiting:Continuation<ByteArray>?=null
    private var wanted=0
    private val queue=mutableListOf<Pair<Int,ByteArray>>()
    private suspend fun operation(target:Any,start:()->Boolean) {
        check(!stopped && completion==null)
        suspendCoroutine<Unit>{ c ->
            check(start())
            expected=target
            completion=c
        }
    }
    fun complete(target:Any,success:Boolean) {
        if(stopped || target!==expected) return
        val cont=completion ?: return
        completion=null
        expected=null
        if(!success) trace("GATT operation failed")
        if(success) cont.resume(Unit) else cont.resumeWithException(IllegalStateException())
    }
    override suspend fun setup(){
        trace("Request MTU")
        operation(gatt){gatt.requestMtu(247)}
        trace("MTU ready")
        val cccd=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        for(c in paths.values) {
            trace("CCCD • ${c.uuid.toString().substring(4,8)}")
            val d=checkNotNull(c.getDescriptor(cccd))
            operation(d){
                gatt.setCharacteristicNotification(c,true) &&
                  gatt.writeDescriptor(d,BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)==0
            }
        }
    }
    override suspend fun send(id:Int,bytes:ByteArray){
        trace("TX • ${id.toString(16)} • ${bytes.size} bytes")
        val c=paths.getValue(id)
        operation(c){gatt.writeCharacteristic(c,bytes,BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)==0}
    }
    fun notifyValue(c:BluetoothGattCharacteristic,data:ByteArray){
        if(stopped) return
        val id=paths.entries.firstOrNull{ it.value===c }?.key ?: return
        trace("RX • ${id.toString(16)} • ${data.size} bytes")
        val receiver=waiting
        if(id==wanted && receiver!=null){
            waiting=null
            receiver.resume(data)
        } else if(queue.size<24) queue.add(id to data)
        else cancel()
    }
    override suspend fun receive(id:Int):ByteArray {
        check(!stopped && waiting==null)
        val index=queue.indexOfFirst{it.first==id}
        if(index>=0) return queue.removeAt(index).second
        return suspendCoroutine { wanted=id; waiting=it }
    }
    fun cancel(){
        if(stopped) return
        stopped=true
        queue.forEach{it.second.fill(0)}
        queue.clear()
        completion?.resumeWithException(IllegalStateException())
        waiting?.resumeWithException(IllegalStateException())
        completion=null
        waiting=null
    }
}
