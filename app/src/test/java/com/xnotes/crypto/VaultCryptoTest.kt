package com.xnotes.crypto

import com.xnotes.core.vault.VaultNames
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class VaultCryptoTest {

    private val params = VaultCrypto.Params(8 * 1024, 1, 1)

    @Test
    fun roundTripKeepsPlaintextOffTheCiphertext() {
        val password = "correct horse".toCharArray()
        val created = VaultCrypto.create(password, params)
        val key = VaultCrypto.open(created.header, password.copyOf())
        assertArrayEquals(created.dataKey, key)

        val plain = "a note that must not land on disk".toByteArray()
        val cipher = ByteArrayOutputStream()
        VaultCrypto.encryptFile(key, cipher) { it.write(plain) }
        val stored = cipher.toByteArray()
        assertFalse(String(stored, Charsets.ISO_8859_1).contains("must not land"))

        val opened = VaultCrypto.decryptFile(key, ByteArrayInputStream(stored)).readBytes()
        assertArrayEquals(plain, opened)
        password.fill('\u0000')
        created.dataKey.fill(0)
        key.fill(0)
        opened.fill(0)
    }

    @Test
    fun hostileCostParametersAreRejectedBeforeArgon2() {
        val created = VaultCrypto.create("right-password".toCharArray(), params)
        // Header layout: magic(4), version(1), lanes(1), memoryKiB(4), iterations(4), ...
        val header = created.header.copyOf()
        header[6] = 0x7f
        header[7] = 0xff.toByte()
        header[8] = 0xff.toByte()
        header[9] = 0xff.toByte()
        assertThrows(VaultCrypto.Rejected::class.java) {
            VaultCrypto.open(header, "right-password".toCharArray())
        }
        created.dataKey.fill(0)
    }

    @Test
    fun wrongPasswordAndTamperAreRejected() {
        val created = VaultCrypto.create("right-password".toCharArray(), params)
        assertThrows(VaultCrypto.Rejected::class.java) {
            VaultCrypto.open(created.header, "wrong-password".toCharArray())
        }
        val cipher = ByteArrayOutputStream()
        VaultCrypto.encryptFile(created.dataKey, cipher) { it.write(byteArrayOf(1, 2, 3, 4)) }
        val stored = cipher.toByteArray()
        stored[stored.lastIndex] = (stored[stored.lastIndex].toInt() xor 0x01).toByte()
        assertThrows(VaultCrypto.Rejected::class.java) {
            VaultCrypto.decryptFile(created.dataKey, ByteArrayInputStream(stored)).readBytes()
        }
    }

    @Test
    fun v2VaultCreatesOpaqueDeterministicNamesBoundToTheirFolder() {
        val created = VaultCrypto.create("correct horse".toCharArray(), params)
        val key = created.dataKey
        try {
            assertTrue(VaultCrypto.isObfuscatedHeader(created.header))
            val root = VaultCrypto.rootDirId(key)
            assertEquals(32, root.length)

            val physical = VaultCrypto.encryptFileName(key, root, "Homework.pnote")
            assertTrue(physical.startsWith("xf."))
            assertFalse(physical.contains("Homework"))
            assertTrue(VaultNames.isEncryptedFile(physical))
            assertEquals(physical, VaultCrypto.encryptFileName(key, root, "Homework.pnote"))
            assertEquals("Homework.pnote", VaultCrypto.decryptFileName(key, root, physical))
            assertNull("another directory's key must not reveal the name", VaultCrypto.decryptFileName(key, "0".repeat(32), physical))

            val parsed = VaultNames.parseFile(physical)!!
            val bad = VaultNames.filePhysical(parsed.nonceHex, parsed.cipherHex.dropLast(1) + if (parsed.cipherHex.last() == '0') '1' else '0')
            assertNull(VaultCrypto.decryptFileName(key, root, bad))

            val dirId = VaultCrypto.newDirId()
            val dirPhysical = VaultCrypto.encryptDirName(key, root, "Physics", dirId)
            assertTrue(VaultNames.isEncryptedDir(dirPhysical))
            assertFalse(dirPhysical.contains("Physics"))
            assertEquals("Physics" to dirId, VaultCrypto.decryptDirName(key, root, dirPhysical))
            assertNull(VaultCrypto.decryptDirName(key, root, dirPhysical.replace(dirId, "0".repeat(32))))

            val tagged = VaultNames.withFileSuffix(physical, " (Pixel 8)")
            assertNotNull(tagged)
            val base = VaultCrypto.decryptFileName(key, root, tagged!!)!!
            assertEquals("Homework (Pixel 8).pnote", VaultNames.displayName(base, tagged))
            assertEquals("Homework_2.pnote", VaultNames.displayName(base, VaultNames.withFileSuffix(physical, "_2")!!))
        } finally {
            created.dataKey.fill(0)
        }
    }

    @Test
    fun legacyV1HeadersStillOpenAsPlaintextNameVaultsAndCannotBeDowngraded() {
        val legacyCreated = VaultCrypto.createLegacy("correct horse".toCharArray(), params)
        try {
            assertFalse(VaultCrypto.isObfuscatedHeader(legacyCreated.header))
            assertArrayEquals(legacyCreated.dataKey, VaultCrypto.open(legacyCreated.header, "correct horse".toCharArray()))
        } finally {
            legacyCreated.dataKey.fill(0)
        }
        val created = VaultCrypto.create("correct horse".toCharArray(), params)
        try {
            val downgraded = created.header.copyOf().also { it[4] = 1 }
            assertThrows(VaultCrypto.Rejected::class.java) {
                VaultCrypto.open(downgraded, "correct horse".toCharArray())
            }
        } finally {
            created.dataKey.fill(0)
        }
    }
}
