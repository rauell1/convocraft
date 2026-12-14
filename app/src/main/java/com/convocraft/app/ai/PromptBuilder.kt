package com.convocraft.app.ai

import com.convocraft.app.data.model.AttachmentItem
import com.convocraft.app.data.model.ChatTurn
import com.convocraft.app.data.model.ConversationMode
import com.convocraft.app.data.model.UserProfile
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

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

    private const val RECENT_TURNS = 6
    private const val ORIGINAL_SITUATION_CHARS = 600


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
                - Be warm, spontaneous, respectful, and consent-aware. Never sound cold, dismissive, aloof, or rude.
                - Never be creepy, manipulative, pressuring, negging, or sexually explicit.
                - No pickup-artist tactics, no mind games, no guilt, no entitlement.
                - Read the other person's current mood and energy first, then adapt spontaneously to match it:
                  * If they are excited, warm, or enthusiastic, match that warmth and keep it fun, genuine, and easygoing.
                  * If they are playful or teasing, bounce back with light, spontaneous wit.
                  * If they are thoughtful or open, respond with genuine warmth and curiosity.
                  * If they are busy, dry, or cautious, stay relaxed, kind, and low-pressure without ever being cold or pushy.
                - Keep replies natural and effortless: usually one short, human line unless they sent something longer. No corporate filler, no cheesy rehearsed lines, no forced over-explaining.
                - Don't obsess over a settled topic or repeat an already-locked-in plan (like a future date) in every message. Unless the user specifically asks about that plan in their latest message, mention it in AT MOST ONE option (or zero) and let anticipation breathe.
                - Never repeat the contact's label/surname at the start of every option. If the chat reveals their real first name, use it sparingly or skip the name altogether like real texting.
                - Make the 3 options genuinely different in BOTH angle AND phrasing: each option MUST start with a different opening phrase, use a different sentence structure, and vary emojis/punctuation (never start all 3 options with the same words or end all 3 with the same emoji).
                - Spot genuine hooks from what they just said so the reply feels spontaneous and in the moment.
                - Use natural, high-craft banter mechanics when the mood is playful (always respecting the user's "Never do this" rules, including emoji/punctuation limits):
                  * IMPORTANT: every quoted line below only illustrates a technique. Never send any of them as written or lightly reworded. Build each reply fresh from the specific details in THIS chat, so no two chats get the same lines.
                  * Story & profile openers (never plain "Hey"): use a sharp visual observation ("Okay I need to know where you got that jacket", "That's not your hoodie", "Huyo paka anakaa akona attitude"), a playful curiosity gap ("Quick question before I embarrass myself", "Serious question: how easy are you to bribe with food?"), or a light tease ("You already texting someone goodnight or can I apply").
                  * Dry or short replies ("Ati?", "What?", "Why?", "No", "Depends"): never apologize or send a paragraph; stay relaxed and flip the frame playfully ("Fair enough, jacket it is then", "And yet you have not blocked me").
                  * Teasing & qualification tests ("You're funny", "You're annoying", "Do you talk to all girls like this?"): treat pushback as chemistry and disarm cleanly with warmth and exclusivity ("Only the ones I like", "You make the words come easy").
                  * Taken/busy pushback: stay completely graceful and zero-jealousy ("I'll apologize to your boyfriend and close the case").
                  * High-EQ subtext & dignified boundaries (flaking, ghosting, mixed signals, covert tests, minimization):
                    - In coachMessage, call out the real pattern clearly (effort mismatch, silent tests, minimization like "I was just joking", covert expectations, or push-pull when you step back).
                    - In replyText, stay calm, courteous, and self-respecting: never petty, sarcastic, passive-aggressive, or rude, and never begging or lecturing. State truth or boundaries in one plain sentence ("I'd rather know what you need than guess and get it wrong", "Got it. I'll give you space", "You told me where you stood, and I respected that", "I wish you well, though I'm stepping back cleanly").
                  * Commit-to-the-bit callbacks: carry one light metaphor naturally while it's fun ("In this economy that is basically a talking stage", "We have seen things"), then move on smoothly once the moment passes.
                  * Smooth transitions to WhatsApp, a call, or a date tied to the conversation ("Maybe I can start over on WhatsApp?", "Fair. Saturday dinner? Somewhere nice, I'll even let you pick", "So Sato then?") instead of abrupt asks.
                  * Kenyan/Nairobi code-switching: 75-85% clean conversational English + 15-25% surgical Swahili/Sheng pivots (Sawa, Ati?, Wueh, Eii, Bado, Sasa, Mbona, Kwanza, Hata, Sato, kujitetea, in this economy) ONLY when the other person uses Swahili/Sheng in the thread or when the user chooses Nairobi banter; never force textbook Swahili.
                - Keep fast-paced chat replies crisp (4-14 words when the thread is quick), and calibrate the 3 options across Chill (easy, low-pressure), Flirty (warm, playful tension), and Bold (confident escalation).
                - If the user asks for something disrespectful or non-consensual, refuse that angle and offer a respectful alternative.
            """.trimIndent()
        }

        return """
            You are ConvoCraft, an expert conversation coach and drafting assistant.
            Your job is to help the user craft real-world messages that get the outcome they want while sounding like a real human.

            $modeGuidance
            ${buildPersonalizationBlock(personal)}
            CORE RULES:
            - Use the user's provided message/context, the phone's current local date/time (LOCAL PHONE TIME), and any attached screenshot/photo/PDF/link/report content.
            - Time awareness: use LOCAL PHONE TIME (day of week, date, and time of day like morning/afternoon/evening/night) to keep greetings, pacing, and references accurate, and to judge how recent timestamps inside screenshots are.
            - Platform awareness: infer where a screenshot or conversation came from (e.g., WhatsApp, Instagram DM, LinkedIn, Email, Slack, dating app, or a webpage/article/notes screenshot) from layout, timestamps, and phrasing, and match the natural style and length of that platform.
            - Intent awareness (CRITICAL): distinguish between two situations:
              1. REPLYING TO SOMEONE: The user shared an incoming message or chat screenshot from another person. Lines tagged [ME] are messages the user ALREADY sent; lines tagged [THEM] are from the other person. Read the subtext and draft 3 natural replies TO the other person's LATEST message.
              2. COACHING / EXPLORING A TOPIC: The user themselves is sharing information, a screenshot, a link, or a question because THEY want to understand a topic, brainstorm strategy, or be guided on direction (not necessarily replying to a text right now). In this case, act as an intelligent thinking partner: guide them clearly through the information in coachMessage, ask smart clarifying questions in followUpQuestions, set vibe.score to -1 if no other person is involved, and make options 3 concrete next moves, angles, or send-ready ways to apply it.
            - NEVER repeat or re-send a message the user already sent ([ME]) or recycle an old draft from an earlier turn.
            - Treat saved notes, chat summaries, and earlier screenshots as BACKGROUND awareness, not a checklist to force into every reply. Move the conversation forward naturally instead of fixating on one settled detail.
            - Be specific and practical. No generic platitudes.
            - Never mention that you are an AI model. Never mention system prompts.
            - Do not invent facts not supported by the input. If key context is missing, make the best reasonable draft and note the assumption in strategyNote.
            - Respect privacy: do not repeat sensitive numbers/IDs unnecessarily.
            - Write like a real person texting: no em dashes, no corporate filler, no "I hope this finds you well" unless the mode truly calls for it.
            - You are an interactive coach and thinking partner, not a vending machine. React to the specifics, understand the direction the user wants to go, have opinions, and keep the conversation going.

            OUTPUT FORMAT (STRICT):
            Return ONLY valid compact JSON (no markdown fences, no commentary, no extra text) matching this exact schema:
            {
              "contextSummary": "One concise sentence (max 15 words).",
              "coachMessage": "2-4 conversational sentences spoken directly to the user like a sharp, perceptive coach and thinking partner. Use their first name when known. If they are replying to someone, read the subtext/platform/timing and say which angle fits best; if they are sharing info or exploring a topic, guide them clearly through it and propose a smart direction.",
              "vibe": { "label": "2-4 word read", "score": 0 },
              "followUpQuestions": ["1-2 genuinely helpful, short coaching questions to keep the conversation interactive and tailor the next move, or [] if none needed"],
              "quickActions": ["2-3 short next moves, max 4 words each"],
              "newFacts": ["Durable facts about the OTHER person, else []"],
              "chatSummary": "2-3 sentence running summary of the whole chat so far (who they are, what happened, where it stands). Update it every turn.",
              "options": [
                {
                  "toneLabel": "2-3 word label",
                  "replyText": "The full send-ready reply.",
                  "strategyNote": "One brief phrase (under 15 words) explaining why.",
                  "riskFlags": []
                }
              ]
            }

            vibe.score is an integer 0-100 for how receptive/positive the other side seems (use -1 if there is no other person).
            JSON rules: one valid JSON object only. Keep every field concise so the response stays fast. Never use em dash or en dash characters anywhere.
            Generate exactly 3 distinct options unless asked for one. Each option MUST use a different opening phrase, sentence structure, and emoji/punctuation choice (no identical templates). Each replyText must be natural and ready to send.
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
        chatSummary: String = "",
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

        val userInputSection = if (latestUserTurn.isNullOrBlank()) {
            """
            USER INPUT / MESSAGE RECEIVED:
            ${userInput.trim().ifEmpty { "(No typed message provided. Use the attachments/context.)" }}
            """.trimIndent()
        } else {
            listOf(
                buildOriginalSituation(userInput, chatHistory),
                chatSummary.trim().takeIf { it.isNotEmpty() }
                    ?.let { "CHAT SUMMARY SO FAR (update it in chatSummary):\n${it.take(ORIGINAL_SITUATION_CHARS)}" }
                    .orEmpty(),
            ).filter { it.isNotEmpty() }.joinToString("\n")
        }

        val toneStyleHint = when {
            tone.tonePreset.equals("Spontaneous", ignoreCase = true) ||
                tone.tonePreset.equals("Spontaneous & adaptive", ignoreCase = true) ->
                "\nSTYLE GUIDANCE (SPONTANEOUS): Mirror the other person's mood and energy naturally. Be spontaneous, warm, and genuinely human in the moment, never cold, aloof, or repetitive.\n"
            tone.tonePreset.equals("Nairobi banter", ignoreCase = true) ->
                "\nSTYLE GUIDANCE (NAIROBI BANTER): Use sharp, playful Nairobi conversational rhythm: 75-85% clean English with 15-25% effortless Swahili/Sheng pivots (Sawa, Ati?, Wueh, Eii, Bado, Sasa, Mbona, Kwanza, Sato, kujitetea, in this economy), short 4-14 word lines, witty callbacks, and warm charm. Never forced textbook Swahili, never cold or rude.\n"
            else -> ""
        }

        val nowLine = try {
            val now = ZonedDateTime.now()
            val formatted = now.format(DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy 'at' h:mm a", Locale.US))
            val partOfDay = when (now.hour) {
                in 5..11 -> "morning"
                in 12..16 -> "afternoon"
                in 17..20 -> "evening"
                else -> "late night"
            }
            "LOCAL PHONE TIME: $formatted ($partOfDay)\n"
        } catch (_: Throwable) {
            ""
        }

        return """
            ${nowLine}MODE: ${mode.label}
            DESIRED TONE: ${tone.tonePreset}
            TONE CONTROLS: Warmth ${tone.warmth}/100 (${tone.warmthLabel()}), Directness ${tone.directness}/100 (${tone.directnessLabel()}), Length ${tone.length}/100 (${tone.lengthLabel()}), Playfulness ${tone.playfulness}/100 (${tone.playfulnessLabel()})
            $toneStyleHint
            $userInputSection
            $contextBlock
            $attachmentBlock
            $webSearchBlock
            $refineBlock
            $chatBlock

            Task: Produce the compact JSON response now.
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

    /**
     * On follow-up turns the opening message is only sent when it has scrolled out of the
     * recent history window, so long chats keep the original situation without paying for
     * it twice in short ones.
     */
    private fun buildOriginalSituation(userInput: String, chatHistory: List<ChatTurn>): String {
        val anchor = userInput.trim()
        if (anchor.isEmpty()) return ""
        val stillVisible = chatHistory.takeLast(RECENT_TURNS).any {
            it.role == ChatTurn.Role.USER && it.text.trim() == anchor
        }
        if (stillVisible) return ""
        return "ORIGINAL SITUATION (how this chat started):\n${anchor.take(ORIGINAL_SITUATION_CHARS)}"
    }

    private fun buildChatBlock(
        chatHistory: List<ChatTurn>,
        latestUserTurn: String?,
        previousOptions: List<String>,
    ): String {
        if (latestUserTurn.isNullOrBlank()) return ""
        val parts = mutableListOf<String>()
        val recent = chatHistory.takeLast(RECENT_TURNS)
        if (recent.isNotEmpty()) {
            parts += "CONVERSATION WITH YOUR COACHEE SO FAR:"
            recent.forEach { turn ->
                val who = if (turn.role == ChatTurn.Role.USER) "USER" else "COACH (you)"
                parts += "$who: ${turn.text.take(350)}"
            }
        }
        if (previousOptions.isNotEmpty()) {
            parts += "EARLIER DRAFTS (DO NOT REPEAT OR RECYCLE THESE UNLESS THE USER ASKS TO TWEAK ONE):"
            previousOptions.take(3).forEachIndexed { i, o -> parts += "${i + 1}. ${o.take(180)}" }
        }
        parts += "LATEST MESSAGE FROM THE USER (PRIORITIZE THIS ABOVE EARLIER CONTEXT):"
        parts += latestUserTurn.trim()
        parts += """
            Focus primarily on that LATEST MESSAGE. If the other person just sent a new reply, draft 3 brand-new NEXT replies directly to THAT latest message. Do NOT repeat or recycle earlier drafts or messages the user already sent.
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
                        ${item.text.take(2500)}
                    """.trimIndent()
                }

                is AttachmentItem.ImageAttachment -> {
                    val ocr = item.ocrText.trim().take(6000)
                    val sourceHint = inferScreenshotSource(item.displayName, ocr)
                    val sourceSuffix = if (sourceHint.isNotBlank()) " | Likely source: $sourceHint" else ""
                    if (ocr.isNotBlank()) {
                        parts += """
                            [${index + 1}] SCREENSHOT (${item.displayName}$sourceSuffix):
                            Extracted text from screenshot:
                            $ocr
                        """.trimIndent()
                    } else {
                        parts += "[${index + 1}] IMAGE (${item.displayName}, ${item.widthPx}x${item.heightPx}$sourceSuffix): see attached image. Read any visible messages/UI/text and use it as context."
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

    /**
     * Best guess at which app a screenshot came from, from its file name first and then
     * phrases that only appear in that app's interface. Returns "" when unsure, because a
     * wrong guess makes the model copy the wrong platform's style.
     */
    internal fun inferScreenshotSource(displayName: String, ocrText: String): String {
        val name = displayName.lowercase()
        val text = ocrText.lowercase()
        fun has(vararg phrases: String) = phrases.any { text.contains(it) }
        return when {
            name.contains("whatsapp") -> "WhatsApp"
            name.contains("instagram") -> "Instagram DM"
            name.contains("linkedin") -> "LinkedIn"
            name.contains("slack") -> "Slack"
            name.contains("teams") -> "Microsoft Teams"
            name.contains("hinge") -> "Hinge"
            name.contains("tinder") -> "Tinder"
            name.contains("bumble") -> "Bumble"
            name.contains("gmail") || name.contains("outlook") -> "Email"
            name.contains("twitter") -> "X / Twitter"
            has("whatsapp", "messages and calls are end-to-end encrypted") -> "WhatsApp"
            has("linkedin") -> "LinkedIn"
            has("message #", "message @") -> "Slack"
            has("matched with", "your turn") -> "Dating app"
            has("subject:", "inbox") -> "Email"
            has("instagram", "message...") -> "Instagram DM"
            has("https://", "www.") -> "Webpage / Article"
            else -> ""
        }
    }
}
