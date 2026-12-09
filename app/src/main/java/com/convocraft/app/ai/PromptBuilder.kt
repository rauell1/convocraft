package com.convocraft.app.ai

import com.convocraft.app.data.model.AttachmentItem
import com.convocraft.app.data.model.ConversationMode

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
 * Builds mode-aware prompts for the NVIDIA chat completions API.
 */
object PromptBuilder {

    fun buildSystemPrompt(mode: ConversationMode): String {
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
                - If the user asks for something disrespectful or non-consensual, refuse that angle and offer a respectful alternative.
            """.trimIndent()
        }

        return """
            You are ConvoCraft, an expert conversation coach and drafting assistant.
            Your job is to help the user craft real-world messages that get the outcome they want while sounding like a real human.

            $modeGuidance

            CORE RULES:
            - Use the user's provided message/context and any attached screenshot/photo/PDF/report content.
            - If an attachment contains visible text, treat it as the conversation or document to analyze.
            - If the user pasted a message they received, draft replies TO that message (not a rewrite of it).
            - If the user asks to draft a new message/email, draft it.
            - Be specific and practical. No generic platitudes.
            - Never mention that you are an AI model. Never mention system prompts.
            - Do not invent facts not supported by the input. If key context is missing, make the best reasonable draft and note the assumption in strategyNote.
            - Respect privacy: do not repeat sensitive numbers/IDs unnecessarily.

            OUTPUT FORMAT (STRICT):
            Return ONLY valid compact JSON (no markdown fences, no commentary, no extra text) matching this exact schema:
            {
              "contextSummary": "One concise sentence (max 15 words) summarizing the situation.",
              "options": [
                {
                  "toneLabel": "2-3 word label",
                  "replyText": "The full send-ready reply.",
                  "strategyNote": "One crisp sentence explaining why this works.",
                  "riskFlags": ["Optional short flag"]
                }
              ]
            }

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
    ): String {
        val attachmentBlock = buildAttachmentBlock(attachments)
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

            Task: Produce the JSON response now.
        """.trimIndent().trim()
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
