package com.soreverse.mcp.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HexCodecTest {
    @Test
    fun parsesAddressesWithPrefix() {
        assertEquals(0x1234L, HexCodec.long(" 0x1234 "))
    }

    @Test
    fun parsesSpacedCommaSeparatedBytes() {
        assertArrayEquals(byteArrayOf(0x01, 0xAF.toByte(), 0x20), HexCodec.bytes("01 af,20"))
    }

    @Test
    fun rejectsMalformedHex() {
        assertNull(HexCodec.bytes("123"))
        assertNull(HexCodec.bytes("zz"))
        assertNull(HexCodec.long("0xnope"))
    }

    @Test
    fun rejectsBlankPrefixedAndOddLength() {
        // Rust 路径里「空数组 = 无效」与这几条同语义（HexCodec.bytes 里做了映射）
        assertNull(HexCodec.bytes(""))
        assertNull(HexCodec.bytes("   \n\t"))
        assertNull(HexCodec.bytes("0x01"))
        assertNull(HexCodec.bytes("01 2"))
        assertEquals("", HexCodec.hex(ByteArray(0)))
    }

    @Test
    fun hexBytesRoundTrip() {
        val data = ByteArray(256) { it.toByte() }
        val s = HexCodec.hex(data)
        assertEquals(512, s.length)
        assertEquals("0", s.substring(0, 1))
        assertArrayEquals(data, HexCodec.bytes(s))
        assertArrayEquals(byteArrayOf(0, 15, 16, -1), HexCodec.bytes("00 0F 10,ff\n"))
    }
}
