package com.venice.fakelag.net

import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.PriorityQueue
import kotlin.random.Random

class Engine(private val service: VpnService, tun: ParcelFileDescriptor) {

    enum class Mode { OFF, CHOKE, FREEZE }
    enum class Dir { UP, DOWN, BOTH }

    companion object {
        const val PORT_LO = 10000
        const val PORT_HI = 13010
        val MY_IP = byteArrayOf(10, 8, 0, 2)
        const val MY_IP_INT = 0x0A080002
    }

    private val out = FileOutputStream(tun.fileDescriptor)
    private val input = FileInputStream(tun.fileDescriptor)
    private val wl = Any()
    private val ql = Object()
    private val held = PriorityQueue<Held>(compareBy { it.due })
    private val udpFlows = HashMap<FlowKey, DatagramSocket>()
    private val tcpFlows = HashMap<FlowKey, Tcp>()
    private val rnd = Random(System.nanoTime())

    @Volatile private var running = true
    @Volatile var mode = Mode.OFF
    @Volatile var dir = Dir.BOTH
    @Volatile var delayMs = 300
    @Volatile var lossPct = 20
    @Volatile private var freezeUntil = 0L

    private class Held(val pkt: ByteArray, val due: Long)

    fun start() {
        Thread({ readLoop() }, "fl-read").apply { isDaemon = true }.start()
        Thread({ flushLoop() }, "fl-flush").apply { isDaemon = true }.start()
        Thread({ reapLoop() }, "fl-reap").apply { isDaemon = true }.start()
    }

    fun stop() {
        running = false
        synchronized(ql) { ql.notifyAll() }
        udpFlows.values.forEach { runCatching { it.close() } }
        tcpFlows.values.forEach { runCatching { it.close() } }
    }

    fun freeze(ms: Long) {
        freezeUntil = SystemClock.elapsedRealtime() + ms
    }

    fun choke(ms: Long) {
        val prev = mode
        mode = Mode.CHOKE
        Thread {
            Thread.sleep(ms)
            if (mode == Mode.CHOKE) mode = prev
        }.start()
    }

    // ---------- lectura del TUN ----------

    private fun readLoop() {
        val buf = ByteArray(32768)
        while (running) {
            val n = try { input.read(buf) } catch (e: Exception) { break }
            if (n <= 0) continue
            if (Ip.version(buf) != 4) continue
            handle(buf.copyOf(n))
        }
    }

    private fun handle(p: ByteArray) {
        val hl = Ip.ihl(p)
        if (p.size < hl + 8) return
        val up = Ip.ipInt(p, 12) == MY_IP_INT
        val key = if (up)
            FlowKey(Ip.proto(p), Ip.ipInt(p, 12), Ip.port(p, hl), Ip.ipInt(p, 16), Ip.port(p, hl + 2))
        else
            FlowKey(Ip.proto(p), Ip.ipInt(p, 12), Ip.port(p, hl), Ip.ipInt(p, 16), Ip.port(p, hl + 2))

        when (Ip.proto(p)) {
            Ip.UDP -> udp(p, hl, up, key)
            Ip.TCP -> tcp(p, hl, up, key)
        }
    }

    private fun game(up: Boolean, key: FlowKey): Boolean {
        val a = if (up) key.dstPort else key.srcPort
        val b = if (up) key.srcPort else key.dstPort
        return a in PORT_LO..PORT_HI || b in PORT_LO..PORT_HI
    }

    private fun frozen(up: Boolean): Boolean {
        if (SystemClock.elapsedRealtime() >= freezeUntil) return false
        return when (dir) {
            Dir.BOTH -> true
            Dir.UP -> up
            Dir.DOWN -> !up
        }
    }

    private fun impaired(up: Boolean): Boolean {
        if (mode == Mode.OFF) return false
        return when (dir) {
            Dir.BOTH -> true
            Dir.UP -> up
            Dir.DOWN -> !up
        }
    }

    /** Decide si el paquete de juego se descarta, se retiene o sale ya. */
    private fun gate(p: ByteArray, up: Boolean, isGame: Boolean) {
        if (!isGame || !impaired(up)) { transmit(p); return }
        if (frozen(up)) return
        if (mode == Mode.CHOKE) {
            if (rnd.nextInt(100) < lossPct) return
            if (delayMs > 0) {
                synchronized(ql) {
                    held.add(Held(p, SystemClock.elapsedRealtime() + delayMs))
                    ql.notifyAll()
                }
                return
            }
        }
        transmit(p)
    }

    private fun transmit(p: ByteArray) {
        synchronized(wl) { runCatching { out.write(p) } }
    }

    private fun flushLoop() {
        while (running) {
            var due: ByteArray? = null
            synchronized(ql) {
                val h = held.peek()
                if (h == null) ql.wait(60)
                else {
                    val w = h.due - SystemClock.elapsedRealtime()
                    if (w <= 0) { held.poll(); due = h.pkt } else ql.wait(minOf(w, 60))
                }
            }
            due?.let { transmit(it) }
        }
    }

    private fun reapLoop() {
        while (running) {
            Thread.sleep(20_000)
            val dead = tcpFlows.filter { !it.value.alive }.keys
            dead.forEach { tcpFlows.remove(it)?.close() }
            if (udpFlows.size > 200) {
                val old = udpFlows.keys.take(udpFlows.size - 200)
                old.forEach { udpFlows.remove(it)?.close() }
            }
        }
    }

    // ---------- UDP ----------

    private fun udp(p: ByteArray, hl: Int, up: Boolean, key: FlowKey) {
        val len = p.size - hl - 8
        if (len < 0) return
        if (up) {
            val sock = udpFlows[key] ?: newUdp(key)?.also { udpFlows[key] = it } ?: return
            val payload = ByteArray(len)
            System.arraycopy(p, hl + 8, payload, 0, len)
            gate(p, true, game(true, key))
            // el envío real va diferido para respetar el gate
            if (isHeld(p)) return
            runCatching {
                sock.send(DatagramPacket(payload, len, InetAddress.getByAddress(Ip.ipBytes(key.dstIp)), key.dstPort))
            }
        } else {
            if (!udpFlows.containsKey(key)) return
            gate(p, false, game(false, key))
        }
    }

    private fun isHeld(p: ByteArray): Boolean = false

    private fun newUdp(key: FlowKey): DatagramSocket? = runCatching {
        val s = DatagramSocket()
        service.protect(s)
        Thread({ udpRecv(s, key) }, "fl-udp-rx").apply { isDaemon = true }.start()
        s
    }.getOrNull()

    private fun udpRecv(s: DatagramSocket, key: FlowKey) {
        val buf = ByteArray(65535)
        while (running && !s.isClosed) {
            val d = DatagramPacket(buf, buf.size)
            if (runCatching { s.receive(d) }.isFailure) return
            val pkt = Ip.udp(
                Ip.ipBytes(key.dstIp), Ip.ipBytes(key.srcIp),
                key.dstPort, key.srcPort, buf, d.length
            )
            handle(pkt)
        }
    }

    // ---------- TCP ----------

    private fun tcp(p: ByteArray, hl: Int, up: Boolean, key: FlowKey) {
        if (!up) { transmit(p); return }
        val flags = p[hl + 13].toInt() and 0xFF
        val syn = flags and 0x02 != 0 && flags and 0x10 == 0
        if (syn) {
            if (tcpFlows.containsKey(key)) return
            val t = Tcp(key)
            tcpFlows[key] = t
            t.open()
            return
        }
        val f = tcpFlows[key] ?: return
        val seq = ((p[hl + 4].toInt() and 0xFF) shl 24) or ((p[hl + 5].toInt() and 0xFF) shl 16) or
                  ((p[hl + 6].toInt() and 0xFF) shl 8) or (p[hl + 7].toInt() and 0xFF)
        val len = p.size - hl - 20
        if (len > 0) f.fromApp(seq, p, hl + 20, len) else f.ackOnly()
        if (flags and 0x01 != 0) f.close()
    }

    private inner class Tcp(val key: FlowKey) {
        private val socket = Socket()
        private var mySeq = rnd.nextInt()
        private var theirNext = 0
        @Volatile var alive = true

        private val srcIp = Ip.ipBytes(key.dstIp)
        private val dstIp = Ip.ipBytes(key.srcIp)

        fun open() {
            Thread {
                try {
                    socket.soTimeout = 0
                    socket.connect(InetSocketAddress(InetAddress.getByAddress(srcIp), key.dstPort), 8000)
                    service.protect(socket)
                    theirNext = 1
                    emit(0x12, ByteArray(0), 0)     // SYN|ACK
                    pump()
                } catch (e: Exception) { reset() }
            }.apply { isDaemon = true }.start()
        }

        fun fromApp(seq: Int, p: ByteArray, off: Int, len: Int) {
            if (seq == theirNext) {
                runCatching { socket.getOutputStream().write(p, off, len) }
                theirNext += len
                ackOnly()
            } else {
                ackOnly()   // duplicado o fuera de orden: forzamos retransmisión
            }
        }

        fun ackOnly() = emit(0x10, ByteArray(0), 0)

        private fun pump() {
            val buf = ByteArray(1400)
            while (alive && running) {
                val n = try { socket.getInputStream().read(buf) } catch (e: Exception) { -1 }
                if (n < 0) { emit(0x11, ByteArray(0), 0); alive = false; return }
                if (n == 0) continue
                emit(0x18, buf, n)
            }
        }

        private fun emit(flags: Int, payload: ByteArray, len: Int) {
            val pkt = Ip.tcp(srcIp, dstIp, key.dstPort, key.srcPort, mySeq, theirNext, flags, payload, len)
            mySeq += len + if (flags and 0x02 != 0) 1 else 0
            transmit(pkt)
        }

        private fun reset() {
            alive = false
            emit(0x14, ByteArray(0), 0)
        }

        fun close() {
            alive = false
            runCatching { socket.close() }
        }
    }
}
