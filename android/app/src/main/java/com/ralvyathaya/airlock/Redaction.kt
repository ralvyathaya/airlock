package com.ralvyathaya.airlock

internal data class EntitySuggestion(val type: String, val value: String)

private val emailPattern = Regex(
    """(?i)(?<![\p{L}\p{N}._%+\-])[a-z0-9._%+\-]+@[a-z0-9\-]+(?:\.[a-z0-9\-]+)*\.[a-z]{2,}(?![\p{L}\p{N}])""",
)
private val phonePattern = Regex(
    """(?<![\p{L}\p{N}$€£])(?:\+\d{8,15}|(?:\+\d{1,3}[ .\-]?)?(?:\(\d{2,4}\)[ .\-]?|\d{2,4}[ .\-])\d{3,4}[ .\-]\d{3,4}|0\d{8,13})(?![\p{L}\p{N}])""",
)
private const val currencyMarker = """(?:\p{Sc}|(?i:\b(?:USD|IDR|EUR|GBP|AUD|CAD|SGD|THB|INR|JPY|CNY|MYR|PHP|NZD|HKD|CHF|AED|SAR|BRL|MXN|KRW|VND|TWD)\b))"""
private val currencyBeforeNumber = Regex("""$currencyMarker[ \t]*$""")
private val currencyAfterNumber = Regex("""^[ \t]*$currencyMarker""")

private data class Match(val range: IntRange, val type: String, val original: String)

internal fun redactContacts(original: String): Review {
    val emails = emailPattern.findAll(original).map { Match(it.range, "EMAIL", it.value) }
    val phones = phonePattern.findAll(original)
        .filterNot { match ->
            val start = match.range.first
            val end = match.range.last + 1
            val prefix = original.substring((start - 16).coerceAtLeast(0), start)
            val suffix = original.substring(end, (end + 16).coerceAtMost(original.length))
            currencyBeforeNumber.containsMatchIn(prefix) || currencyAfterNumber.containsMatchIn(suffix)
        }
        .map { Match(it.range, "PHONE", it.value) }
    return replaceMatches(Review(original, emptyList()), (emails + phones).toList())
}

internal fun applySuggestions(review: Review, suggestions: List<EntitySuggestion>): Review {
    val matches = suggestions.flatMap { (type, value) ->
        val supported = type == "CLIENT" || type == "PERSON"
        val name = value.length in 2..80 && value.any(Char::isLetter) &&
            value.all { it.isLetter() || it in " .&'’-" } && value.count { it == ' ' } < 8 && value == value.trim()
        if (!supported || !name) return@flatMap emptyList()

        val exactName = Regex("""(?<![\p{L}\p{N}_])${Regex.escape(value)}(?![\p{L}\p{N}_])""")
        exactName.findAll(review.text).map { Match(it.range, type, it.value) }.toList()
    }
    return replaceMatches(review, matches)
}

private fun replaceMatches(review: Review, matches: List<Match>): Review {
    val usedTokens = placeholderPattern.findAll(review.text).map { it.value }.toMutableSet()
    val replacements = linkedMapOf<Pair<String, String>, Replacement>()
    val nextNumber = mutableMapOf<String, Int>()
    val output = StringBuilder()
    var offset = 0

    for (match in matches.sortedWith(compareBy<Match> { it.range.first }.thenByDescending { it.range.last })) {
        if (match.range.first < offset) continue
        val replacement = replacements.getOrPut(match.type to match.original) {
            var number = nextNumber.getOrDefault(match.type, 1)
            var token = "[${match.type}_${number++}]"
            while (!usedTokens.add(token)) token = "[${match.type}_${number++}]"
            nextNumber[match.type] = number
            Replacement(match.original, token)
        }
        output.append(review.text, offset, match.range.first).append(replacement.token)
        offset = match.range.last + 1
    }
    output.append(review.text, offset, review.text.length)
    return Review(output.toString(), review.replacements + replacements.values)
}
