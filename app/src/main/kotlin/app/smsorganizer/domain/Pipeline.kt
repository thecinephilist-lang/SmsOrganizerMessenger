package app.smsorganizer.domain

/**
 * Single entry point that turns (sender, body) into a Decision.
 * Order: rules -> people -> bundled AI (per mode) -> your list's actions -> Strict Sender Control.
 * Everything is driven by the user's own lists, people and rules; nothing is hard-coded to a category.
 */
class Pipeline(
    private val rules: RuleEngine,
    categories: List<Category>,
    private val people: PeopleIndex,
    private val ai: AiClassifier?,
    private val cfg: PipelineConfig,
    private val isKnownContact: (String) -> Boolean,
    private val isApprovedCore: (String) -> Boolean,
    /** What you did with this sender before (senderCore -> list id). Routes without any AI. Null = no memory. */
    private val memory: (String) -> String? = { null },
) {
    private val cats = categories.associateBy { it.id }
    private val fallback: Category = cats[Cats.PERSONAL] ?: categories.minByOrNull { it.position }
        ?: Category(Cats.PERSONAL, "Personal", "person")

    /** [forcedCategoryId] pins a message the user moved by hand, so re-sorting never overrides their decision. */
    fun decide(sender: String, body: String, forcedCategoryId: String? = null): Decision {
        val o = rules.evaluate(sender, body)
        val person = people.find(sender)

        var cat = fallback
        var confidence = 0.5f
        var source = Source.DEFAULT
        var suggestion: Suggestion? = null

        val forced = forcedCategoryId?.let { cats[it] }
        val ruleCat = o.categoryId?.let { cats[it] }
        val personCat = person?.categoryId?.let { cats[it] }
        val memoryCat = memory(Senders.core(sender))?.let { cats[it] }
        when {
            forced != null -> { cat = forced; confidence = 1f; source = Source.USER }
            ruleCat != null -> { cat = ruleCat; confidence = 1f; source = Source.RULE }
            personCat != null -> { cat = personCat; confidence = 1f; source = Source.PERSON }
            person != null -> { source = Source.PERSON; confidence = 1f }
            memoryCat != null -> { cat = memoryCat; confidence = 0.95f; source = Source.MEMORY }
            cfg.aiEnabled && ai != null -> {
                val s = ai.suggest(sender, body)
                val target = s?.categoryId?.let { cats[it] }
                if (s != null && target != null && target.id != fallback.id) {
                    if (cfg.aiMode == AiMode.AUTO && s.confidence >= cfg.aiThreshold) { cat = target; confidence = s.confidence; source = Source.AI }
                    else suggestion = s // never changes anything silently
                }
            }
        }

        // Filed under OTPs (by a rule, by you, or by memory): pull the code out even if the text has no "OTP" wording.
        val extracted = Extractor.extract(body, forceOtp = cat.id == Cats.OTP && source != Source.DEFAULT)

        // A kept message (person or "never junk" rule) must not stay in a logged list: it would be invisible in every tab.
        if (source != Source.USER && cat.isLogged && (o.forceKeep || person != null)) {
            val home = personCat?.takeIf { !it.isLogged } ?: fallback.takeIf { !it.isLogged } ?: cats.values.firstOrNull { !it.isLogged }
            if (home != null) { cat = home; if (person != null) source = Source.PERSON }
        }

        val known = o.allowSender || person != null || isApprovedCore(Senders.core(sender)) || isKnownContact(sender)
        val logged = cat.isLogged
        val pending = !logged && cfg.strict && !known && !cat.exemptStrict

        val bucket = when {
            logged && CatAction.ARCHIVE in cat.actions -> Bucket.ARCHIVE
            logged -> Bucket.JUNK
            pending -> Bucket.PENDING
            else -> Bucket.PRIMARY
        }
        return Decision(
            categoryId = cat.id, confidence = confidence, source = source, bucket = bucket,
            extracted = extracted, matchedRuleId = o.ruleId,
            markRead = CatAction.MARK_READ in cat.actions,
            silence = CatAction.SILENCE in cat.actions || (pending && cfg.strictSilencePending) || person?.notify == NotifyMode.SILENT,
            priority = person?.notify == NotifyMode.PRIORITY,
            locked = cat.locked || person?.locked == true,
            personId = person?.id,
            suggestion = suggestion,
        )
    }
}
