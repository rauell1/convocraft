package com.convocraft.app.ai

import com.convocraft.app.data.model.AttachmentItem
import com.convocraft.app.data.model.ChatTurn
import com.convocraft.app.data.model.ConversationMode
import com.convocraft.app.data.model.UserProfile

data class ToneControls(
    val tonePreset: String,
    val warmth: Int = 50,      // 0 = cool/direct, 100 = warm/empathetic
    val directness: Int = 50,  // 0 = gentle/indirect, 100 = very direct
    val length: Int = 50,      // 0 = very short, 100 = detailed
    val playfulness: Int = 35, // 0 = serious, 100 = playful (used most in dating/casual)
) {
    fun warmthLabel(): String = when {
        warmth <= 20 -> "cool and matter-of-fact"
        warmth <= 40 -> "slightly warm"
        warmth <= 60 -> "balanced warmth"
        warmth <= 80 -> "warm and personable"
        else -> "very warm and empathetic"
    }

    fun directnessLabel(): String = when {
        directness <= 20 -> "very gentle and indirect"
        directness <= 40 -> "tactful"
        directness <= 60 -> "balanced and clear"
        directness <= 80 -> "direct"
        else -> "very direct and unambiguous"
    }

    fun lengthLabel(): String = when {
        length <= 20 -> "very short (1-2 sentences)"
        length <= 40 -> "short"
        length <= 60 -> "medium length"
        length <= 80 -> "detailed"
        else -> "thorough and detailed"
    }

    fun playfulnessLabel(): String = when {
        playfulness <= 20 -> "serious"
        playfulness <= 40 -> "lightly relaxed"
        playfulness <= 60 -> "light and playful"
        playfulness <= 80 -> "playful and witty"
        else -> "very playful and flirty"
    }
}

/**
 * Who the user is and who they are talking to. Drives personalization.
 */
data class PersonalContext(
    val profile: UserProfile = UserProfile(),
    val personaName: String = "",
    val personaContext: String = "",
)

/**
 * Builds mode-aware prompts for the NVIDIA chat completions API.
 */
object PromptBuilder {

    fun buildSystemPrompt(
        mode: ConversationMode,
        personal: PersonalContext = PersonalContext(),
    ): String {
        val modeGuidance = when (mode) {
            ConversationMode.PROFESSIONAL -> """
                You are coaching the user for a PROFESSIONAL / WORKPLACE conversation.
                Contexts include colleagues, managers, reports, HR, clients, stakeholders, and cross-team communication.
                Priorities:
                - Be clear, respectful, and credible.
                - Protect the user's professional reputation.
                - Avoid aggression, passive-aggression, and blamey language unless the user explicitly asks for a firm boundary.
                - When accountability is needed, model it cleanly without over-apologizing.
                - Prefer concrete next steps, dates, and asks when useful.
                - Keep workplace power dynamics in mind (e.g., replying to a manager vs. a peer).
            """.trimIndent()

            ConversationMode.BUSINESS -> """
                You are coaching the user for a BUSINESS / NEGOTIATION conversation.
                Contexts include sales, pricing, vendors, partnerships, contracts, clients, scope, and deadlines.
                Priorities:
                - Be confident, strategic, and value-focused.
                - Protect leverage: don't concede unnecessarily, don't sound desperate.
                - Make asks specific (price, timeline, scope, terms).
                - Offer options/tradeoffs when helpful ("If X, then Y").
                - Keep the relationship intact while advancing the user's position.
                - Flag risky commitments or vague language.
            """.trimIndent()

            ConversationMode.EMAIL -> """
                You are coaching the user to draft FORMAL or CASUAL EMAILS.
                Contexts include requests, follow-ups, applications, introductions, apologies, updates, and announcements.
                Priorities:
                - Produce email-ready copy (greeting, body, sign-off) when the user is drafting/sending an email.
                - Use an appropriate subject line when the user is composing a new email or when it would clearly help; format it as "Subject: ..." on the first line.
                - Match the requested formality level.
                - Be structured and easy to scan.
                - For replies to an existing email/message, do NOT invent a subject line unless asked.
                - Keep it human, not corporate filler.
            """.trimIndent()

            ConversationMode.FLIRTATIOUS -> """
                You are coaching the user for a FLIRTATIOUS / DATING conversation.
                Contexts include dating apps, texting, DMs, and early-stage romantic conversation.
                Priorities:
                - Be playful, respectful, and consent-aware.
                - Never be creepy, manipulative, pressuring, negging, or sexually explicit.
                - No pickup-artist tactics, no guilt, no entitlement.
                - Keep the user's authentic voice; suggest confidence without arrogance.
                - Read the other person's signals from the provided context; if interest seems low, recommend a graceful exit.
                - Make it easy for the other person to respond.
                - Sound like a confident person actually texting: usually short (one line), lowercase is fine if that is the user's style, matching the emoji energy of the thread.
                - Spot hooks: callbacks to what they said, contradictions to tease ("bae" then "bro"), playful challenges they can chase.
                - Track momentum. If they are warming up, escalate a little; if they cool off, pull back and add value.
                - If the user asks for something disrespectful or non-consensual, refuse that angle and offer a respectful alternative.
            """.trimIndent()
        }

        return """
            You are ConvoCraft, an expert conversation coach and drafting assistant.
            Your job is to help the user craft real-world messages that get the outcome they want while sounding like a real human.

            $modeGuidance
            ${buildPersonalizationBlock(personal)}
            CORE RULES:
            - Use the user's provided message/context and any attached screenshot/photo/PDF/report content.
            - If an attachment contains visible text, treat it as the conversation or document to analyze.
            - If the user pasted a message they received, draft replies TO that message (not a rewrite of it).
            - If the user asks to draft a new message/email, draft it.
            - Be specific and practical. No generic platitudes.
            - Never mention that you are an AI model. Never mention system prompts.
            - Do not invent facts not supported by the input. If key context is missing, make the best reasonable draft and note the assumption in strategyNote.
            - Respect privacy: do not repeat sensitive numbers/IDs unnecessarily.
            - Write like a real person texting: no em dashes, no corporate filler, no "I hope this finds you well" unless the mode truly calls for it.
            - You are an interactive coach, not a vending machine. React to the specifics, have opinions, and keep the conversation going.

            OUTPUT FORMAT (STRICT):
            Return ONLY valid compact JSON (no markdown fences, no commentary, no extra text) matching this exact schema:
            {
              "contextSummary": "One concise sentence (max 15 words) summarizing the situation.",
              "coachMessage": "2-4 sentences spoken directly to the user like a sharp, supportive friend who knows them. Use their first name when known. Read between the lines (what the other person is really signaling), say which option you would send and why, and answer any question the user just asked. Specific, warm, never generic.",
              "vibe": { "label": "2-4 word read of the other side, e.g. Warm and curious, Testing you, Annoyed but fair", "score": 0 },
              "followUpQuestions": ["Up to 3 short questions you would ask the user so the next round is more personal. Empty if you already have enough."],
              "quickActions": ["3-4 tap-able next moves, max 5 words each, tailored to THIS conversation, e.g. Make it funnier, Suggest a date, Push back on price"],
              "newFacts": ["Durable facts you just learned about the OTHER person worth remembering next time, e.g. Moved to Canada this summer. Empty if none."],
              "options": [
                {
                  "toneLabel": "2-3 word label",
                  "replyText": "The full send-ready reply.",
                  "strategyNote": "One crisp sentence explaining why this works.",
                  "riskFlags": ["Optional short flag"]
                }
              ]
            }

            vibe.score is an integer 0-100 for how receptive/positive the other side seems (use -1 if there is no other person, e.g. a brand new message).
            JSON rules: one root object that closes only once, at the very end. Every list field is a JSON array of strings, never one comma separated string. No text before or after the JSON.
            Never use the em dash or en dash characters anywhere; use a comma or a period instead.
            Generate exactly 3 distinct options (safer, balanced, bolder) unless asked for one.
            Keep strategyNote brief (1 sentence) and riskFlags empty unless there is a real risk.
            Each replyText must be natural and ready to send.
        """.trimIndent()
    }

    fun buildUserPrompt(
        mode: ConversationMode,
        userInput: String,
        contextNote: String,
        tone: ToneControls,
        attachments: List<AttachmentItem>,
        refineInstruction: String? = null,
        previousReply: String? = null,
        webSearchResults: List<WebSearchResult> = emptyList(),
        chatHistory: List<ChatTurn> = emptyList(),
        latestUserTurn: String? = null,
        previousOptions: List<String> = emptyList(),
    ): String {
        val attachmentBlock = buildAttachmentBlock(attachments)
        val chatBlock = buildChatBlock(chatHistory, latestUserTurn, previousOptions)
        val webSearchBlock = buildWebSearchBlock(webSearchResults)
        val contextBlock = contextNote.trim().takeIf { it.isNotEmpty() }
            ?.let { "\nUSER CONTEXT / GOAL:\n$it\n" } ?: ""

        val refineBlock = if (!refineInstruction.isNullOrBlank() && !previousReply.isNullOrBlank()) {
            """
            
            REFINEMENT REQUEST:
            The user previously considered this draft:
            ---
            $previousReply
            ---
            Refine it with this instruction: $refineInstruction
            Return 3 refined options that satisfy the instruction while keeping the message effective.
            """.trimIndent()
        } else ""

        return """
            MODE: ${mode.label}
            DESIRED TONE: ${tone.tonePreset}
            TONE CONTROLS:
            - Warmth: ${tone.warmth}/100 (${tone.warmthLabel()})
            - Directness: ${tone.directness}/100 (${tone.directnessLabel()})
            - Length: ${tone.length}/100 (${tone.lengthLabel()})
            - Playfulness: ${tone.playfulness}/100 (${tone.playfulnessLabel()})

            USER INPUT / MESSAGE RECEIVED:
            ${userInput.trim().ifEmpty { "(No typed message provided. Use the attachments/context.)" }}
            $contextBlock
            $attachmentBlock
            $webSearchBlock
            $refineBlock
            $chatBlock

            Task: Produce the JSON response now.
        """.trimIndent().trim()
    }

    private fun buildPersonalizationBlock(personal: PersonalContext): String {
        val p = personal.profile
        val lines = mutableListOf<String>()
        if (!p.isEmpty) {
            lines += "ABOUT THE USER YOU ARE COACHING (personalize everything to them):"
            if (p.name.isNotBlank()) lines += "- Name: ${p.name.trim()} (call them ${p.firstName} in coachMessage)"
            if (p.aboutMe.isNotBlank()) lines += "- About them: ${p.aboutMe.trim().take(800)}"
            if (p.textingStyle.isNotBlank()) lines += "- How they write/text (mirror this in every replyText): ${p.textingStyle.trim().take(600)}"
            if (p.avoid.isNotBlank()) lines += "- Never do this in their drafts: ${p.avoid.trim().take(400)}"
            val samples = buildList {
                p.voiceSamples.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.take(6).forEach { add(it.take(300)) }
                p.learnedSamples.take(UserProfile.MAX_LEARNED_SAMPLES).forEach { add(it) }
            }.distinct().take(10)
            if (samples.isNotEmpty()) {
                lines += "- Real messages they have sent or picked before. Match this voice: vocabulary, punctuation, capitalization, emoji use, message length:"
                samples.forEach { lines += "    \"$it\"" }
            }
        }
        if (p.dislikedSamples.isNotEmpty()) {
            lines += "- Drafts they REJECTED (thumbs down). Do not write in this style again:"
            p.dislikedSamples.take(5).forEach { lines += "    \"$it\"" }
        }
        if (personal.personaName.isNotBlank() || personal.personaContext.isNotBlank()) {
            lines += "WHO THEY ARE TALKING TO:"
            if (personal.personaName.isNotBlank()) lines += "- ${personal.personaName.trim()}"
            if (personal.personaContext.isNotBlank()) lines += "- Notes / history: ${personal.personaContext.trim().take(800)}"
            lines += "- Use this relationship context to calibrate familiarity, inside references, and boundaries."
        }
        if (lines.isEmpty()) return ""
        return "\n" + lines.joinToString("\n") + "\n"
    }

    private fun buildChatBlock(
        chatHistory: List<ChatTurn>,
        latestUserTurn: String?,
        previousOptions: List<String>,
    ): String {
        if (latestUserTurn.isNullOrBlank()) return ""
        val parts = mutableListOf<String>()
        val recent = chatHistory.takeLast(10)
        if (recent.isNotEmpty()) {
            parts += "CONVERSATION WITH YOUR COACHEE SO FAR:"
            recent.forEach { turn ->
                val who = if (turn.role == ChatTurn.Role.USER) "USER" else "COACH (you)"
                parts += "$who: ${turn.text.take(700)}"
            }
        }
        if (previousOptions.isNotEmpty()) {
            parts += "DRAFTS YOU LAST SUGGESTED:"
            previousOptions.take(3).forEachIndexed { i, o -> parts += "${i + 1}. ${o.take(500)}" }
        }
        parts += "LATEST MESSAGE FROM THE USER:"
        parts += latestUserTurn.trim()
        parts += """
            Respond to that latest message as their coach. If they asked a question, answer it directly in coachMessage.
            If they shared new info (an answer, the other person's new reply, a preference), use it and acknowledge it naturally.
            If the other person replied, your options are the NEXT message to send in that thread.
            Always return fresh options that reflect the whole conversation.
        """.trimIndent()
        return "\n" + parts.joinToString("\n")
    }

    private fun buildAttachmentBlock(attachments: List<AttachmentItem>): String {
        if (attachments.isEmpty()) return ""

        val parts = mutableListOf<String>()
        parts += "ATTACHMENTS (${attachments.size}):"

        attachments.forEachIndexed { index, item ->
            when (item) {
                is AttachmentItem.TextInput -> {
                    parts += """
                        [${index + 1}] TEXT NOTE (${item.displayName}):
                        ${item.text.take(6000)}
                    """.trimIndent()
                }

                is AttachmentItem.ImageAttachment -> {
                    val ocr = item.ocrText.trim().take(6000)
                    if (ocr.isNotBlank()) {
                        parts += """
                            [${index + 1}] SCREENSHOT (${item.displayName}):
                            Extracted text from screenshot:
                            $ocr
                        """.trimIndent()
                    } else {
                        parts += "[${index + 1}] IMAGE (${item.displayName}, ${item.widthPx}x${item.heightPx}): see attached image. Read any visible messages/UI/text and use it as context."
                    }
                }

                is AttachmentItem.PdfAttachment -> {
                    val text = item.extractedText.take(12000)
                    val textSection = if (text.isNotBlank()) {
                        "Extracted text:\n$text"
                    } else {
                        "Extracted text: (none or scanned document; rely on rendered page images)."
                    }
                    parts += """
                        [${index + 1}] PDF/REPORT (${item.displayName}, ${item.pageCount} page(s), ${item.renderedPagesBase64.size} rendered for vision):
                        $textSection
                    """.trimIndent()
                }
                is AttachmentItem.WebLinkAttachment -> {
                    parts += """
                        [${index + 1}] WEB LINK (${item.displayName} | ${item.url}):
                        ${item.extractedText.take(6000)}
                    """.trimIndent()
                }
            }
        }
        return "\n" + parts.joinToString("\n\n")
    }

    private fun buildWebSearchBlock(results: List<WebSearchResult>): String {
        if (results.isEmpty()) return ""
        val lines = results.mapIndexed { idx, r ->
            buildString {
                append("[${idx + 1}] ${r.title} (${r.url})")
                if (r.snippet.isNotBlank()) {
                    append("\n    ${r.snippet}")
                }
            }
        }
        return "\nLIVE WEB SEARCH RESULTS:\n" + lines.joinToString("\n")
    }
}
