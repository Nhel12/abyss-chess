package com.abyss.chess

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class MoveToken(val moveNumber: Int, val san: String)

object MoveOcrReader {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val SAN_REGEX = Regex(
        """^(?:O-O(?:-O)?|[KQRBN]?[a-h]?[1-8]?x?[a-h][1-8](?:=[QRBN])?)[+#]?[!?]*$"""
    )
    private val FIGURINES = mapOf(
        '♔' to 'K', '♕' to 'Q', '♖' to 'R', '♗' to 'B', '♘' to 'N', '♙' to ' ',
        '♚' to 'K', '♛' to 'Q', '♜' to 'R', '♝' to 'B', '♞' to 'N', '♟' to ' '
    )

    @Volatile var lastRawText: String = ""
        private set
    @Volatile var lastTokens: List<MoveToken> = emptyList()
        private set

    suspend fun readMoves(screen: Bitmap): List<MoveToken> = suspendCancellableCoroutine { cont ->
        try {
            val strip = cropMoveStrip(screen)
            val image = InputImage.fromBitmap(strip, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    lastRawText = result.text
                    val tokens = parseAllSan(result.text)
                    lastTokens = tokens
                    if (cont.isActive) cont.resume(tokens)
                }
                .addOnFailureListener { if (cont.isActive) cont.resume(emptyList()) }
        } catch (_: Throwable) {
            if (cont.isActive) cont.resume(emptyList())
        }
    }

    private fun cropMoveStrip(screen: Bitmap): Bitmap {
        val w = screen.width
        val h = screen.height
        val top = (h * 0.78f).toInt().coerceIn(0, h - 1)
        val bottom = (h * 0.90f).toInt().coerceIn(top + 1, h)
        return Bitmap.createBitmap(screen, 0, top, w, bottom - top)
    }

    private fun parseAllSan(text: String): List<MoveToken> {
        val flat = text.replace('\n', ' ').replace('…', '.').replace('–', '-').trim()
        val tokens = mutableListOf<MoveToken>()
        val moveRegex = Regex("""(\d+)\s*\.+""")
        val matches = moveRegex.findAll(flat).toList()
        if (matches.isEmpty()) {
            for (word in flat.split(Regex("""\s+"""))) addToken(tokens, 1, word)
            return tokens
        }
        val first = matches.first()
        val prefix = flat.substring(0, first.range.first).trim()
        val firstNum = first.groupValues[1].toIntOrNull() ?: 1
        for (word in prefix.split(Regex("""\s+"""))) addToken(tokens, (firstNum - 1).coerceAtLeast(1), word)
        for ((idx, m) in matches.withIndex()) {
            val moveNum = m.groupValues[1].toIntOrNull() ?: 1
            val start = m.range.last + 1
            val end = if (idx + 1 < matches.size) matches[idx + 1].range.first else flat.length
            if (start >= end) continue
            val segment = flat.substring(start, end).trim()
            for (word in segment.split(Regex("""\s+"""))) addToken(tokens, moveNum, word)
        }
        return tokens
    }

    private fun addToken(out: MutableList<MoveToken>, moveNumber: Int, word: String) {
        val norm = normalizeSan(word)
        if (norm.isNotEmpty() && SAN_REGEX.matches(norm)) out.add(MoveToken(moveNumber, norm))
    }

    private fun normalizeSan(s: String): String {
        var t = s.trim().trim(',', '.', ';', ':')
        val sb = StringBuilder()
        for (ch in t) {
            val mapped = FIGURINES[ch]
            if (mapped != null) sb.append(mapped) else sb.append(ch)
        }
        t = sb.toString().replace(" ", "")
        if (t.matches(Regex("""^[0Oo]-[0Oo](?:-[0Oo])?.*"""))) {
            t = t.replace('0', 'O').replace('o', 'O')
        }
        return t
    }
}
