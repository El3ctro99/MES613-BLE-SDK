// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 El3ctro99.
// Upstream portions: Copyright (c) 2026 hass-miot-ble contributors. MIT, see licenses/hass-miot-ble-LICENSE.txt.

package hu.mes613.probe

// Non-mesh login and read-only framing adapted from orangeboyChen/hass-miot-ble
// (397874b, protocol/session.py, crypto.py and tlv.py). MIT, see licenses.
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.modes.CCMBlockCipher
import org.bouncycastle.crypto.params.*

interface AuthLink {
    suspend fun setup()
    suspend fun send(id:Int, bytes:ByteArray)
    suspend fun receive(id:Int): ByteArray
}

internal fun octets(vararg values:Int) = ByteArray(values.size){ values[it].toByte() }
private fun ByteArray.word(at:Int) = (this[at].toInt() and 255) or ((this[at+1].toInt() and 255) shl 8)
private val ready = octets(0,0,1,1)
private val ok = octets(0,0,1,0)
private val ack = octets(0,0,3,0)

private suspend fun AuthLink.transfer(id:Int, kind:Int, body:ByteArray, parcelSize:Int=18) {
    require(parcelSize in 18..242)
    val count = (body.size+parcelSize-1)/parcelSize
    require(count in 1..16)
    send(id,octets(0,0,0,kind,count,0))
    check(receive(id).contentEquals(ready))
    repeat(count) { i ->
        send(id,octets(i+1,0)+body.copyOfRange(i*parcelSize,minOf(body.size,(i+1)*parcelSize)))
    }
    check(receive(id).contentEquals(ok))
}
private suspend fun AuthLink.accept(id:Int, kind:Int, max:Int): ByteArray {
    val start=receive(id)
    require(start.size>=4 && start.word(0)==0 && start[3].toInt()==kind)
    if(start[2].toInt()==2){
        require(start.size in 5..max+4)
        send(id,ack)
        return start.copyOfRange(4,start.size)
    }
    require(start.size==6 && start[2].toInt()==0)
    val count=start.word(4)
    require(count in 1..16)
    send(id,ready)
    var result=byteArrayOf()
    repeat(count){ i ->
        val part=receive(id)
        require(part.size>=3 && part.word(0)==i+1 && result.size+part.size-2<=max)
        result+=part.copyOfRange(2,part.size)
    }
    send(id,ok)
    return result
}

private class Keys(token:ByteArray, app:ByteArray, device:ByteArray) : java.io.Closeable {
    private val secret=ByteArray(40)
    init {
        val hkdf=HKDFBytesGenerator(SHA256Digest())
        hkdf.init(HKDFParameters(token,app+device,"mible-login-info".toByteArray()))
        hkdf.generateBytes(secret,0,secret.size)
    }
    fun proof(fromApp:Boolean, message:ByteArray):ByteArray {
        val mac=Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret,if(fromApp)16 else 0,16,"HmacSHA256"))
        return mac.doFinal(message)
    }
    fun process(outgoing:Boolean, counter:Int, bytes:ByteArray):ByteArray {
        require(counter in 0..65535)
        val nonce=ByteArray(12)
        val offset=if(outgoing)36 else 32
        secret.copyInto(nonce,0,offset,offset+4)
        nonce[8]=counter.toByte()
        nonce[9]=(counter shr 8).toByte()
        val key=KeyParameter(secret,if(outgoing)16 else 0,16)
        val cipher=CCMBlockCipher.newInstance(AESEngine.newInstance())
        cipher.init(outgoing,AEADParameters(key,32,nonce))
        val out=ByteArray(cipher.getOutputSize(bytes.size))
        val written=cipher.processBytes(bytes,0,bytes.size,out,0)
        check(written+cipher.doFinal(out,written)==out.size)
        return out
    }
    override fun close()=secret.fill(0)
}

internal class StandardAuth(private val token:ByteArray,
    private val loginParcelSize:Int=18,
    private val trace:(String)->Unit={},
    private val random:(ByteArray)->Unit={SecureRandom().nextBytes(it)}) : LocalAuth<AuthLink> {
    private var used=false
    override suspend fun open(link:AuthLink):VerifiedSession {
        check(!used && token.size in setOf(12,16) && token.any{it.toInt()!=0})
        used=true
        var pending:Keys?=null
        try {
            trace("01 GATT setup")
            link.setup()
            trace("02 GATT ready")
            val app=ByteArray(16).also(random)
            trace("03 Login request")
            link.send(0x10,octets(0x24,0,0,0))
            link.transfer(0x19,11,app,loginParcelSize)
            trace("04 App random accepted")
            val device=link.accept(0x19,13,16)
            require(device.size==16)
            trace("05 Device random received")
            val proof=link.accept(0x19,12,32)
            val keys=Keys(token,app,device)
            pending=keys
            if(!MessageDigest.isEqual(keys.proof(false,device+app),proof))
                throw SecurityException("Device proof rejected")
            trace("06 Device HMAC verified")
            link.transfer(0x19,10,keys.proof(true,app+device),loginParcelSize)
            trace("07 App proof sent")
            if(!link.receive(0x10).contentEquals(octets(0x21,0,0,0)))
                throw SecurityException("Login rejected")
            trace("08 BLE login accepted")
            val session=ReadSession(keys,link,trace)
            session.start()
            pending=null
            return session
        } finally {
            pending?.close()
            token.fill(0)
        }
    }
}

private class ReadSession(val keys:Keys,val link:AuthLink,val trace:(String)->Unit):VerifiedSession {
    private var tx=0
    private var rx=-1
    private var closed=false
    private var nextTid=178
    private suspend fun send(plain:ByteArray) {
        check(!closed && tx in 0..23)
        val n=tx++
        link.transfer(0x1a,0,octets(n,0)+keys.process(true,n,plain))
    }
    private suspend fun receive():ByteArray {
        val data=link.accept(0x1b,0,261)
        require(data.size>=11)
        val n=data.word(0)
        check(n>rx)
        val plain=keys.process(false,n,data.copyOfRange(2,data.size))
        rx=n
        return plain
    }
    suspend fun start(){
        trace("09 Starting MIoT session")
        send(octets(5,32,177,0,240))
        val response=receive()
        trace("10 MIoT opening response authenticated")
        try {
            check(response.size>=5 && response[0].toInt() and 255 == response.size &&
                response[1].toInt()==32 && response.word(2)==177 && response[4]==0xf0.toByte())
        } finally { response.fill(0) }
    }
    override suspend fun readVerified(fields:Set<Field>):ByteArray {
        require(LocalRead.allowed(fields))
        trace("11 Request properties • " + fields.joinToString { "${it.siid}/${it.piid}" })
        val tid=nextTid++
        val pairs=fields.sortedBy{it.siid}.flatMap {listOf(it.siid,it.piid,it.piid shr 8)}
        send(octets(6+pairs.size,32,tid,0,2,fields.size)+pairs.map{it.toByte()}.toByteArray())
        repeat(5) {
            val value=receive()
            trace("12 Verified MIoT integrity • ${value.size} bytes")
            if(value.size>=6 && value.word(2)==tid && value[4].toInt()==3) {
                trace("13 MIoT transaction matched")
                // Only report the metadata of the exact requested experimental field.
                // No raw packet, token or key is logged. Metadata semantics are not assumed.
                val f=fields.singleOrNull()
                if(f?.experimental==true) {
                    if(value.size>=13 && (value[0].toInt() and 255)==value.size &&
                        value[1].toInt()==32 && value[5].toInt()==1 &&
                        (value[6].toInt() and 255)==f.siid && value.word(7)==f.piid) {
                        trace("EXPERIMENTAL META (${f.siid}/${f.piid}) • meta=${value.word(9)} • length=${value[11].toInt() and 255} • type=${value[12].toInt() and 255}")
                    } else trace("EXPERIMENTAL META (${f.siid}/${f.piid}) • unexpected or empty reply")
                }
                return value
            }
            value.fill(0)
        }
        error("No matching snapshot")
    }
    override suspend fun writeVerified(field:Field,value:Int):MiotUpdate {
        require(LocalWrite.allowed(field,value) && tx in 1..21)
        fun decodeAndClear(bytes:ByteArray):MiotUpdate = try {
            Miot.decode(bytes).also { require(it.snapshot && it.values.keys==setOf(field)) }
        } finally { bytes.fill(0) }
        val before=decodeAndClear(readVerified(setOf(field)))
        val old=before.values.getValue(field)
        check(LocalWrite.normalRead(field,old)) { "Unknown existing setting" }
        trace("SET BEFORE (${field.siid}/${field.piid}) • $old")
        if(old==value) {
            trace("SET SKIPPED • already at target")
            return before
        }
        val tid=nextTid++
        val packet=LocalWrite.packet(field,value,tid)
        trace("SET REQUEST (${field.siid}/${field.piid}) • $old -> $value")
        try { send(packet) } finally { packet.fill(0) }
        var matched=false
        repeat(5) {
            if(!matched) {
                val answer=receive()
                try {
                    if(LocalWrite.matchingAck(answer,tid,field)) {
                        matched=true
                        trace("SET REPLY • op=01 • TID=$tid • " + answer.copyOfRange(5,11).joinToString(" ") { "%02X".format(it.toInt() and 255) })
                    }
                } finally { answer.fill(0) }
            }
        }
        check(matched) { "No matching SET reply" }
        val after=decodeAndClear(readVerified(setOf(field)))
        val actual=after.values.getValue(field)
        trace("SET AFTER (${field.siid}/${field.piid}) • $actual")
        check(actual==value) { "Readback mismatch" }
        trace("SET VERIFIED • ${field.siid}/${field.piid} = $actual")
        return after
    }
    override fun close(){ closed=true; keys.close() }
}
