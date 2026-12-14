package com.convocraft.app.ai

import com.convocraft.app.data.model.AiReplyResponse
import com.convocraft.app.data.model.ReplyOption
import com.convocraft.app.data.model.VibeRead
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * Turns whatever the model returned into an [AiReplyResponse], even when the JSON is broken.
 *
 * Models regularly emit almost-JSON: a stray brace that closes the root object early, an array
 * closed with "}", trailing commas, output cut off mid-object, or a list given as one string.
 * The user must never see raw JSON, so parsing goes through increasingly forgiving stages:
 * strict decode, structural repair, then regex salvage of the individual replies.
 *
 * Pure Kotlin (no Android types) so it can be unit tested on the JVM.
 */
object ModelJsonRepair {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        coerceInputValues = true
    }

    /** Returns a parsed response with at least one reply, or null if there is no reply to be found. */
    fun parse(raw: String): AiReplyResponse? {
        val text = raw.trim()
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        val candidates = buildList {
            add(text)
            if (start >= 0 && end > start) add(text.substring(start, end + 1))
            if (start >= 0) add(repair(text))
        }.distinct()

        for (candidate in candidates) {
            decodeTolerant(candidate)?.let { return clean(it) }
        }
        return salvage(text)?.let { clean(it) }
    }

    // ---------------------------------------------------------------------------------------
    // Stage 1 + 2: decode, coercing the optional coaching fields when their types are off.
    // ---------------------------------------------------------------------------------------

    private fun decodeTolerant(text: String): AiReplyResponse? {
        val root = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            val parsed = json.decodeFromJsonElement(AiReplyResponse.serializer(), sanitize(root))
            parsed.takeIf { it.options.any { option -> option.replyText.isNotBlank() } }
        } catch (_: Exception) {
            null
        }
    }

    private fun sanitize(root: JsonObject): JsonObject = buildJsonObject {
        root.forEach { (key, value) ->
            when (key) {
                "vibe" -> when (value) {
                    is JsonObject -> {
                        val label = (value["label"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                        val score = (value["score"] as? JsonPrimitive)?.contentOrNull
                            ?.trim()
                            ?.let { s -> if (s.startsWith("-")) -1 else s.filter { it.isDigit() }.toIntOrNull() }
                            ?: -1
                        put("vibe", buildJsonObject {
                            put("label", label)
                            put("score", score)
                        })
                    }
                    is JsonPrimitive -> value.contentOrNull?.let { label ->
                        put("vibe", buildJsonObject {
                            put("label", label)
                            put("score", -1)
                        })
                    }
                    else -> Unit
                }
                "followUpQuestions", "quickActions", "newFacts" ->
                    put(key, stringArray(toStringList(value, splitOnCommas = key == "quickActions")))
                "coachMessage", "contextSummary", "chatSummary" ->
                    (value as? JsonPrimitive)?.contentOrNull?.let { put(key, it) }
                "options" -> put(key, sanitizeOptions(value))
                else -> put(key, value)
            }
        }
    }

    private fun sanitizeOptions(value: JsonElement): JsonArray {
        val items = when (value) {
            is JsonArray -> value
            is JsonObject -> JsonArray(listOf(value))
            else -> JsonArray(emptyList())
        }
        return buildJsonArray {
            items.forEach { item ->
                when (item) {
                    is JsonObject -> add(buildJsonObject {
                        item.forEach { (k, v) ->
                            when (k) {
                                "riskFlags" -> put(k, stringArray(toStringList(v, splitOnCommas = false)))
                                "toneLabel", "replyText", "strategyNote" ->
                                    (v as? JsonPrimitive)?.contentOrNull?.let { put(k, it) }
                                else -> put(k, v)
                            }
                        }
                    })
                    // A bare string option is still a usable reply.
                    is JsonPrimitive -> item.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                        add(buildJsonObject { put("replyText", it) })
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun toStringList(value: JsonElement, splitOnCommas: Boolean): List<String> = when (value) {
        is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        is JsonPrimitive -> {
            val s = value.contentOrNull.orEmpty()
            val separators = if (splitOnCommas) Regex("[,;\\n]") else Regex("[;\\n]")
            s.split(separators).map { it.trim() }.filter { it.isNotBlank() }
        }
        else -> emptyList()
    }

    private fun stringArray(items: List<String>): JsonArray = buildJsonArray {
        items.forEach { add(JsonPrimitive(it)) }
    }

    // ---------------------------------------------------------------------------------------
    // Structural repair
    // ---------------------------------------------------------------------------------------

    /**
     * Rebuilds bracket structure from the first "{": drops closers that would end the root
     * object while more fields follow, closes arrays/objects the model forgot to close when a
     * mismatched closer appears, removes trailing commas, and closes anything left open.
     */
    fun repair(text: String): String {
        val start = text.indexOf('{')
        if (start < 0) return text
        val out = StringBuilder()
        val stack = ArrayDeque<Char>()
        var inString = false
        var escape = false
        var i = start
        while (i < text.length) {
            val c = text[i]
            if (inString) {
                out.append(c)
                when {
                    escape -> escape = false
                    c == '\\' -> escape = true
                    c == '"' -> inString = false
                }
                i++
                continue
            }
            when (c) {
                '"' -> {
                    inString = true
                    out.append(c)
                }
                '{', '[' -> {
                    stack.addLast(c)
                    out.append(c)
                }
                '}', ']' -> {
                    val opener = if (c == '}') '{' else '['
                    if (stack.contains(opener)) {
                        // Close whatever the model forgot to close before this closer.
                        while (stack.last() != opener) {
                            trimTrailingComma(out)
                            out.append(if (stack.removeLast() == '{') '}' else ']')
                        }
                        if (stack.size == 1 && continuesWithMoreFields(text, i + 1)) {
                            // Premature close of the root object: skip it, keep reading fields.
                        } else {
                            trimTrailingComma(out)
                            stack.removeLast()
                            out.append(c)
                            if (stack.isEmpty()) return out.toString()
                        }
                    }
                    // Otherwise it is a stray or mismatched closer with no opener: drop it.
                }
                else -> out.append(c)
            }
            i++
        }
        if (inString) out.append('"')
        while (stack.isNotEmpty()) {
            trimTrailingComma(out)
            out.append(if (stack.removeLast() == '{') '}' else ']')
        }
        return out.toString()
    }

    private fun continuesWithMoreFields(text: String, from: Int): Boolean {
        var j = from
        while (j < text.length && text[j].isWhitespace()) j++
        return j < text.length && text[j] == ','
    }

    private fun trimTrailingComma(out: StringBuilder) {
        var k = out.length - 1
        while (k >= 0 && out[k].isWhitespace()) k--
        if (k >= 0 && out[k] == ',') out.setLength(k)
    }

    // ---------------------------------------------------------------------------------------
    // Stage 3: regex salvage
    // ---------------------------------------------------------------------------------------

    private fun stringField(name: String) = Regex("\"$name\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")

    private fun unescape(s: String): String = try {
        json.decodeFromString(String.serializer(), "\"$s\"")
    } catch (_: Exception) {
        s.replace("\\n", "\n").replace("\\\"", "\"")
    }

    /** Pulls each reply out by pattern when the structure cannot be repaired. */
    fun salvage(text: String): AiReplyResponse? {
        val replyRegex = stringField("replyText")
        val replies = replyRegex.findAll(text).toList()
        if (replies.isEmpty()) return null
        val toneRegex = stringField("toneLabel")
        val strategyRegex = stringField("strategyNote")
        val options = replies.mapIndexed { index, match ->
            // Models write toneLabel, replyText, strategyNote in that order: the label is the last
            // one before this reply, the note the first one after it (before the next reply).
            val before = text.substring(
                if (index == 0) 0 else replies[index - 1].range.last + 1,
                match.range.first,
            )
            val after = text.substring(
                match.range.last + 1,
                replies.getOrNull(index + 1)?.range?.first ?: text.length,
            )
            ReplyOption(
                toneLabel = toneRegex.findAll(before).lastOrNull()?.groupValues?.get(1)?.let(::unescape).orEmpty(),
                replyText = unescape(match.groupValues[1]),
                strategyNote = strategyRegex.find(after)?.groupValues?.get(1)?.let(::unescape).orEmpty(),
            )
        }
        val vibeLabel = Regex("\"vibe\"\\s*:\\s*\\{[^}]*?\"label\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            .find(text)?.groupValues?.get(1)?.let(::unescape)
        return AiReplyResponse(
            options = options,
            contextSummary = stringField("contextSummary").find(text)?.groupValues?.get(1)?.let(::unescape).orEmpty(),
            coachMessage = stringField("coachMessage").find(text)?.groupValues?.get(1)?.let(::unescape).orEmpty(),
            vibe = vibeLabel?.let { VibeRead(label = it, score = -1) },
        )
    }

    // ---------------------------------------------------------------------------------------
    // Text clean-up
    // ---------------------------------------------------------------------------------------

    /**
     * Em and en dashes read as machine-written and the user does not want them.
     * "3–5" becomes "3-5"; any other dash becomes a comma pause.
     */
    fun humanizeDashes(text: String): String {
        if (text.none { it == '\u2014' || it == '\u2013' }) return text
        return text
            .replace(Regex("(\\d)\\s*[\u2013\u2014]\\s*(\\d)"), "$1-$2")
            .replace(Regex("\\s*[\u2013\u2014]+\\s*(?=[.!?,;:]|$)"), "")
            .replace(Regex("^\\s*[\u2013\u2014]+\\s*"), "")
            .replace(Regex("\\s*[\u2013\u2014]+\\s*"), ", ")
            .replace(Regex(",\\s*,"), ",")
    }

    private fun clean(response: AiReplyResponse): AiReplyResponse = response.copy(
        contextSummary = humanizeDashes(response.contextSummary),
        coachMessage = humanizeDashes(response.coachMessage),
        vibe = response.vibe?.let { it.copy(label = humanizeDashes(it.label)) },
        followUpQuestions = response.followUpQuestions.map(::humanizeDashes),
        quickActions = response.quickActions.map(::humanizeDashes),
        newFacts = response.newFacts.map(::humanizeDashes),
        chatSummary = humanizeDashes(response.chatSummary),
        options = response.options.map { option ->
            option.copy(
                toneLabel = humanizeDashes(option.toneLabel),
                replyText = humanizeDashes(option.replyText),
                strategyNote = humanizeDashes(option.strategyNote),
                riskFlags = option.riskFlags.map(::humanizeDashes),
            )
        },
    )
}
