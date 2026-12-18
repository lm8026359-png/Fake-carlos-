package com.venice.fakelag.net

object Ip {
    const val TCP = 6
    const val UDP = 17

    fun version(p: ByteArray): Int = (p[0].toInt() ushr 4) and 0xF
    fun ihl(p: ByteArray): Int = (p[0].toInt() and 0xF) * 4
    fun proto(p: ByteArray): Int = p[9].toInt() and 0xFF
    fun ipInt(p: ByteArray, off: Int): Int =
        ((p[off].toInt() and 0xFF) shl 24) or ((p[off + 1].toInt() and 0xFF) shl 16) or
        ((p[off + 2].toInt() and 0xFF) shl 8) or (p[off + 3].toInt() and 0xFF)

    fun port(p: ByteArray, off: Int): Int =
        ((p[off].toInt() and 0xFF) shl 8) or (p[off + 1].toInt() and 0xFF)

    fun ipBytes(i: Int): ByteArray = byteArrayOf(
        (i ushr 24).toByte(), (i ushr 16).toByte(), (i ushr 8).toByte(), i.toByte()
    )

    private fun sum(b: ByteArray, off: Int, len: Int): Int {
        var s = 0L
        var i = off
        val end = off + len
        while (i + 1 < end) {
            s += ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) s += (b[i].toInt() and 0xFF) shl 8
        while ((s ushr 16) != 0L) s = (s and 0xFFFF) + (s ushr 16)
        return s.inv().toInt() and 0xFFFF
    }

    private fun l4(src: ByteArray, dst: ByteArray, proto: Int, l4: ByteArray): Int {
        val ph = ByteArray(12 + l4.size)
        System.arraycopy(src, 0, ph, 0, 4)
        System.arraycopy(dst, 0, ph, 4, 4)
        ph[9] = proto.toByte()
        ph[10] = (l4.size ushr 8).toByte()
        ph[11] = l4.size.toByte()
        System.arraycopy(l4, 0, ph, 12, l4.size)
        return sum(ph, 0, ph.size)
    }

    /** Construye un paquete IPv4 completo a partir de un segmento L4 ya armado. */
    fun build(src: ByteArray, dst: ByteArray, proto: Int, l4: ByteArray): ByteArray {
        val total = 20 + l4.size
        val p = ByteArray(total)
        p[0] = 0x45
        p[2] = (total ushr 8).toByte()
        p[3] = total.toByte()
        p[6] = 0x40                       // DF
        p[8] = 64                         // TTL
        p[9] = proto.toByte()
        System.arraycopy(src, 0, p, 12, 4)
        System.arraycopy(dst, 0, p, 16, 4)
        val hc = sum(p, 0, 20)
        p[10] = (hc ushr 8).toByte()
        p[11] = hc.toByte()
        System.arraycopy(l4, 0, p, 20, l4.size)
        return p
    }

    fun udp(srcIp: ByteArray, dstIp: ByteArray, sp: Int, dp: Int, payload: ByteArray, len: Int): ByteArray {
        val u = ByteArray(8 + len)
        u[0] = (sp ushr 8).toByte(); u[1] = sp.toByte()
        u[2] = (dp ushr 8).toByte(); u[3] = dp.toByte()
        u[4] = ((8 + len) ushr 8).toByte(); u[5] = (8 + len).toByte()
        System.arraycopy(payload, 0, u, 8, len)
        var ck = l4(srcIp, dstIp, UDP, u)
        if (ck == 0) ck = 0xFFFF
        u[6] = (ck ushr 8).toByte(); u[7] = ck.toByte()
        return build(srcIp, dstIp, UDP, u)
    }

    fun tcp(
        srcIp: ByteArray, dstIp: ByteArray, sp: Int, dp: Int,
        seq: Int, ack: Int, flags: Int, payload: ByteArray, len: Int
    ): ByteArray {
        val t = ByteArray(20 + len)
        t[0] = (sp ushr 8).toByte(); t[1] = sp.toByte()
        t[2] = (dp ushr 8).toByte(); t[3] = dp.toByte()
        t[4] = (seq ushr 24).toByte(); t[5] = (seq ushr 16).toByte()
        t[6] = (seq ushr 8).toByte(); t[7] = seq.toByte()
        t[8] = (ack ushr 24).toByte(); t[9] = (ack ushr 16).toByte()
        t[10] = (ack ushr 8).toByte(); t[11] = ack.toByte()
        t[12] = 0x50
        t[13] = flags.toByte()
        t[14] = 0xFF.toByte(); t[15] = 0xFF.toByte()        // ventana completa
        System.arraycopy(payload, 0, t, 20, len)
        val ck = l4(srcIp, dstIp, TCP, t)
        t[16] = (ck ushr 8).toByte(); t[17] = ck.toByte()
        return build(srcIp, dstIp, TCP, t)
    }
}
