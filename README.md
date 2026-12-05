# SMS Organizer (Android, Kotlin, Jetpack Compose + Material 3)

A personal SMS organizer. All parsing, categorization and filtering happen **on the device**. The app ships
**without the INTERNET permission**, so there is no server, cloud, or telemetry path to leak data through.

## What it does
- **Your own lists.** Add, rename, reorder, recolor, and delete any list, including the defaults. Each list has its own behavior: send to Junk log or archive, mark read, silence, show/hide in New, pass Strict Sender Control, lock with PIN, plus optional quick keywords. Defaults (Finance, OTPs, Bills, Personal, Junk) can be restored any time.
- **Rules.** Keyword, sender ID, starts-with, equals or regex; priority overrides; "never junk"; "allow sender". Built-ins are editable and deletable.
- **People.** Names with several numbers or sender IDs, grouped (Family, Friends, Work, VIP or your own). People are approved senders, never junked, and can have their own list, notification style (normal, silent, priority) and PIN lock. Import from contacts or add by hand.
- **PIN everywhere.** One PIN (salted PBKDF2, throttled retries) can lock the whole app, People, Sorting, AI, Settings, Junk log and Pending, plus individual lists and people. Locked messages are masked in the inbox, search and notifications.
- **Tabs.** New (unseen) first; opening a message files it under its list. Junk log and Pending are inspectable.
- **AI manager.** Proposals you approve; built-in offline AI, an on-device model (LiteRT-LM), and optional OpenAI-compatible APIs (full flavor only). See `docs/AI_PLAN.md`.
- **Real messenger.** Open any conversation, reply, start a new message (search contacts by name or number), pin messages, and bulk-manage with select-all (long-press a tab): mark read/unread, pin, archive, trash, move, send to OTPs/Junk, delete for good.
- **Keywords.** Rule keywords are separated by commas (`bank, visa, ticket`). A default rule sends every message containing "bank" to Finance (editable).
- **OTP popup.** New codes appear in a dedicated popup (copy / open chat); any message can be added to OTPs by hand; the key button lists recent codes.
- **Swipes.** Left and right swipes are configurable in Settings (archive, delete, read/unread, pin, junk, OTPs, move to a list).
- **Performance modes.** Very lite, Lite, Normal, Full. The app checks the device and recommends one; Full shows a warning. The AI only handles unsorted messages from new numbers, runs when idle, and sleeps when the queue is empty. Sorted senders are routed by rules, People and sender memory without any AI.
- **Themes.** Light/dark/auto, Android or iOS look, a Persian-color slider, and user-made themes.
- **Privacy.** Play flavor has no INTERNET permission.

## Status (read this first)
| Layer | State |
|---|---|
| `domain/` rules, lists, people, pipeline, PIN, redaction, AI protocol | **Compiled and tested**: 27 checks pass (`DomainTest`) |
| `data/`, `sms/`, `ai/`, `ui/`, `notify/` | Complete starter code, **not yet compiled or run on a device** (no Android SDK was available). Expect a few compile fixes on first sync, especially around the LiteRT-LM and Compose calls |
| MMS | Not supported (stubs only; no longer in scope) |
| Gemini Nano / AICore | Not wired; see AI plan |

## Build
1. Open the folder in a current Android Studio and let Gradle sync (versions are in `build.gradle.kts` / `app/build.gradle.kts`).
2. Pick a variant:
   - `playDebug` / `playRelease`: Play Store behavior. Works only as the **default SMS app**. **No INTERNET permission.**
   - `fullDebug`: also offers **read-only mode** and **API AI providers** (adds INTERNET). Not Play-eligible; for sideload/F-Droid.
3. Run on a device or emulator with telephony. First launch walks through the default-SMS role.
4. Unit tests: `./gradlew :app:testPlayDebugUnitTest` (generate the Gradle wrapper first with `gradle wrapper`).

## Structure
```
app/src/main/kotlin/app/smsorganizer/
  domain/   Pure Kotlin. Model (Category, Person, Rule), RuleEngine, Classifier, Pipeline, Security (PIN), AiSupport (Redactor, AiProtocol, RuleMiner, endpoint checks)
  data/     Room (messages, categories, rules, people, proposals, ai_log...), DataStore settings, Keystore secrets, MessageRepository
  sms/      Receivers, importer, sender, default-SMS role helpers, stubs
  ai/       AiProvider (LiteRT-LM on-device, OpenAI-compatible), AiAgent (review + proposals), AiReviewWorker
  notify/   Notifier (masks locked/OTP text, priority channel)
  ui/       Inbox, People, Sorting (Lists + Rules), AI manager, Settings, PIN UI, Onboarding, theme/
app/src/full/AndroidManifest.xml   INTERNET, only in the full flavor
```

## How a message is handled (`Pipeline.decide`)
1. **Hand-made move** (pinned), else **rules** (highest priority first), else **person** (their list/never junk), else bundled **AI** per mode.
2. Your list's actions: Junk log / archive, mark read, silence.
3. **Strict Sender Control**: unknown senders go to **Pending** unless a person, contact, approved sender, allow-rule, or a list marked "Pass Strict".
4. Locked list or person: message masked until PIN.
5. Still unsorted? Queued for the **AI manager** (background), which only creates proposals.

Tabs: **New** = unseen messages. Opening one marks it seen and files it under its list. A list that opts out of New shows its unseen messages in its own tab, so nothing is ever invisible.

## Theming
Light / Dark / Auto, an Android (Material 3) or iOS look, a slider restricted to eight Persian colors, and user-made themes
(name + primary + accent, both from the Persian palette).

## Docs
- `docs/PLAY_COMPLIANCE.md`: permissions, Play Console declarations, role flow, edge cases, and the review risks to know about.
