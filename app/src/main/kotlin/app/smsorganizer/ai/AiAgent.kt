package app.smsorganizer.ai

import app.smsorganizer.App
import app.smsorganizer.data.*
import app.smsorganizer.domain.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex

data class ReviewSummary(
    val reviewed: Int = 0, val proposals: Int = 0, val applied: Int = 0, val skipped: Int = 0,
    val error: String? = null, val retryLater: Boolean = false, val remaining: Int = 0, val busy: Boolean = false,
)

/**
 * The "AI manager". It never sends, replies, forwards or deletes. Its whole vocabulary is four typed proposals
 * (SET_CATEGORY, NEW_CATEGORY, NEW_RULE, ALLOW_SENDER); only SET_CATEGORY can be auto-applied, and only in Auto mode above your threshold.
 *
 * It only looks at messages that are still unsorted AND come from a number it has never seen (the repository queues nothing else).
 * How much it does per run, how long it may run, and whether a model may load at all come from the performance mode.
 */
class AiAgent(private val app: App) {
    private val db get() = app.db

    /** [manual] = you tapped "Run review now": works in every mode (Very lite uses only the offline keywords) and ignores idle rules. */
    suspend fun runReview(manual: Boolean = false): ReviewSummary {
        if (!runLock.tryLock()) return ReviewSummary(busy = true)   // another run is already going; never two at once
        try {
            val s = app.settings.flow.first()
            val prof = Perf.profile(s.perfMode)
            if (!prof.backgroundReview && !manual) return ReviewSummary(remaining = db.messages().aiQueueSize())
            app.repo.ensureSeeded()
            val mined = if (prof.backgroundReview || manual) app.repo.mineRules() else 0   // free, local, deterministic
            val provider = if (prof.modelAllowed) ProviderRegistry.resolve(app, s) else null
            val batch = if (manual) maxOf(prof.batchSize, 40) else prof.batchSize
            val deadline = System.currentTimeMillis() + if (manual) 120_000L else prof.runBudgetMs

            val cats = db.categories().all().map { it.toDomain() }
            val system = AiProtocol.systemPrompt(cats)
            val bundled = BundledClassifier(db.corrections().all().associate { it.senderCore to it.categoryId })
            var reviewed = 0; var proposals = mined; var applied = 0; var skipped = 0
            try {
                for (m in db.messages().aiQueue(batch)) {
                    if (System.currentTimeMillis() > deadline) break
                    if (provider == null) {
                        // Offline path: the built-in keyword classifier. No model, no RAM, no network.
                        db.messages().aiDone(m.id); reviewed++
                        val sug = bundled.suggest(m.sender, m.body) ?: continue
                        if (sug.categoryId == m.categoryId) continue
                        if (propose(s, ProposalKind.SET_CATEGORY, m, sug.categoryId, null, sug.confidence, sug.reason, "Built-in keywords")) applied++ else proposals++
                    } else {
                        // Privacy gate: what may a REMOTE model ever see? Not people, not locked content, not codes, not texts from phone numbers.
                        if (provider.isRemote && (m.locked || m.personId != null || m.categoryId == Cats.OTP || m.otp != null || Senders.kind(m.sender) == SenderKind.PERSON)) {
                            db.messages().aiDone(m.id); skipped++; continue
                        }
                        val senderLabel = if (Senders.kind(m.sender) == SenderKind.ALPHANUMERIC) m.senderCore else "[NUMBER]"
                        val user = AiProtocol.userPrompt(senderLabel, Redactor.redact(m.body, s.aiRedact))
                        val raw = try { provider.complete(system, user) } catch (e: AiHttpException) {
                            log(provider, user, "HTTP ${e.code}", false)
                            return ReviewSummary(reviewed, proposals, applied, skipped, error = e.message, retryLater = e.code == 429 || e.code >= 500, remaining = db.messages().aiQueueSize())
                        } catch (e: Exception) {
                            log(provider, user, e.message.orEmpty(), false)
                            return ReviewSummary(reviewed, proposals, applied, skipped, error = e.message ?: "Request failed", retryLater = true, remaining = db.messages().aiQueueSize())
                        }
                        log(provider, user, raw, true)
                        reviewed++
                        db.messages().aiDone(m.id)
                        val r = AiProtocol.parse(raw, cats)
                        if (r != null) {
                            val kind = if (r.categoryId != null) ProposalKind.SET_CATEGORY else ProposalKind.NEW_CATEGORY
                            if (!(kind == ProposalKind.SET_CATEGORY && r.categoryId == m.categoryId)) {
                                if (propose(s, kind, m, r.categoryId, r.newCategoryName, r.confidence, r.reason, provider.label)) applied++ else proposals++
                            }
                        }
                        if (provider.isRemote) delay(800)                  // be gentle with free tiers
                    }
                    if (prof.pauseMs > 0) delay(prof.pauseMs)              // never pin the CPU
                }
            } finally {
                if (prof.releaseModelAfterRun) LiteRtLmProvider.release()  // give a slow phone its memory back
            }
            return ReviewSummary(reviewed, proposals, applied, skipped, remaining = db.messages().aiQueueSize())
        } finally { runLock.unlock() }
    }

    /** Stores a proposal; in Auto mode a confident SET_CATEGORY is applied straight away. Returns true when applied. */
    private suspend fun propose(s: AppSettings, kind: ProposalKind, m: MessageEntity, cat: String?, newName: String?, conf: Float, reason: String, label: String): Boolean {
        val p = ProposalEntity(kind = kind.name, messageId = m.id, categoryId = cat, newName = newName, senderCore = m.senderCore,
            confidence = conf, reason = reason, provider = label, status = "PENDING", createdAt = System.currentTimeMillis())
        val id = app.repo.propose(p)
        if (kind == ProposalKind.SET_CATEGORY && s.pipeline.aiMode == AiMode.AUTO && conf >= s.pipeline.aiThreshold) {
            app.repo.approve(p.copy(id = id)); return true       // low-risk, reversible, logged
        }
        return false
    }

    /** One tiny harmless request so you can verify an endpoint/model/key before enabling it. */
    suspend fun testProvider(): String {
        val s = app.settings.flow.first()
        val provider = (if (Perf.profile(s.perfMode).modelAllowed) ProviderRegistry.resolve(app, s) else null)
            ?: return "No model is active. Check the performance mode (Very lite and Lite never load a model), the master switch, URL, model and, for on-device, the imported model."
        val cats = DefaultCategories.all()
        val user = AiProtocol.userPrompt("BANKCO", "Your a/c is debited by Rs ### at SHOP. Avl bal Rs ###.")
        return try {
            val raw = provider.complete(AiProtocol.systemPrompt(cats), user)
            log(provider, user, raw, true)
            AiProtocol.parse(raw, cats)?.let { "Works. It answered: ${it.categoryId ?: it.newCategoryName} (${(it.confidence * 100).toInt()}%)" } ?: "Reached the model but the answer wasn't valid JSON. Try a more capable model."
        } catch (e: Exception) { log(provider, user, e.message.orEmpty(), false); "Failed: ${e.message}" }
        finally { if (Perf.profile(s.perfMode).releaseModelAfterRun) LiteRtLmProvider.release() }
    }

    private suspend fun log(p: AiProvider, sent: String, received: String, ok: Boolean) {
        db.aiLog().insert(AiLogEntity(ts = System.currentTimeMillis(), provider = p.label, remote = p.isRemote, sent = sent.take(700), received = received.take(500), ok = ok))
        db.aiLog().trim()
    }

    private companion object { val runLock = Mutex() }
}
