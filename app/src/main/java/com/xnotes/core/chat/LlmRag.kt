package com.xnotes.core.chat

import com.xnotes.core.text.LlmText
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Local, privacy-friendly retrieval for the chatbot: notes are chunked by headings/paragraphs,
 * embedded into small hashed token vectors and persisted with the note index. Retrieval combines
 * cosine similarity with exact token overlap so a query still finds a note when hashing collides.
 */
object LlmRag {
    const val EMBED_DIMS = 64
    const val MAX_NOTES_METADATA = 80
    const val MAX_METADATA_CHARS = 6000
    const val MAX_CHUNK_CHARS = 8000

    data class NoteChunk(
        val noteId: String,
        val title: String,
        val text: String,
        val keywords: List<String> = emptyList(),
        val embedding: FloatArray = FloatArray(0),
    )

    data class NotePointer(
        val id: String,
        val title: String,
        val keywords: List<String> = emptyList(),
        val modified: Long = 0L,
        val abstractText: String = "",
    )

    fun chunkNote(
        noteId: String,
        title: String,
        text: String,
        keywords: List<String> = emptyList(),
        chunkSize: Int = LlmText.DEFAULT_CHUNK_CHARS,
        dims: Int = EMBED_DIMS,
    ): List<NoteChunk> {
        val safeTitle = title.trim().take(200)
        val safeKeywords = keywords.map { it.trim().take(64) }.filter { it.isNotEmpty() }.distinct().take(32)
        return LlmText.chunk(text, chunkSize.coerceIn(100, MAX_CHUNK_CHARS)).map { piece ->
            NoteChunk(
                noteId = noteId,
                title = safeTitle,
                text = piece,
                keywords = safeKeywords,
                embedding = embed("$safeTitle\n${safeKeywords.joinToString(" ")}\n$piece", dims),
            )
        }
    }

    /** Normalised hashed bag-of-words embedding. Deterministic across runs and platforms. */
    fun embed(text: String, dims: Int = EMBED_DIMS): FloatArray {
        val d = dims.coerceIn(8, 512)
        val vector = FloatArray(d)
        val tokens = tokenList(text)
        if (tokens.isEmpty()) return vector
        for (token in tokens) {
            val hash = fnv1a(token)
            val idx = (hash and Int.MAX_VALUE) % d
            val sign = if ((hash ushr 31) == 0) 1f else -1f
            vector[idx] += sign
        }
        var norm = 0.0
        for (v in vector) norm += v * v
        if (norm > 0.0) {
            val inv = (1.0 / sqrt(norm)).toFloat()
            for (i in vector.indices) vector[i] *= inv
        }
        return vector
    }

    fun serializeVector(vector: FloatArray): ByteArray {
        val buf = ByteBuffer.allocate(vector.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in vector) buf.putFloat(v)
        return buf.array()
    }

    fun deserializeVector(bytes: ByteArray): FloatArray {
        if (bytes.isEmpty() || bytes.size % 4 != 0) return FloatArray(0)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(bytes.size / 4) { buf.float }
    }

    /** Top [topK] chunks relevant to [query], best first; unrelated chunks are left out. */
    fun retrieve(query: String, chunks: List<NoteChunk>, topK: Int): List<NoteChunk> {
        val k = topK.coerceIn(1, 10)
        if (chunks.isEmpty()) return emptyList()
        val queryTokens = tokenSet(query)
        if (queryTokens.isEmpty()) return emptyList()
        val qv = embed(query)
        return chunks.asSequence()
            .map { chunk ->
                val vec = if (chunk.embedding.isNotEmpty()) chunk.embedding else embed("${chunk.title}\n${chunk.keywords.joinToString(" ")}\n${chunk.text}")
                val cosine = cosine(qv, vec)
                val searchable = tokenSet("${chunk.title} ${chunk.keywords.joinToString(" ")} ${chunk.text}")
                val overlap = if (searchable.isEmpty()) 0.0 else queryTokens.count { it in searchable }.toDouble() / queryTokens.size
                chunk to (0.7 * cosine + 0.3 * overlap)
            }
            .filter { it.second > 0.08 }
            .sortedByDescending { it.second }
            .take(k)
            .map { it.first }
            .toList()
    }

    /** Compact metadata lines for lazy tool loading, bounded so a huge notebook stays cheap. */
    fun metadataLines(
        notes: List<NotePointer>,
        maxNotes: Int = MAX_NOTES_METADATA,
        maxChars: Int = MAX_METADATA_CHARS,
    ): List<String> {
        val out = ArrayList<String>()
        var used = 0
        for (note in notes.take(maxNotes)) {
            val tags = note.keywords.take(8).joinToString(",") { it.take(32) }
            val date = if (note.modified > 0L) {
                java.time.Instant.ofEpochMilli(note.modified).toString().take(10)
            } else ""
            val line = buildString {
                append("- id=").append(note.id.take(300))
                append(" | title=").append(note.title.take(160).replace('\n', ' '))
                if (tags.isNotEmpty()) append(" | tags=").append(tags.replace('\n', ' '))
                if (date.isNotEmpty()) append(" | date=").append(date)
            }
            if (out.isNotEmpty() && used + line.length > maxChars) break
            out += line.take(maxChars.coerceAtLeast(120))
            used += line.length + 1
            if (used >= maxChars) break
        }
        return out
    }

    fun cosine(a: FloatArray, b: FloatArray): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val n = minOf(a.size, b.size)
        var dot = 0.0
        for (i in 0 until n) dot += a[i] * b[i]
        return dot
    }

    private fun tokenList(text: String): List<String> =
        text.take(LlmText.MAX_INPUT_CHARS)
            .lowercase()
            .split(Regex("[^\\p{L}\\p{N}_]+"))
            .asSequence()
            .filter { it.length in 2..48 }
            .take(2048)
            .toList()

    private fun tokenSet(text: String): Set<String> = tokenList(text).toHashSet()

    private fun fnv1a(text: String): Int {
        var h = -0x7ee3623b // 2166136261 as signed Int
        for (ch in text) {
            h = h xor ch.code
            h *= 16777619
        }
        return h
    }
}
