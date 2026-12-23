package com.xnotes.core.vault

/**
 * Physical names used inside an obfuscated encrypted folder.
 *
 * Nothing in a physical name is readable in clear. Files are named
 * `xf.<base32(nonce)>.<base32(ciphertext)>` and folders
 * `xd.<hex(dirId)>.<base32(nonce)>.<base32(ciphertext)>`; all characters are
 * lower-case letters/digits so names survive case-insensitive Android storage
 * providers and sync services byte-for-byte with less expansion than hex.
 * Optional `.s<base32(suffix)>` tokens on files
 * carry sync-conflict suffixes (for example `_1` or ` (Tablet)`) without
 * touching the encrypted base name; [displayName] inserts them before the real
 * extension after decryption. Those tokens are the only extra metadata and are
 * themselves only a UI suffix, never a logical name.
 */
object VaultNames {

    const val MARKER = ".xnotes-vault"

    private const val FILE_PREFIX = "xf"
    private const val DIR_PREFIX = "xd"
    private const val SUFFIX_PREFIX = "s"
    private const val B32 = "abcdefghijklmnopqrstuvwxyz234567"
    private const val B32_NONCE_LEN = 20

    /** The largest physical name Android SAF and common sync providers accept safely. */
    const val MAX_PHYSICAL_NAME = 240

    data class PhysicalFile(val nonceHex: String, val cipherHex: String, val suffixesHex: List<String>)
    data class PhysicalDir(val dirIdHex: String, val nonceHex: String, val cipherHex: String)

    fun filePhysical(nonceHex: String, cipherHex: String, suffixesHex: List<String> = emptyList()): String =
        buildString {
            append(FILE_PREFIX).append('.').append(nonceHex).append('.').append(cipherHex)
            for (suffix in suffixesHex) append('.').append(SUFFIX_PREFIX).append(suffix)
        }

    fun dirPhysical(dirIdHex: String, nonceHex: String, cipherHex: String): String =
        "$DIR_PREFIX.$dirIdHex.$nonceHex.$cipherHex"

    fun parseFile(name: String): PhysicalFile? {
        val parts = name.split('.')
        if (parts.size < 3 || parts[0] != FILE_PREFIX) return null
        val nonce = parts[1]
        val cipher = parts[2]
        if (nonce.length != B32_NONCE_LEN || !isBase32(nonce) || cipher.isEmpty() || !isBase32(cipher)) return null
        val suffixes = ArrayList<String>(parts.size - 3)
        for (i in 3 until parts.size) {
            val part = parts[i]
            if (!part.startsWith(SUFFIX_PREFIX)) return null
            val body = part.substring(1)
            if (body.isEmpty() || !isBase32(body)) return null
            suffixes += body
        }
        return PhysicalFile(nonce, cipher, suffixes)
    }

    fun parseDir(name: String): PhysicalDir? {
        val parts = name.split('.')
        if (parts.size != 4 || parts[0] != DIR_PREFIX) return null
        val id = parts[1]
        val nonce = parts[2]
        val cipher = parts[3]
        if (id.length != 32 || !isLowerHex(id) || nonce.length != B32_NONCE_LEN || !isBase32(nonce) || cipher.isEmpty() || !isBase32(cipher)) return null
        return PhysicalDir(id, nonce, cipher)
    }

    fun isEncryptedFile(name: String): Boolean = parseFile(name) != null
    fun isEncryptedDir(name: String): Boolean = parseDir(name) != null

    fun isMarker(path: String): Boolean {
        if (path.isEmpty()) return false
        val parts = path.split('/')
        return parts.last() == MARKER && parts.dropLast(1).none { it.startsWith(".") }
    }

    fun withFileSuffix(name: String, suffix: String): String? {
        val parsed = parseFile(name) ?: return null
        val next = parsed.suffixesHex + b32(suffix.toByteArray(Charsets.UTF_8))
        return filePhysical(parsed.nonceHex, parsed.cipherHex, next)
    }

    /** The logical name shown for encrypted [baseName] stored under physical [physicalName]. */
    fun displayName(baseName: String, physicalName: String): String {
        val parsed = parseFile(physicalName) ?: return baseName
        if (parsed.suffixesHex.isEmpty()) return baseName
        val suffix = buildString {
            for (h in parsed.suffixesHex) runCatching { append(String(unb32(h), Charsets.UTF_8)) }
        }
        return insertBeforeExtension(baseName, suffix)
    }

    fun insertBeforeExtension(name: String, suffix: String): String {
        if (suffix.isEmpty()) return name
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) + suffix + name.substring(dot) else name + suffix
    }

    /** Lower-case RFC 4648 base32 without padding; canonical enough for case-insensitive storage. */
    fun b32(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size * 8 + 4) / 5)
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                out.append(B32[(buffer ushr bits) and 31])
            }
        }
        if (bits > 0) out.append(B32[(buffer shl (5 - bits)) and 31])
        return out.toString()
    }

    fun unb32(s: String): ByteArray {
        var bits = 0
        var buffer = 0
        val out = java.io.ByteArrayOutputStream(s.length * 5 / 8)
        for (c in s) {
            val v = B32.indexOf(c)
            require(v >= 0) { "bad base32" }
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.write((buffer ushr bits) and 0xff)
            }
        }
        return out.toByteArray()
    }

    private fun isBase32(s: String): Boolean = s.all { B32.indexOf(it) >= 0 }

    fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        val digits = "0123456789abcdef"
        for (b in bytes) {
            val v = b.toInt() and 0xff
            append(digits[v ushr 4]).append(digits[v and 0x0f])
        }
    }

    fun unhex(s: String): ByteArray {
        require(s.length % 2 == 0) { "odd hex" }
        val out = ByteArray(s.length / 2)
        for (i in out.indices) {
            val hi = hexDigit(s[i * 2])
            val lo = hexDigit(s[i * 2 + 1])
            require(hi >= 0 && lo >= 0) { "bad hex" }
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        else -> -1
    }

    private fun isLowerHex(s: String): Boolean = s.all { it in '0'..'9' || it in 'a'..'f' }
    private fun isEvenLowerHex(s: String): Boolean = s.isNotEmpty() && s.length % 2 == 0 && isLowerHex(s)
}
