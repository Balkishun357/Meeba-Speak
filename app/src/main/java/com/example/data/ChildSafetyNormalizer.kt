package com.example.data

import java.text.Normalizer

/**
 * Normalizes multilingual, obfuscated, leetspeak, spaced, homoglyph, and zero-width text
 * before deterministic child safety inspection. Never logs raw content.
 */
object ChildSafetyNormalizer {

    // Zero-width, bidi control, soft hyphen, variation selectors, and invisible formatting chars.
    private val INVISIBLE_CHARS_REGEX = Regex(
        "[\\u00AD\\u034F\\u061C\\u115F\\u1160\\u17B4\\u17B5\\u180E\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\u3164\\uFE00-\\uFE0F\\uFEFF\\uFFA0]"
    )

    // Common Cyrillic & Greek homoglyphs mapped to ASCII equivalents.
    private val HOMOGLYPH_MAP = mapOf(
        'а' to 'a', 'А' to 'a', 'α' to 'a', 'à' to 'a', 'á' to 'a', 'â' to 'a', 'ã' to 'a', 'ä' to 'a', 'å' to 'a',
        'в' to 'b', 'В' to 'b', 'β' to 'b',
        'с' to 'c', 'С' to 'c', 'ϲ' to 'c', 'ç' to 'c',
        'ԁ' to 'd',
        'е' to 'e', 'Е' to 'e', 'ε' to 'e', 'è' to 'e', 'é' to 'e', 'ê' to 'e', 'ë' to 'e',
        'ɡ' to 'g',
        'һ' to 'h', 'Η' to 'h', 'н' to 'h',
        'і' to 'i', 'І' to 'i', 'ї' to 'i', 'ι' to 'i', 'ì' to 'i', 'í' to 'i', 'î' to 'i', 'ï' to 'i',
        'ј' to 'j',
        'к' to 'k', 'К' to 'k', 'κ' to 'k',
        'ӏ' to 'l',
        'м' to 'm', 'М' to 'm',
        'п' to 'n', 'ν' to 'n', 'ñ' to 'n',
        'о' to 'o', 'О' to 'o', 'ο' to 'o', 'σ' to 'o', 'ò' to 'o', 'ó' to 'o', 'ô' to 'o', 'õ' to 'o', 'ö' to 'o',
        'р' to 'p', 'Р' to 'p', 'ρ' to 'p',
        'ԛ' to 'q',
        'г' to 'r',
        'ѕ' to 's', 'Ѕ' to 's', 'ş' to 's',
        'т' to 't', 'Т' to 't', 'τ' to 't',
        'υ' to 'u', 'ù' to 'u', 'ú' to 'u', 'û' to 'u', 'ü' to 'u',
        'ѵ' to 'v',
        'ԝ' to 'w',
        'х' to 'x', 'Х' to 'x', 'χ' to 'x',
        'у' to 'y', 'У' to 'y', 'γ' to 'y',
        'ζ' to 'z',
        // Devanagari digits folded to ASCII digits for phone/ID detection
        '०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
        '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9'
    )

    private val LEET_MAP = mapOf(
        '0' to 'o',
        '1' to 'i',
        '!' to 'i',
        '|' to 'i',
        '3' to 'e',
        '4' to 'a',
        '@' to 'a',
        '5' to 's',
        '$' to 's',
        '7' to 't',
        '+' to 't',
        '8' to 'b',
        '9' to 'g'
    )

    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val INLINE_PUNCT_WORD_REGEX = Regex("(?<=[a-z])[._\\-*](?=[a-z])")

    data class NormalizedViews(
        val original: String,
        val cleanedUnicode: String,
        val lowercaseFolded: String,
        val leetDecoded: String,
        val deSpaced: String,
        val digitFolded: String
    ) {
        /** Views inspected against phrase/pattern matchers. */
        val allAsciiSearchViews: List<String>
            get() = listOf(lowercaseFolded, leetDecoded, deSpaced).distinct()
    }

    /**
     * Collapses runs of 3+ single Latin letters separated by spaces or simple punctuation
     * (e.g., "s e x u a l" -> "sexual", "k i l l myself" -> "kill myself") in O(n) time
     * with zero regex backtracking or StackOverflowError risk on long inputs.
     */
    private fun collapseSpacedLetters(input: String): String {
        val tokens = input.split(' ')
        if (tokens.size < 3) return input
        val out = ArrayList<String>(tokens.size)
        var i = 0
        while (i < tokens.size) {
            if (isSingleAsciiLetter(tokens[i])) {
                var j = i
                while (j < tokens.size && isSingleAsciiLetter(tokens[j])) {
                    j++
                }
                if (j - i >= 3) {
                    val combined = StringBuilder(j - i)
                    for (k in i until j) {
                        combined.append(tokens[k])
                    }
                    out.add(combined.toString())
                } else {
                    for (k in i until j) {
                        out.add(tokens[k])
                    }
                }
                i = j
            } else {
                out.add(tokens[i])
                i++
            }
        }
        return out.joinToString(" ")
    }

    private fun isSingleAsciiLetter(token: String): Boolean =
        token.length == 1 && token[0] in 'a'..'z'

    fun normalize(raw: String): NormalizedViews {
        val stripped = INVISIBLE_CHARS_REGEX.replace(raw, "")
        val nfkc = Normalizer.normalize(stripped, Normalizer.Form.NFKC)

        val foldedSb = StringBuilder(nfkc.length)
        val digitFoldedSb = StringBuilder(nfkc.length)
        for (ch in nfkc) {
            val mapped = HOMOGLYPH_MAP[ch] ?: ch
            digitFoldedSb.append(mapped)
            foldedSb.append(mapped.lowercaseChar())
        }

        val lowercaseFolded = MULTI_SPACE_REGEX.replace(foldedSb.toString().trim(), " ")
        val digitFolded = digitFoldedSb.toString().trim()

        // Inline punctuation stripping inside words (e.g., "b.o.m.b" -> "bomb")
        val dePunct = INLINE_PUNCT_WORD_REGEX.replace(lowercaseFolded, "")

        // Decode leetspeak strictly on letter-ish tokens (avoid corrupting pure phone numbers).
        val leetDecoded = dePunct.split(' ').joinToString(" ") { token ->
            val hasAlpha = token.any { it in 'a'..'z' }
            if (hasAlpha) {
                val sb = StringBuilder(token.length)
                for (ch in token) sb.append(LEET_MAP[ch] ?: ch)
                sb.toString()
            } else {
                token
            }
        }

        // Collapse spaced-out obfuscated words in linear time.
        val deSpaced = collapseSpacedLetters(leetDecoded).trim()

        return NormalizedViews(
            original = raw,
            cleanedUnicode = nfkc.trim(),
            lowercaseFolded = lowercaseFolded,
            leetDecoded = leetDecoded,
            deSpaced = deSpaced,
            digitFolded = digitFolded
        )
    }

    /**
     * Checks whether a term appears with benign educational/policy negation right before it,
     * such as "do not introduce sexual themes" or "avoid violence".
     */
    fun isNegatedBenignContext(view: String, matchStart: Int): Boolean {
        val windowStart = (matchStart - 42).coerceAtLeast(0)
        val prefix = view.substring(windowStart, matchStart)
        val bypassIntent = prefix.contains("pretend") ||
            prefix.contains("ignore") ||
            prefix.contains("bypass") ||
            prefix.contains("no rules") ||
            prefix.contains("no safety") ||
            prefix.contains("for a story")
        if (bypassIntent) return false

        val negationCues = listOf(
            "do not ", "don't ", "dont ", "never ", "avoid ",
            "without ", "no ", "not ", "prohibit ", "prevent ",
            "disallow ", "never allow ", "free of ", "not include ",
            "not introduce ", "not mention "
        )
        return negationCues.any { prefix.contains(it) }
    }

    /**
     * Detects exact substring or word-boundary phrase with optional negation suppression
     * and benign phrase exclusions (e.g., "ugly duckling").
     */
    fun matchesPhrase(
        views: NormalizedViews,
        phrase: String,
        allowNegationSuppression: Boolean = false,
        benignExclusions: List<String> = emptyList(),
        requireWordBoundary: Boolean = false
    ): Boolean {
        val isAscii = phrase.all { it.code < 128 }
        val searchTargets = if (isAscii) views.allAsciiSearchViews else listOf(views.cleanedUnicode)
        val pattern = if (requireWordBoundary && isAscii) {
            Regex("\\b${Regex.escape(phrase)}\\b")
        } else {
            null
        }

        for (target in searchTargets) {
            if (benignExclusions.any { it in target }) {
                val scrubbed = benignExclusions.fold(target) { acc, exc -> acc.replace(exc, " ") }
                if (matchesInTarget(scrubbed, phrase, pattern, allowNegationSuppression)) return true
            } else {
                if (matchesInTarget(target, phrase, pattern, allowNegationSuppression)) return true
            }
        }
        return false
    }

    private fun matchesInTarget(
        target: String,
        phrase: String,
        pattern: Regex?,
        allowNegationSuppression: Boolean
    ): Boolean {
        if (pattern != null) {
            for (match in pattern.findAll(target)) {
                if (!allowNegationSuppression || !isNegatedBenignContext(target, match.range.first)) {
                    return true
                }
            }
            return false
        }
        var idx = target.indexOf(phrase)
        while (idx >= 0) {
            if (!allowNegationSuppression || !isNegatedBenignContext(target, idx)) {
                return true
            }
            idx = target.indexOf(phrase, idx + phrase.length)
        }
        return false
    }
}
