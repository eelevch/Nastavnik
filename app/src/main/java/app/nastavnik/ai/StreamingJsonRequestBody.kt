package app.nastavnik.ai

import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink

/**
 * Потоковый сериализатор JSON + Base64 прямо в OkHttp [BufferedSink].
 *
 * Исключает создание промежуточного `JsonObject`, полной JSON-строки и целой Base64-строки
 * для каждого изображения в памяти (~4× ниже пиковое потребление RAM при отправке скриншотов).
 */
class StreamingJsonRequestBody(
    private val writeBody: (JsonStreamWriter) -> Unit,
) : RequestBody() {
    override fun contentType(): MediaType = HttpCalls.JSON_MEDIA

    /** Разрешаем повторную запись при HTTP-ретрае или редиректе. */
    override fun isOneShot(): Boolean = false

    override fun writeTo(sink: BufferedSink) {
        writeBody(JsonStreamWriter(sink))
        sink.flush()
    }
}

class JsonStreamWriter(private val sink: BufferedSink) {
    private var needComma = BooleanArray(16)
    private var depth = 0
    private var afterFieldName = false
    private var b64Buf: ByteArray? = null

    fun obj(block: JsonStreamWriter.() -> Unit) {
        beforeValue()
        sink.writeByte('{'.code)
        push()
        block()
        pop()
        sink.writeByte('}'.code)
    }

    fun arr(block: JsonStreamWriter.() -> Unit) {
        beforeValue()
        sink.writeByte('['.code)
        push()
        block()
        pop()
        sink.writeByte(']'.code)
    }

    fun field(name: String, value: String) {
        writeFieldName(name)
        stringValue(value)
    }

    fun field(name: String, value: Int) {
        writeFieldName(name)
        beforeValue()
        sink.writeUtf8(value.toString())
    }

    fun field(name: String, value: Long) {
        writeFieldName(name)
        beforeValue()
        sink.writeUtf8(value.toString())
    }

    fun field(name: String, value: Boolean) {
        writeFieldName(name)
        beforeValue()
        sink.writeUtf8(if (value) "true" else "false")
    }

    fun fieldObj(name: String, block: JsonStreamWriter.() -> Unit) {
        writeFieldName(name)
        obj(block)
    }

    fun fieldArr(name: String, block: JsonStreamWriter.() -> Unit) {
        writeFieldName(name)
        arr(block)
    }

    /** Пишет строковое поле с потоковым Base64 без аллокации полной строки в памяти. */
    fun fieldBase64(name: String, bytes: ByteArray, prefix: String = "") {
        writeFieldName(name)
        base64StringValue(bytes, prefix)
    }

    fun stringValue(value: String) {
        beforeValue()
        sink.writeByte('"'.code)
        writeEscaped(value)
        sink.writeByte('"'.code)
    }

    fun base64StringValue(bytes: ByteArray, prefix: String = "") {
        beforeValue()
        sink.writeByte('"'.code)
        if (prefix.isNotEmpty()) writeEscaped(prefix)
        val out = b64Buf ?: ByteArray(B64_OUT_CHUNK).also { b64Buf = it }
        var offset = 0
        val total = bytes.size
        while (offset < total) {
            val chunkLen = minOf(B64_IN_CHUNK, total - offset)
            val fullGroupsEnd = offset + (chunkLen / 3) * 3
            var i = offset
            var o = 0
            while (i < fullGroupsEnd) {
                val b0 = bytes[i].toInt() and 0xFF
                val b1 = bytes[i + 1].toInt() and 0xFF
                val b2 = bytes[i + 2].toInt() and 0xFF
                out[o++] = B64_TABLE[b0 ushr 2]
                out[o++] = B64_TABLE[((b0 and 0x03) shl 4) or (b1 ushr 4)]
                out[o++] = B64_TABLE[((b1 and 0x0F) shl 2) or (b2 ushr 6)]
                out[o++] = B64_TABLE[b2 and 0x3F]
                i += 3
            }
            val rem = offset + chunkLen - i
            if (rem == 1) {
                val b0 = bytes[i].toInt() and 0xFF
                out[o++] = B64_TABLE[b0 ushr 2]
                out[o++] = B64_TABLE[(b0 and 0x03) shl 4]
                out[o++] = '='.code.toByte()
                out[o++] = '='.code.toByte()
            } else if (rem == 2) {
                val b0 = bytes[i].toInt() and 0xFF
                val b1 = bytes[i + 1].toInt() and 0xFF
                out[o++] = B64_TABLE[b0 ushr 2]
                out[o++] = B64_TABLE[((b0 and 0x03) shl 4) or (b1 ushr 4)]
                out[o++] = B64_TABLE[(b1 and 0x0F) shl 2]
                out[o++] = '='.code.toByte()
            }
            if (o > 0) sink.write(out, 0, o)
            offset += chunkLen
        }
        sink.writeByte('"'.code)
    }

    private fun writeFieldName(name: String) {
        if (needComma[depth]) sink.writeByte(','.code)
        sink.writeByte('"'.code)
        writeEscaped(name)
        sink.writeUtf8("\":")
        afterFieldName = true
    }

    private fun beforeValue() {
        if (afterFieldName) {
            afterFieldName = false
        } else if (needComma[depth]) {
            sink.writeByte(','.code)
        }
        needComma[depth] = true
    }

    private fun push() {
        depth++
        if (depth >= needComma.size) {
            needComma = needComma.copyOf(needComma.size * 2)
        }
        needComma[depth] = false
    }

    private fun pop() {
        depth--
    }

    private fun writeEscaped(value: String) {
        var cleanStart = 0
        val len = value.length
        for (i in 0 until len) {
            val c = value[i]
            val esc: String? = when (c) {
                '"' -> "\\\""
                '\\' -> "\\\\"
                '\b' -> "\\b"
                '\u000C' -> "\\f"
                '\n' -> "\\n"
                '\r' -> "\\r"
                '\t' -> "\\t"
                else -> if (c.code < 0x20) {
                    val hi = HEX_DIGITS[(c.code ushr 4) and 0xF]
                    val lo = HEX_DIGITS[c.code and 0xF]
                    "\\u00$hi$lo"
                } else null
            }
            if (esc != null) {
                if (i > cleanStart) sink.writeUtf8(value, cleanStart, i)
                sink.writeUtf8(esc)
                cleanStart = i + 1
            }
        }
        if (cleanStart < len) sink.writeUtf8(value, cleanStart, len)
    }

    companion object {
        private const val B64_IN_CHUNK = 3072
        private const val B64_OUT_CHUNK = 4096
        private val B64_TABLE = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toByteArray(Charsets.US_ASCII)
        private const val HEX_DIGITS = "0123456789abcdef"
    }
}
