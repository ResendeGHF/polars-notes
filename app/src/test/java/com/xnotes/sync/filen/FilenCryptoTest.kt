package com.xnotes.sync.filen

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks v2 auth/name hashing and v3 Argon2id against external reference vectors, plus metadata and chunk round trips.
 * Uses only JVM crypto. */
class FilenCryptoTest {
    @Test
    fun deriveAuthV2MatchesReferenceVector() {
        val derived = FilenCrypto.deriveAuth("password123", "abcdef0123456789", 2)
        assertEquals("fb34609067d8098326ea35434abf1317759e63d5452a3f3adddd0bbd09c70789", derived.masterKey)
        assertEquals(
            "dfd114da124ca18a4d3fe660bd8c2dc979c533cbce0ed52ead7920ee0e1336679ad031e8b7ef640c530585573a39cf5332dbc84fbcf5775f7029f2610b7e5ec9",
            derived.password,
        )
    }

    @Test
    fun deriveAuthV3MatchesArgon2idReferenceVector() {
        // Argon2id v1.3, t=3, m=65536 KiB, p=4, salt hex-decoded, 64-byte output split in half.
        val h = FilenCrypto.deriveAuth("password123", "00112233445566778899aabbccddeeff", 3)
        assertEquals("b2ca0e49e9482d9043fd0f21241f65f074c8d6c3ccf58d811c020c8d3fe96843", h.masterKey)
        assertEquals("39c87c0c88621fc267b10024bf67a6a2bdc2ee15b6988958f59e2ba39b09ed1e", h.password)
    }

    @Test
    fun hashFileNameLowercasesAndMatchesReference() {
        assertEquals("540d06626d78f30a854eaa7b31fb01bf31789c8b", FilenCrypto.hashFileNameV2("Note.xnote"))
    }

    @Test
    fun metadataEncryptionRoundTripsWithTheRightMasterKey() {
        val key = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val enc = FilenCrypto.encryptMetadata("{\"name\":\"Notes.xnote\"}", key)
        assertEquals("{\"name\":\"Notes.xnote\"}", FilenCrypto.decryptMetadata(enc, listOf("wrong", key)))
        assertEquals(null, FilenCrypto.decryptMetadata(enc, listOf("wrong")))
    }

    @Test
    fun chunkEncryptionRoundTrips() {
        val key = FilenCrypto.generateFileKey()
        val plaintext = "the quick brown fox".repeat(5000).toByteArray()
        val decrypted = FilenCrypto.decryptChunk(FilenCrypto.encryptChunk(plaintext, key), key)
        assertArrayEquals(plaintext, decrypted)
    }
}
