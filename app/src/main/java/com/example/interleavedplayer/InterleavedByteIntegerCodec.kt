package com.example.interleavedplayer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.security.MessageDigest

object InterleavedByteIntegerCodec {
    private val MAGIC = byteArrayOf(0x49, 0x56, 0x56, 0x32)
    private const val DIGEST_LENGTH = 32

    fun encodeFile(input: File): BigInteger = encode(input.readBytes())

    fun decodeToFile(encoded: BigInteger, output: File) {
        output.writeBytes(decode(encoded))
    }

    fun encode(bytes: ByteArray): BigInteger {
        val wire = ByteArrayOutputStream(bytes.size + 64)
        wire.write(MAGIC)
        writeUnsignedVarInt(wire, bytes.size.toLong())
        wire.write(bytes)
        wire.write(sha256(bytes))
        return BigInteger(1, wire.toByteArray())
    }

    fun decode(encoded: BigInteger): ByteArray {
        require(encoded.signum() > 0) { "Encoded value must be positive" }
        val raw = toUnsignedBytes(encoded)
        val input = ByteArrayInputStream(raw)
        require(input.readFully(MAGIC.size).contentEquals(MAGIC)) {
            "Not an Integer Video Vault V2 integer"
        }
        val length = readUnsignedVarInt(input)
        require(length <= Int.MAX_VALUE.toLong()) { "Decoded file is too large" }
        val bytes = ByteArray(length.toInt())
        input.readFullyInto(bytes)
        val expectedDigest = input.readFully(DIGEST_LENGTH)
        require(input.read() == -1) { "Trailing data after integer payload" }
        require(MessageDigest.isEqual(expectedDigest, sha256(bytes))) {
            "Checksum mismatch: integer is damaged or incomplete"
        }
        return bytes
    }

    fun decimalDigits(encoded: BigInteger): Int = encoded.toString(10).length

    private fun toUnsignedBytes(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        return if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
    }

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun writeUnsignedVarInt(output: ByteArrayOutputStream, value: Long) {
        var remaining = value
        while (remaining >= 0x80) {
            output.write(((remaining and 0x7F) or 0x80).toInt())
            remaining = remaining ushr 7
        }
        output.write(remaining.toInt())
    }

    private fun readUnsignedVarInt(input: ByteArrayInputStream): Long {
        var result = 0L
        var shift = 0
        repeat(10) {
            val next = input.read()
            require(next >= 0) { "Truncated length" }
            result = result or ((next and 0x7F).toLong() shl shift)
            if ((next and 0x80) == 0) return result
            shift += 7
        }
        error("Length varint is too long")
    }

    private fun ByteArrayInputStream.readFully(count: Int): ByteArray {
        val result = ByteArray(count)
        readFullyInto(result)
        return result
    }

    private fun ByteArrayInputStream.readFullyInto(result: ByteArray) {
        var offset = 0
        while (offset < result.size) {
            val n = read(result, offset, result.size - offset)
            require(n > 0) { "Truncated integer payload" }
            offset += n
        }
    }
}
