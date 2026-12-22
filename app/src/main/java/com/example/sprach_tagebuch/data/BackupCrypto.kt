package com.example.sprach_tagebuch.data

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPasswordException : IOException("Falsches Passwort")
class BrokenBackupException(message: String) : IOException(message)

/*
 * Aufbau der Datei: Kennung, Salt (16), Nonce-Anfang (7), danach Blöcke aus
 * [letzter Block? 1 Byte][Länge 4 Byte][AES-256-GCM-Daten]. Blocknummer und Schlusskennzeichen
 * stecken in der Nonce, deshalb fallen vertauschte, fehlende und abgeschnittene Blöcke auf.
 */
private val MAGIC = "STBACKUP1".toByteArray()
private const val SALT_SIZE = 16
private const val PREFIX_SIZE = 7
private const val TAG_SIZE = 16
private const val BLOCK_SIZE = 256 * 1024
private const val ITERATIONS = 310_000

private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
    val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
    val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    return SecretKeySpec(key, "AES")
}

private fun cipher(mode: Int, key: SecretKeySpec, prefix: ByteArray, block: Int, last: Boolean): Cipher {
    val nonce = ByteBuffer.allocate(12).put(prefix).putInt(block).put(if (last) 1 else 0).array()
    return Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(TAG_SIZE * 8, nonce)) }
}

/** Verschlüsselt alles, was hineingeschrieben wird. Erst [close] macht die Sicherung vollständig. */
class EncryptingStream(private val out: OutputStream, password: String) : OutputStream() {
    private val prefix = ByteArray(PREFIX_SIZE)
    private val key: SecretKeySpec
    private val buffer = ByteArray(BLOCK_SIZE)
    private var used = 0
    private var block = 0
    private var closed = false

    init {
        val salt = ByteArray(SALT_SIZE)
        SecureRandom().run { nextBytes(salt); nextBytes(prefix) }
        key = deriveKey(password, salt)
        out.write(MAGIC)
        out.write(salt)
        out.write(prefix)
    }

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(b: ByteArray, off: Int, len: Int) {
        var from = off
        var left = len
        while (left > 0) {
            if (used == buffer.size) writeBlock(last = false)
            val count = minOf(left, buffer.size - used)
            System.arraycopy(b, from, buffer, used, count)
            used += count
            from += count
            left -= count
        }
    }

    private fun writeBlock(last: Boolean) {
        val data = cipher(Cipher.ENCRYPT_MODE, key, prefix, block++, last).doFinal(buffer, 0, used)
        out.write(ByteBuffer.allocate(5).put(if (last) 1 else 0).putInt(data.size).array())
        out.write(data)
        used = 0
    }

    override fun close() {
        if (closed) return
        closed = true
        out.use {
            writeBlock(last = true)
            it.flush()
        }
    }
}

/** Entschlüsselt blockweise und meldet falsches Passwort und beschädigte Dateien getrennt. */
class DecryptingStream(source: InputStream, password: String) : InputStream() {
    private val input = DataInputStream(source.buffered())
    private val prefix = ByteArray(PREFIX_SIZE)
    private val key: SecretKeySpec
    private var data = ByteArray(0)
    private var position = 0
    private var block = 0
    private var finished = false

    init {
        val magic = ByteArray(MAGIC.size)
        val salt = ByteArray(SALT_SIZE)
        try {
            input.readFully(magic)
            if (!magic.contentEquals(MAGIC)) throw BrokenBackupException("Keine Sicherung")
            input.readFully(salt)
            input.readFully(prefix)
        } catch (_: EOFException) {
            throw BrokenBackupException("Datei unvollständig")
        }
        key = deriveKey(password, salt)
        readBlock()
    }

    private fun readBlock() {
        try {
            val last = input.readByte().toInt() == 1
            val size = input.readInt()
            if (size !in TAG_SIZE..BLOCK_SIZE + TAG_SIZE) throw BrokenBackupException("Blocklänge")
            val encrypted = ByteArray(size).also(input::readFully)
            data = cipher(Cipher.DECRYPT_MODE, key, prefix, block, last).doFinal(encrypted)
            position = 0
            block++
            finished = last
        } catch (_: EOFException) {
            throw BrokenBackupException("Datei unvollständig")
        } catch (_: AEADBadTagException) {
            throw if (block == 0) WrongPasswordException() else BrokenBackupException("Daten beschädigt")
        }
    }

    private fun fill(): Boolean {
        while (position == data.size) {
            if (finished) return false
            readBlock()
        }
        return true
    }

    override fun read(): Int = if (fill()) data[position++].toInt() and 0xFF else -1

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (!fill()) return -1
        val count = minOf(len, data.size - position)
        System.arraycopy(data, position, b, off, count)
        position += count
        return count
    }

    override fun close() = input.close()
}
