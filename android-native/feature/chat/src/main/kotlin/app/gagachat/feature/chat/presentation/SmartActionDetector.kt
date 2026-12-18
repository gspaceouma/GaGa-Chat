package app.gagachat.feature.chat.presentation

enum class SmartActionKind { SPLIT_BILL, LOCATION, POLL }

data class SmartActionSuggestion(val kind: SmartActionKind, val label: String)

data class DetectedMoney(val amountText: String, val currency: String)

object SmartActionDetector {
    private val money = Regex(
        """(?i)(৳|bdt|tk\.?|taka|টাকা|usd|\$|cny|rmb|¥|元|人民币)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)|([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(bdt|tk\.?|taka|টাকা|usd|cny|rmb|元|人民币)"""
    )
    private val mapLink = Regex("""(?i)https?://(?:www\.)?(?:maps\.google\.[^/]+|google\.[^/]+/maps|maps\.app\.goo\.gl)/\S+""")
    private val coordinatePair = Regex("""(?<!\d)(-?(?:[0-8]?\d(?:\.\d+)?|90(?:\.0+)?))\s*,\s*(-?(?:1[0-7]\d(?:\.\d+)?|[0-9]?\d(?:\.\d+)?|180(?:\.0+)?))(?!\d)""")

    fun money(text: String?): DetectedMoney? {
        val match = money.find(text.orEmpty()) ?: return null
        val token = (match.groups[1]?.value ?: match.groups[4]?.value).orEmpty().lowercase()
        val amount = (match.groups[2]?.value ?: match.groups[3]?.value)?.replace(",", "") ?: return null
        val currency = when {
            token in listOf("$", "usd") -> "USD"
            token in listOf("¥", "cny", "rmb", "元", "人民币") -> "CNY"
            else -> "BDT"
        }
        return DetectedMoney(amount, currency)
    }

    fun hasLocation(text: String?): Boolean {
        val raw = text.orEmpty()
        return mapLink.containsMatchIn(raw) || coordinatePair.containsMatchIn(raw)
    }

    fun detect(text: String?, isGroup: Boolean): List<SmartActionSuggestion> {
        val raw = text.orEmpty().trim()
        if (raw.isBlank()) return emptyList()
        val suggestions = linkedMapOf<SmartActionKind, SmartActionSuggestion>()
        val detectedMoney = money(raw)
        val looksLikeRecordedExpense = Regex("(?i)\\b(?:recorded|logged|added)\\s+(?:an?\\s+)?expense\\b")
            .containsMatchIn(raw)
        val looksLikeQuestion = raw.endsWith("?") || raw.endsWith("？")

        // Chat launch scope deliberately excludes Today/daily-life records.
        // Keep only communication-adjacent actions and in-chat payment splitting.
        // A statement that an expense was recorded is not a request to split a bill.
        if (detectedMoney != null && !looksLikeRecordedExpense) {
            suggestions[SmartActionKind.SPLIT_BILL] = SmartActionSuggestion(SmartActionKind.SPLIT_BILL, "Split bill")
        }
        if (hasLocation(raw)) suggestions[SmartActionKind.LOCATION] = SmartActionSuggestion(SmartActionKind.LOCATION, "Open location")
        if (isGroup && looksLikeQuestion) suggestions[SmartActionKind.POLL] = SmartActionSuggestion(SmartActionKind.POLL, "Turn into poll")
        return suggestions.values.take(3)
    }
}
