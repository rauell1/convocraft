package com.convocraft.app.privacy

/**
 * Local, best-effort PII redaction before text is sent to the model.
 *
 * This is intentionally conservative: it catches common sensitive patterns but does not
 * guarantee perfect detection. Attachments like screenshots/PDFs are still sent as images
 * when multimodal analysis is needed.
 */
object PiiRedactor {

    data class RedactionResult(
        val redactedText: String,
        val replacementCount: Int,
        val categories: Set<String>,
    ) {
        val wasRedacted: Boolean get() = replacementCount > 0
    }

    private data class Rule(
        val name: String,
        val regex: Regex,
        val replacement: String,
    )

    private val rules: List<Rule> = listOf(
        Rule(
            name = "email",
            regex = Regex(
                pattern = """\b[A-Z0-9._%+\-]+@[A-Z0-9.\-]+\.[A-Z]{2,}\b""",
                option = RegexOption.IGNORE_CASE,
            ),
            replacement = "[EMAIL_REDACTED]",
        ),
        Rule(
            name = "card",
            regex = Regex(
                pattern = """\b(?:\d[ -]*?){13,19}\b""",
            ),
            replacement = "[CARD_REDACTED]",
        ),
        Rule(
            name = "phone",
            regex = Regex(
                pattern = """(?<!\w)(?:\+?\d{1,3}[\s\-().]*)?(?:\(?\d{2,4}\)?[\s\-().]*){2,4}\d{2,4}(?!\w)""",
            ),
            replacement = "[PHONE_REDACTED]",
        ),
        Rule(
            name = "id",
            regex = Regex(
                pattern = """\b(?:SSN|TIN|NIN|ID|Passport|National ID|ID No\.?|ID Number)\s*[:#]?\s*[A-Z0-9\-]{4,}\b""",
                option = RegexOption.IGNORE_CASE,
            ),
            replacement = "[ID_REDACTED]",
        ),
        Rule(
            name = "iban",
            regex = Regex(
                pattern = """\b[A-Z]{2}\d{2}[A-Z0-9]{11,30}\b""",
            ),
            replacement = "[ACCOUNT_REDACTED]",
        ),
    )

    fun redact(text: String): RedactionResult {
        if (text.isBlank()) return RedactionResult(text, 0, emptySet())

        var result = text
        var count = 0
        val categories = linkedSetOf<String>()

        for (rule in rules) {
            val matches = rule.regex.findAll(result).count()
            if (matches > 0) {
                // For card/phone patterns, avoid redacting short normal numbers by applying
                // extra validation.
                if (rule.name == "card") {
                    val validated = redactCards(result)
                    if (validated.first != result) {
                        categories += rule.name
                        count += validated.second
                        result = validated.first
                    }
                    continue
                }
                if (rule.name == "phone") {
                    val validated = redactPhones(result)
                    if (validated.first != result) {
                        categories += rule.name
                        count += validated.second
                        result = validated.first
                    }
                    continue
                }

                result = rule.regex.replace(result, rule.replacement)
                categories += rule.name
                count += matches
            }
        }

        return RedactionResult(
            redactedText = result,
            replacementCount = count,
            categories = categories,
        )
    }

    private fun redactCards(text: String): Pair<String, Int> {
        val regex = Regex("""(?<!\w)(?:\d[ -]*?){13,19}(?!\w)""")
        var count = 0
        val out = regex.replace(text) { match ->
            val digits = match.value.filter { it.isDigit() }
            if (digits.length in 13..19 && luhnValid(digits)) {
                count++
                "[CARD_REDACTED]"
            } else {
                match.value
            }
        }
        return out to count
    }

    private fun redactPhones(text: String): Pair<String, Int> {
        // Match common phone formats while avoiding dates/times/short numbers.
        val regex = Regex(
            """(?<!\d)(?:\+\d{1,3}[\s\-]?)?(?:\(?\d{2,4}\)?[\s\-]?)\d{3,4}[\s\-]?\d{3,4}(?!\d)"""
        )
        var count = 0
        val out = regex.replace(text) { match ->
            val digits = match.value.filter { it.isDigit() }
            // Avoid redacting years, small quantities, or times.
            if (digits.length in 10..15) {
                count++
                "[PHONE_REDACTED]"
            } else {
                match.value
            }
        }
        return out to count
    }

    private fun luhnValid(number: String): Boolean {
        if (number.any { !it.isDigit() }) return false
        var sum = 0
        var alternate = false
        for (i in number.length - 1 downTo 0) {
            var n = number[i].digitToInt()
            if (alternate) {
                n *= 2
                if (n > 9) n -= 9
            }
            sum += n
            alternate = !alternate
        }
        return sum % 10 == 0
    }
}
