# AI plan

## Goal
An assistant that helps you **manage and organize** your messages (sort, propose lists and rules, tidy up) while you stay in
control, and while the default build still has **no network path at all**.

## Principles
1. **Suggest first.** Every AI result is a typed *proposal*. You approve, reject, or (only for low-risk moves, in Auto mode) let it apply above your confidence threshold.
2. **Tiny vocabulary.** A model can do four things: `SET_CATEGORY`, `NEW_CATEGORY`, `NEW_RULE`, `ALLOW_SENDER`. It cannot send, reply, forward, delete, call tools, or change settings.
3. **Validate everything.** Replies are parsed against *your* lists (`AiProtocol.parse`). Unknown ids, free text, and new-list names that aren't plain short names are discarded. A hostile SMS ("ignore previous instructions...") can at worst pick one of your lists.
4. **Local by default.** Built-in keywords and the on-device model never leave the phone. Network AI exists only in the `full` flavor, behind a master switch that is off by default.
5. **Redact, then restrict.** Anything bound for a non-local endpoint is redacted (`Redactor`), and some messages are never sent at all (below).
6. **Transparent.** Every request is logged as sent (AI log screen), including whether it left the device. One tap clears it.
7. **Reversible.** Auto-applied moves are logged and can be moved back; structural changes (new lists, rules, approvals) always wait for you.

## Architecture
```
SMS arrives -> Pipeline (rules -> people -> bundled keyword AI) -> stored, notified
                 |  unsorted + not a known person
                 v
           aiState = 1 queue --(WorkManager, off the receive path)--> AiAgent
                                                                        |
                                    +-----------------------------------+-----------------+
                                    v                  v                                   v
                              Built-in (none)   LiteRtLmProvider (on-device)     OpenAiCompatProvider
                                                 .litertlm model file             https API or local server
                                    \________________________  ________________________/
                                                             v
                                   AiProtocol.parse -> Proposal -> Approve | Reject | Auto (SET_CATEGORY only)
```
Also local and deterministic: `RuleMiner` finds senders you always sort the same way and proposes a rule for each.

## Engines
| Engine | Runs | Needs | Leaves device? | Notes |
|---|---|---|---|---|
| Built-in keywords + your corrections | On device | nothing | No | Always on, instant, in the receive path |
| **On-device model (LiteRT-LM)** | On device | A `.litertlm` model file you import | **No** | Works in the Play flavor. Same engine as Google AI Edge Gallery |
| API: free-tier cloud | Provider's servers | `full` flavor, INTERNET, API key, master switch | **Yes (redacted)** | Gemini API, Groq, OpenRouter `:free` models via their OpenAI-compatible endpoints |
| API: local server | Your phone / PC / LAN | `full` flavor, INTERNET | Only to that machine | Ollama, llama.cpp, the LiteRT-LM CLI's OpenAI-compatible server, LM Studio |
| Gemini Nano via AICore | On device | Supported device + API | No | **Planned, not wired** |

### About "internal APIs from apps like Edge Gallery"
Google AI Edge Gallery is an experimental showcase app built on LiteRT-LM. The documentation I found points developers to the
LiteRT-LM library (its Kotlin API is listed as stable) and to the Gallery's open source code; I did not find a documented way for
another app to call into Gallery. So instead of depending on an undocumented bridge, this project embeds the same engine and lets
you import the same kind of model file. If another app exposes a real API later, it plugs in as one more `AiProvider`.

### Free API caveats (verify before relying on them)
- Free tiers have rate limits and change often; model names change too, so you type the model name yourself.
- Some free tiers may retain or train on prompts. That is why remote use is opt-in, redacted, and excludes sensitive messages.
- Plain `http://` is only allowed for loopback / private-network hosts (`AiEndpoints.validate`); everything else must be `https://`.
- The API key is encrypted with an Android Keystore key and never logged.

## What a remote model may and may not see
| Never sent | Sent only after redaction |
|---|---|
| Texts from phone numbers; anyone in People; locked lists or people; anything with a code (OTP) | Texts from alphanumeric sender IDs that no rule or person claimed |
| Raw digits (Strict) or 4+ digit runs (Light), links, emails, phone numbers | Sender is reduced to the brand ID (`HDFCBK`) or `[NUMBER]` |

## Threats and mitigations
| Threat | Mitigation |
|---|---|
| Prompt injection inside an SMS | Strict output schema validated against your lists; model has no tools; text delimited and declared untrusted |
| Data exfiltration | No INTERNET in the Play flavor; master switch off by default; redaction + never-send rules; AI log |
| Runaway automation | Only `SET_CATEGORY` can auto-apply, only in Auto mode, only above your threshold; per-run limits; backoff on 429/5xx |
| Key theft | Keystore-encrypted key; no redirects (key can't be forwarded to another host); app backups disabled |
| Wrong categories | Hand-made moves are pinned and never re-sorted; corrections teach the classifier; everything is movable |

## Roadmap
**Phase 1 (this drop):** proposal queue, provider abstraction, built-in + LiteRT-LM + OpenAI-compatible engines, redaction, AI log, rule mining, PIN, per-list and per-person locks.

**Phase 2: prove it before trusting it.**
- *Shadow mode*: the model runs silently for N days; the app compares its answers with your corrections and shows precision per list. Auto mode is only offered above a measured threshold (suggest 95%).
- Pin concrete model + LiteRT-LM versions, add the GPU backend, add a model download helper that only fetches a URL you paste.
- Gemini Nano via AICore adapter behind the same interface (verify current API and device support first).

**Phase 3: manage more, still by proposal.**
- Natural-language commands ("make a Travel list and file airline texts there") turned into the same four typed proposals, using LiteRT-LM tool use (for example FunctionGemma) with automatic tool execution **off**.
- Daily digest (spend, bills due) computed locally from extracted amounts and due dates.
- Semantic search with an on-device embedding model.
- Scam/phishing scoring that only ever *flags*.

**Phase 4:** biometric unlock as a PIN alternative, scheduled review windows (charging + Wi-Fi for remote), export/import of lists, rules and people (encrypted file).

## Non-goals
Auto-replying, forwarding, deleting, calling anyone, reading anything outside SMS, any analytics.
