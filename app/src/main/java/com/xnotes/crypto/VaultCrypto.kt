package com.xnotes.crypto

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.xnotes.core.vault.VaultNames
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.modes.GCMSIVBlockCipher
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.KeyParameter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Seals a folder of notes with a password.
 *
 * AES-256-GCM is the content cipher. Each file is authenticated, so a flipped bit or a truncated
 * write is rejected before any plaintext is released. AES-XTS is the wrong tool here: it is a
 * sector cipher for disks, it does not authenticate, and equal plaintext blocks stay visible.
 * AES-256 keeps a 128-bit margin under Grover's algorithm, which is the practical post-quantum
 * level for a password-derived key.
 *
 * The password is stretched with Argon2id (memory-hard). The parameters travel in the folder
 * header so a later unlock uses the same cost the folder was created with. A random 256-bit data
 * key is what actually seals the files; the password only wraps that key.
 */
object VaultCrypto {

    /** Hidden file written inside an encrypted folder. Never listed in the explorer. */
    const val MARKER_NAME = VaultNames.MARKER

    private val HEADER_MAGIC = byteArrayOf('X'.code.toByte(), 'N'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())
    private val FILE_MAGIC = byteArrayOf('X'.code.toByte(), 'N'.code.toByte(), 'E'.code.toByte(), '1'.code.toByte())
    private val HEADER_AAD_V1 = "xnotes-vault-header-v1".toByteArray(Charsets.US_ASCII)
    private val HEADER_AAD_V2 = "xnotes-vault-header-v2".toByteArray(Charsets.US_ASCII)
    private val FILE_AAD = "xnotes-vault-file-v1".toByteArray(Charsets.US_ASCII)
    private const val VERSION_LEGACY: Int = 1
    private const val VERSION: Int = 2

    /** Domain-separated names for AES-GCM-SIV filename encryption and HKDF-like key derivation. */
    private const val ROOT_DIR_INFO = "xnotes-vault-v2-root-dir"
    private const val NAME_KEY_INFO = "xnotes-vault-v2-name-key"
    private const val NAME_NONCE_INFO = "xnotes-vault-v2-name-nonce"
    private val FILE_NAME_AAD = "xnotes-vault-v2-file-name".toByteArray(Charsets.US_ASCII)
    private val DIR_NAME_AAD = "xnotes-vault-v2-dir-name:".toByteArray(Charsets.US_ASCII)
    private const val NAME_MAC_BITS = 128
    private const val SALT_LEN = 16
    /** Upper bound for a single decrypted vault note. */
    private const val MAX_CIPHERTEXT_BYTES = 256L shl 20
    private const val NONCE_LEN = 12
    private const val KEY_LEN = 32
    private const val TAG_BITS = 128

    private val random = SecureRandom()

    /** Argon2id cost stored with the folder. [memoryKiB] is kibibytes. */
    data class Params(val memoryKiB: Int, val iterations: Int, val parallelism: Int) {
        companion object {
            /** RFC 9106's memory-constrained recommendation: 64 MiB, 3 passes, one lane. */
            val DEFAULT = Params(64 * 1024, 3, 1)

            fun sanitize(memoryKiB: Int, iterations: Int, parallelism: Int) = Params(
                memoryKiB.coerceIn(8 * 1024, 256 * 1024),
                iterations.coerceIn(1, 16),
                parallelism.coerceIn(1, 4),
            )
        }
    }

    class Rejected(message: String) : Exception(message)

    /** Fresh header bytes plus the data key they wrap. The caller wipes [dataKey] after copying it. */
    class Created(val header: ByteArray, val dataKey: ByteArray)

    fun create(password: CharArray, params: Params): Created = createVersion(password, params, VERSION)

    /** A legacy-format header for tests and compatibility vectors; production always creates format 2. */
    internal fun createLegacy(password: CharArray, params: Params): Created = createVersion(password, params, VERSION_LEGACY)

    private fun createVersion(password: CharArray, params: Params, version: Int): Created {
        // Callers may hand over values typed into a field; store only the bounded form.
        val cost = Params.sanitize(params.memoryKiB, params.iterations, params.parallelism)
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val dataKey = ByteArray(KEY_LEN).also { random.nextBytes(it) }
        val kek = stretch(password, salt, cost)
        try {
            val nonce = ByteArray(NONCE_LEN).also { random.nextBytes(it) }
            val aad = if (version == VERSION_LEGACY) HEADER_AAD_V1 else HEADER_AAD_V2
            val wrapped = aes(kek, nonce, aad, encrypt = true, dataKey)
            val out = ByteArrayOutputStream(4 + 1 + 1 + 4 + 4 + SALT_LEN + NONCE_LEN + wrapped.size)
            out.write(HEADER_MAGIC)
            out.write(version)
            out.write(cost.parallelism)
            writeInt(out, cost.memoryKiB)
            writeInt(out, cost.iterations)
            out.write(salt)
            out.write(nonce)
            out.write(wrapped)
            return Created(out.toByteArray(), dataKey)
        } finally {
            kek.fill(0)
        }
    }

    /** The data key inside [header], or a [Rejected] when the password or the header is wrong. */
    fun open(header: ByteArray, password: CharArray): ByteArray {
        if (header.size < HEADER_MAGIC.size + 1 + 1 + 8 + SALT_LEN + NONCE_LEN + KEY_LEN + 16) throw Rejected("short header")
        if (!header.copyOfRange(0, 4).contentEquals(HEADER_MAGIC)) throw Rejected("not a vault")
        var o = 4
        val version = header[o].toInt() and 0xff
        if (version != VERSION_LEGACY && version != VERSION) throw Rejected("unknown vault")
        o += 1
        val parallelism = header[o].toInt() and 0xff
        o += 1
        val memoryKiB = readInt(header, o)
        o += 4
        val iterations = readInt(header, o)
        o += 4
        // The header comes from a file that may have been modified. Refuse costs outside the
        // range this app writes, so a hostile header cannot ask for gigabytes of Argon2 memory
        // or hours of hashing before authentication fails.
        if (parallelism !in 1..4 ||
            memoryKiB !in (8 * 1024)..(256 * 1024) ||
            iterations !in 1..16
        ) {
            throw Rejected("bad vault parameters")
        }
        val salt = header.copyOfRange(o, o + SALT_LEN)
        o += SALT_LEN
        val nonce = header.copyOfRange(o, o + NONCE_LEN)
        o += NONCE_LEN
        val wrapped = header.copyOfRange(o, header.size)
        val kek = stretch(password, salt, Params(memoryKiB, iterations, parallelism))
        try {
            // The version is authenticated in the AAD, so a modified header cannot downgrade a
            // format-2 (encrypted-name) vault to the plaintext-name format.
            val aad = if (version == VERSION_LEGACY) HEADER_AAD_V1 else HEADER_AAD_V2
            return aes(kek, nonce, aad, encrypt = false, wrapped)
        } catch (_: Exception) {
            throw Rejected("wrong password")
        } finally {
            kek.fill(0)
        }
    }

    /** Header layout version: 1 is the legacy plaintext-name vault, 2 obfuscates names and folders. */
    fun versionOf(header: ByteArray): Int {
        if (header.size < 5 || !header.copyOfRange(0, 4).contentEquals(HEADER_MAGIC)) throw Rejected("not a vault")
        val version = header[4].toInt() and 0xff
        if (version != VERSION_LEGACY && version != VERSION) throw Rejected("unknown vault")
        return version
    }

    /** Whether [header] describes a vault whose file and folder names are encrypted too. */
    fun isObfuscatedHeader(header: ByteArray): Boolean = versionOf(header) == VERSION

    /** Stable 128-bit root directory id derived from the vault's random data key. */
    fun rootDirId(dataKey: ByteArray): String =
        VaultNames.hex(hmacSha256(dataKey, ROOT_DIR_INFO.toByteArray(Charsets.US_ASCII)).copyOf(16))

    /** Fresh random directory id for a folder created inside an obfuscated vault. */
    fun newDirId(): String = ByteArray(16).also { random.nextBytes(it) }.let(VaultNames::hex)

    /**
     * Physical encrypted name for a file called [logicalName] in the folder whose id is
     * [dirIdHex]. AES-GCM-SIV makes the name deterministic and authenticated; a per-directory
     * HMAC-SHA256 key separates folders, while the HMAC-derived nonce avoids reuse for distinct
     * names. The result is lower-case hex only so case-insensitive providers keep it intact.
     */
    fun encryptFileName(dataKey: ByteArray, dirIdHex: String, logicalName: String): String {
        val key = nameKey(dataKey, dirIdHex)
        val plain = encodeUtf8(logicalName.toCharArray())
        try {
            val nonce = nameNonce(key, plain, FILE_NAME_AAD)
            val cipher = sivEncrypt(key, nonce, FILE_NAME_AAD, plain)
            val physical = VaultNames.filePhysical(VaultNames.b32(nonce), VaultNames.b32(cipher))
            if (physical.length > VaultNames.MAX_PHYSICAL_NAME) throw Rejected("name too long")
            return physical
        } finally {
            plain.fill(0)
            key.fill(0)
        }
    }

    /**
     * Physical encrypted name for a folder called [logicalName] in [dirIdHex]. Its own stable
     * [newDirIdHex] travels alongside the authenticated ciphertext and is bound as AAD, so its
     * children do not have to be renamed when the folder is renamed or moved.
     */
    fun encryptDirName(dataKey: ByteArray, dirIdHex: String, logicalName: String, newDirIdHex: String): String {
        val key = nameKey(dataKey, dirIdHex)
        val plain = encodeUtf8(logicalName.toCharArray())
        val aad = DIR_NAME_AAD + newDirIdHex.toByteArray(Charsets.US_ASCII)
        try {
            val nonce = nameNonce(key, plain, aad)
            val cipher = sivEncrypt(key, nonce, aad, plain)
            val physical = VaultNames.dirPhysical(newDirIdHex, VaultNames.b32(nonce), VaultNames.b32(cipher))
            if (physical.length > VaultNames.MAX_PHYSICAL_NAME) throw Rejected("name too long")
            return physical
        } finally {
            plain.fill(0)
            key.fill(0)
        }
    }

    /** Logical base file name stored in physical file [physicalName], or null when tampered or from another folder. */
    fun decryptFileName(dataKey: ByteArray, dirIdHex: String, physicalName: String): String? {
        val parsed = VaultNames.parseFile(physicalName) ?: return null
        val key = nameKey(dataKey, dirIdHex)
        val cipher = runCatching { VaultNames.unb32(parsed.cipherHex) }.getOrNull() ?: return null
        val nonce = runCatching { VaultNames.unb32(parsed.nonceHex) }.getOrNull() ?: return null
        try {
            val plain = sivDecrypt(key, nonce, FILE_NAME_AAD, cipher) ?: return null
            return String(plain, Charsets.UTF_8).also { plain.fill(0) }
        } finally {
            key.fill(0)
        }
    }

    /** Logical folder name and its stable child-directory id from physical folder [physicalName]. */
    fun decryptDirName(dataKey: ByteArray, parentDirIdHex: String, physicalName: String): Pair<String, String>? {
        val parsed = VaultNames.parseDir(physicalName) ?: return null
        val key = nameKey(dataKey, parentDirIdHex)
        val cipher = runCatching { VaultNames.unb32(parsed.cipherHex) }.getOrNull() ?: return null
        val nonce = runCatching { VaultNames.unb32(parsed.nonceHex) }.getOrNull() ?: return null
        val aad = DIR_NAME_AAD + parsed.dirIdHex.toByteArray(Charsets.US_ASCII)
        try {
            val plain = sivDecrypt(key, nonce, aad, cipher) ?: return null
            return String(plain, Charsets.UTF_8) to parsed.dirIdHex
        } finally {
            key.fill(0)
        }
    }

    internal fun nameKey(dataKey: ByteArray, dirIdHex: String): ByteArray =
        hmacSha256(dataKey, NAME_KEY_INFO.toByteArray(Charsets.US_ASCII) + dirIdHex.toByteArray(Charsets.US_ASCII))

    private fun nameNonce(key: ByteArray, plain: ByteArray, aad: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        mac.update(NAME_NONCE_INFO.toByteArray(Charsets.US_ASCII))
        mac.update(plain)
        mac.update(aad)
        return mac.doFinal().copyOf(NONCE_LEN)
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun sivEncrypt(key: ByteArray, nonce: ByteArray, aad: ByteArray, plain: ByteArray): ByteArray {
        val cipher = GCMSIVBlockCipher(AESEngine.newInstance())
        cipher.init(true, AEADParameters(KeyParameter(key), NAME_MAC_BITS, nonce, aad))
        val out = ByteArray(cipher.getOutputSize(plain.size))
        var n = cipher.processBytes(plain, 0, plain.size, out, 0)
        n += cipher.doFinal(out, n)
        return if (n == out.size) out else out.copyOf(n)
    }

    private fun sivDecrypt(key: ByteArray, nonce: ByteArray, aad: ByteArray, cipherText: ByteArray): ByteArray? = try {
        val cipher = GCMSIVBlockCipher(AESEngine.newInstance())
        cipher.init(false, AEADParameters(KeyParameter(key), NAME_MAC_BITS, nonce, aad))
        val out = ByteArray(cipher.getOutputSize(cipherText.size))
        var n = cipher.processBytes(cipherText, 0, cipherText.size, out, 0)
        n += cipher.doFinal(out, n)
        if (n == out.size) out else out.copyOf(n)
    } catch (_: Exception) {
        null
    }

    /**
     * Writes an authenticated ciphertext of whatever [produce] emits. Plaintext stays in the cipher
     * buffer; only the magic, nonce and ciphertext reach [dest].
     */
    fun encryptFile(dataKey: ByteArray, dest: OutputStream, produce: (OutputStream) -> Unit) {
        val nonce = ByteArray(NONCE_LEN).also { random.nextBytes(it) }
        dest.write(FILE_MAGIC)
        dest.write(nonce)
        val cipher = gcm(dataKey, nonce, Cipher.ENCRYPT_MODE)
        cipher.updateAAD(FILE_AAD)
        val pipe = object : OutputStream() {
            override fun write(b: Int) {
                val one = byteArrayOf(b.toByte())
                write(one, 0, 1)
                one.fill(0)
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                if (len <= 0) return
                val out = cipher.update(b, off, len) ?: return
                dest.write(out)
                out.fill(0)
            }
        }
        produce(pipe)
        val tail = cipher.doFinal()
        dest.write(tail)
        tail.fill(0)
    }

    /**
     * Decrypts a vault file. The authentication tag is checked before any plaintext is returned, so
     * a damaged file never reaches the editor. A file that is not a vault envelope is returned
     * unchanged (a note copied in from outside, still sealed on the next save).
     */
    fun decryptFile(dataKey: ByteArray, raw: InputStream): InputStream {
        val push = PushbackInputStream(raw, FILE_MAGIC.size)
        val magic = ByteArray(FILE_MAGIC.size)
        val n = push.read(magic)
        if (n != FILE_MAGIC.size || !magic.contentEquals(FILE_MAGIC)) {
            if (n > 0) push.unread(magic, 0, n)
            return push
        }
        val nonce = ByteArray(NONCE_LEN)
        if (readFully(push, nonce) != NONCE_LEN) {
            push.close()
            throw Rejected("truncated note")
        }
        val body = com.xnotes.format.BoundedInput.readAtMost(push, MAX_CIPHERTEXT_BYTES)
            ?: run {
                runCatching { push.close() }
                throw Rejected("note is too large")
            }
        push.close()
        val plain = try {
            val cipher = gcm(dataKey, nonce, Cipher.DECRYPT_MODE)
            cipher.updateAAD(FILE_AAD)
            cipher.doFinal(body)
        } catch (_: Exception) {
            body.fill(0)
            throw Rejected("damaged note")
        } finally {
            body.fill(0)
        }
        return ByteArrayInputStream(plain)
    }

    /** Overwrite a file with zeros, then delete it. Used for ciphertext scratch and unlocked working files. */
    fun secureDelete(file: File) {
        if (file.isFile && file.length() > 0L) {
            runCatching {
                java.io.RandomAccessFile(file, "rws").use { raf ->
                    val zeros = ByteArray(8192)
                    var left = raf.length()
                    raf.seek(0)
                    while (left > 0) {
                        val n = minOf(zeros.size.toLong(), left).toInt()
                        raf.write(zeros, 0, n)
                        left -= n
                    }
                }
            }
        }
        file.delete()
    }

    fun secureDeleteTree(root: File) {
        if (!root.exists()) return
        root.walkBottomUp().forEach { child ->
            if (child.isFile) secureDelete(child) else if (child != root) child.delete()
        }
        root.delete()
    }

    private fun stretch(password: CharArray, salt: ByteArray, params: Params): ByteArray {
        val builder = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(params.iterations)
            .withMemoryAsKB(params.memoryKiB)
            .withParallelism(params.parallelism)
            .withSalt(salt)
        val gen = Argon2BytesGenerator()
        gen.init(builder.build())
        val out = ByteArray(KEY_LEN)
        val utf8 = encodeUtf8(password)
        try {
            gen.generateBytes(utf8, out, 0, out.size)
        } finally {
            utf8.fill(0)
        }
        return out
    }

    private fun aes(key: ByteArray, nonce: ByteArray, aad: ByteArray, encrypt: Boolean, input: ByteArray): ByteArray {
        val cipher = gcm(key, nonce, if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE)
        cipher.updateAAD(aad)
        return cipher.doFinal(input)
    }

    private fun gcm(key: ByteArray, nonce: ByteArray, mode: Int): Cipher {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(mode, SecretKeySpec(key.copyOf(), "AES"), GCMParameterSpec(TAG_BITS, nonce))
        return cipher
    }

    private fun encodeUtf8(chars: CharArray): ByteArray {
        val out = ByteArrayOutputStream(chars.size)
        var i = 0
        while (i < chars.size) {
            val c = chars[i].code
            when {
                c < 0x80 -> out.write(c)
                c < 0x800 -> {
                    out.write(0xc0 or (c shr 6))
                    out.write(0x80 or (c and 0x3f))
                }
                c in 0xD800..0xDBFF && i + 1 < chars.size && chars[i + 1].code in 0xDC00..0xDFFF -> {
                    val u = 0x10000 + ((c and 0x3ff) shl 10) + (chars[i + 1].code and 0x3ff)
                    out.write(0xf0 or (u shr 18))
                    out.write(0x80 or ((u shr 12) and 0x3f))
                    out.write(0x80 or ((u shr 6) and 0x3f))
                    out.write(0x80 or (u and 0x3f))
                    i++
                }
                else -> {
                    out.write(0xe0 or (c shr 12))
                    out.write(0x80 or ((c shr 6) and 0x3f))
                    out.write(0x80 or (c and 0x3f))
                }
            }
            i++
        }
        return out.toByteArray()
    }

    private fun writeInt(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 24) and 0xff)
        out.write((v ushr 16) and 0xff)
        out.write((v ushr 8) and 0xff)
        out.write(v and 0xff)
    }

    private fun readInt(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xff) shl 24) or
            ((b[o + 1].toInt() and 0xff) shl 16) or
            ((b[o + 2].toInt() and 0xff) shl 8) or
            (b[o + 3].toInt() and 0xff)

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var o = 0
        while (o < buf.size) {
            val n = input.read(buf, o, buf.size - o)
            if (n < 0) return o
            o += n
        }
        return o
    }
}

/**
 * Data keys for unlocked folders, held only in this process. Locking zeroes the key. Nothing here
 * is written to disk.
 */
object VaultSession {
    private val keys = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
    private val obfuscated = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    var epoch by androidx.compose.runtime.mutableStateOf(0)
        private set

    fun isUnlocked(folderId: String): Boolean = keys.containsKey(folderId)

    /** True for format-2 vaults whose file and folder names are encrypted as well as their bytes. */
    fun isObfuscated(folderId: String): Boolean = obfuscated[folderId] == true

    fun key(folderId: String): ByteArray? = keys[folderId]

    fun unlock(folderId: String, dataKey: ByteArray, hidesNames: Boolean = false) {
        lock(folderId, bump = false)
        keys[folderId] = dataKey.copyOf()
        obfuscated[folderId] = hidesNames
        epoch++
    }

    fun lock(folderId: String, bump: Boolean = true) {
        keys.remove(folderId)?.fill(0)
        obfuscated.remove(folderId)
        if (bump) epoch++
    }
}
