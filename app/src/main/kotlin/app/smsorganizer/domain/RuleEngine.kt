package app.smsorganizer.domain

import java.util.regex.PatternSyntaxException

/** Evaluates user + built-in rules. Pure Kotlin: no Android imports, fully unit-testable. */
class RuleEngine(rules: List<Rule>) {
    private val active = rules.filter { it.enabled }
        .sortedWith(compareByDescending<Rule> { it.priority }.thenBy { it.id })
    private val regexes = HashMap<Rule, Regex?>()

    data class Outcome(
        val categoryId: String? = null,
        val ruleId: Long? = null,
        val allowSender: Boolean = false,
        val forceKeep: Boolean = false,
        val matchedIds: List<Long> = emptyList(),
    )

    fun evaluate(sender: String, body: String): Outcome {
        var cat: String? = null
        var ruleId: Long? = null
        var allow = false
        var keep = false
        val ids = mutableListOf<Long>()
        for (r in active) {
            if (!matches(r, sender, body)) continue
            ids += r.id
            if (cat == null && r.categoryId != null) { cat = r.categoryId; ruleId = r.id }
            allow = allow || r.allowSender
            keep = keep || r.forceKeep
            if (r.stopProcessing && cat != null) break
        }
        return Outcome(cat, ruleId, allow, keep, ids)
    }

    fun matches(r: Rule, sender: String, body: String): Boolean {
        val target = if (r.field == MatchField.SENDER) sender else body
        return when (r.type) {
            MatchType.KEYWORDS -> Keywords.split(r.pattern).any { target.contains(it, ignoreCase = true) }
            MatchType.CONTAINS -> target.contains(r.pattern, ignoreCase = true)
            MatchType.STARTS_WITH -> target.trim().startsWith(r.pattern, ignoreCase = true)
            MatchType.EQUALS -> target.trim().equals(r.pattern.trim(), ignoreCase = true)
            MatchType.REGEX -> {
                val re = regexes.getOrPut(r) { compile(r.pattern) } ?: return false
                try { re.containsMatchIn(Budgeted(target, REGEX_BUDGET)) } catch (_: IllegalStateException) { false }
            }
        }
    }

    companion object {
        private const val REGEX_BUDGET = 200_000

        private fun compile(p: String): Regex? =
            try { Regex(p, RegexOption.IGNORE_CASE) } catch (_: PatternSyntaxException) { null }

        /** Returns an error message, or null when the pattern is valid. */
        fun validateRegex(p: String): String? =
            try { Regex(p); null } catch (e: PatternSyntaxException) { e.description ?: "Invalid pattern" }
    }

    /** Aborts runaway (catastrophic-backtracking) user regexes instead of freezing the receiver. */
    private class Budgeted(private val s: CharSequence, private var budget: Int) : CharSequence {
        override val length get() = s.length
        override fun get(index: Int): Char {
            if (--budget < 0) throw IllegalStateException("regex budget exceeded")
            return s[index]
        }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = s.subSequence(startIndex, endIndex)
        override fun toString() = s.toString()
    }
}

/** Keyword lists are typed separated by commas (the Persian comma and new lines work too). Blank entries are ignored. */
object Keywords {
    private val sep = Regex("[,\u060C;\\n]")
    fun split(raw: String): List<String> = raw.split(sep).map { it.trim() }.filter { it.isNotEmpty() }
    fun join(words: List<String>): String = words.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(",")
}

object DefaultRules {
    const val BANK_RULE_NAME = "Word \"bank\""

    private fun r(name: String, pat: String, cat: String, prio: Int) =
        Rule(name = name, field = MatchField.BODY, type = MatchType.REGEX, pattern = pat, categoryId = cat, priority = prio, builtIn = true)

    /** Every message that contains the word "bank" goes to Finance (editable, deletable, priority above the OTP rule). */
    fun bankRule() = Rule(name = BANK_RULE_NAME, field = MatchField.BODY, type = MatchType.KEYWORDS, pattern = "bank,\u0628\u0627\u0646\u06A9",
        categoryId = Cats.FINANCE, priority = 110, builtIn = true)

    fun all(): List<Rule> = listOf(
        bankRule(),
        r("OTP codes", "\\b(otp|one[- ]time (password|pin)|verification code|passcode|security code|login code)\\b", Cats.OTP, 100),
        r("Bank & payments", "\\b(debited|credited|a/c|acct|avl\\.? ?bal|upi|txn|withdrawn|spent|imps|neft)\\b", Cats.FINANCE, 80),
        r("Bills & reminders", "\\b(bill|due (on|by|date)|invoice|statement|recharge|expires?|premium|emi|outstanding)\\b", Cats.BILLS, 70),
        r("Promotions", "(\\d+% ?off|\\bsale\\b|\\boffer\\b|cashback|discount|coupon|voucher|free gift|limited time|shop now|bit\\.ly|tinyurl|t&c apply|unsubscribe)", Cats.PROMO, 60),
    )
}
