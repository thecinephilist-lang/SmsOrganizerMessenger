# Google Play compliance notes

> Policy text changes. Re-read the current **Permissions and APIs that Access Sensitive Information** policy and the
> **SMS and Call Log permissions** help-center page before every submission. Nothing here is legal advice.

## 1. The honest summary
- READ_SMS / RECEIVE_SMS / SEND_SMS / RECEIVE_MMS / RECEIVE_WAP_PUSH are **restricted permissions** on Google Play. They are
  allowed for apps whose **core functionality is being the default SMS (or Phone/Assistant) handler**, plus a short list of
  narrow exceptions. A pure "organizer that sits beside the user's real SMS app" is **not** one of the exceptions
  (as far as the policy reads at time of writing, verify), so this project takes the **default SMS handler** route.
- Being the default handler means Play expects a **complete messaging app**: receive, **send**, compose, and (per Play's
  default-handler requirements) MMS handling. This starter has SMS receive, a minimal compose/send screen, and **MMS stubs only**.
  Expect review to flag missing MMS or thin send/compose functionality. Budget time to build those before submitting, or
  distribute the `full` flavor outside Play (F-Droid / direct APK).
- Without the default role there is no Play-compliant way to read the full inbox. The `full` flavor's read-only mode is for sideloading.

## 2. Permissions actually requested
| Permission | Why | When |
|---|---|---|
| READ_SMS, RECEIVE_SMS, SEND_SMS, RECEIVE_MMS, RECEIVE_WAP_PUSH | Default-SMS role components | Granted by Android when the user accepts the role dialog |
| POST_NOTIFICATIONS | Message/OTP notifications | Runtime prompt (Android 13+), optional |
| READ_CONTACTS | Treat saved contacts as approved senders | Runtime prompt, optional; app works without it |
| INTERNET | AI providers you configure (API / local server) | **`full` flavor only**; absent from the Play build |
| *(none)* READ_PHONE_STATE, READ_CALL_LOG | Deliberately absent | n/a |

Not requesting READ_PHONE_STATE means SIM **names** aren't shown; messages still carry their `subscription id` (see Dual-SIM).

## 3. Play Console checklist
1. **App content → Sensitive app permissions → SMS and Call Log**: submit the Permissions Declaration Form.
   - Core functionality: *Default SMS handler*.
   - Describe the feature: receive, store, display, send SMS; on-device sorting is a feature **of** the messaging app.
   - Provide a short **demo video** showing: onboarding explanation → role dialog → receiving a message → sorting → sending a reply.
2. **Data safety form**: SMS content is processed **on device only** and never transmitted. State "no data collected / shared".
   This is accurate only while the app has no INTERNET permission and no SDK that sends data. Keep it that way.
3. **Privacy policy URL** (required): say what is read, that it stays on device, how to wipe it (uninstall / clear data), and that backups are disabled.
4. **No deceptive behavior**: the role prompt only appears from an explicit tap (`Onboarding`), with the explanation shown first. Declining leaves the app in a clear "SMS access needed" state; it does not nag or loop.
5. **Target API level** must meet Play's current requirement (the sample uses 35; bump as needed).
6. App icon, screenshots and the feature list should describe messaging first, organization second.

## 4. Default-handler role flow (RoleManager)
- API 29+: `RoleManager.createRequestRoleIntent(ROLE_SMS)` launched via `ActivityResultContracts.StartActivityForResult`.
  API 26-28: `Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT`. See `sms/DefaultSmsRole.kt`.
- Required components (all in `AndroidManifest.xml`): `SMS_DELIVER` receiver (`BROADCAST_SMS`), `WAP_PUSH_DELIVER` receiver
  (`BROADCAST_WAP_PUSH`), a `SEND/SENDTO` activity for `sms/smsto/mms/mmsto`, and a `RESPOND_VIA_MESSAGE` service (`SEND_RESPOND_VIA_MESSAGE`).
- As default app you **must** write incoming SMS to the system provider yourself (`SmsProvider.insertInbox`) and sent SMS to `Sms.Sent`.
- `MainActivity.onResume` re-checks access, so a revoked role or permission returns the user to onboarding instead of crashing.
- Handle role loss gracefully: the local DB stays; live receiving stops (there is no background workaround, by design).

## 5. Edge cases handled or documented
- **Dual-SIM**: subscription id is read from the SMS intent (`"subscription"`) and the provider column `sub_id`, stored per message; replies use `SmsManager.getSmsManagerForSubscriptionId`. SIM labels need READ_PHONE_STATE, intentionally not requested.
- **Alphanumeric sender IDs** (`AX-HDFCBK`): normalized by `Senders.core` (prefix stripped, uppercased); can't be replied to (Reply hidden). They are **not authenticated**: anyone can spoof an ID, so allowlisting is a convenience, not a security control.
- **Short codes** (≤6 digits) and **phone numbers** (compared on last 10 digits so `+1 415…` equals `415…`).
- **Multipart SMS** are joined before classification. **Duplicate delivery** (broadcast + provider import) is de-duplicated by sender+body within 2 minutes.
- **Android 13+ notifications**: permission checked before posting; channels for messages and OTP; OTP text hidden on the lock screen and from shade previews; clipboard copy is flagged sensitive (Android 13+) and cleared after 30 s.
- **Backups**: `allowBackup=false` and extraction rules exclude DB and settings, so messages never reach cloud/device-transfer backups.
- **Hostile regex**: user regexes are validated on save and evaluated under a character-read budget, so a catastrophic pattern can't freeze the receiver.
- **Not handled yet**: MMS/group messages, RCS, work-profile/multi-user nuances, direct-boot (messages before first unlock), per-SIM notification channels.

## 6. AI manager: why "no outgoing communication" is credible (Play build)
- The app has **no INTERNET permission**, so no component (including any model) can make network calls; this is OS-enforced.
- `AiClassifier` can only return `Suggestion(category, confidence, reason)`; it has no handle to send, delete or forward.
- Learned corrections are local (`corrections` table) and wipeable in Settings.
- The Play flavor can still run an **on-device** model (LiteRT-LM, model file you import): offline, no INTERNET. API providers exist only in `full`.
- SMS content must not be shared with third parties from a Play build, so remote AI must never be enabled there. The two flavors exist to keep that line mechanical, not a promise.
- If you later add Gemini Nano / AICore: keep it behind the same interface, confirm it runs fully on-device, and re-check that no dependency adds INTERNET via manifest merge (`./gradlew :app:processPlayReleaseManifest` and inspect the merged manifest).

## 7. Pre-release verification
- Inspect the **merged** manifest: no `INTERNET`, no unexpected permissions from libraries.
- Test: role granted, role denied, role revoked in Settings, Android 13+ notification denied, dual-SIM device, alphanumeric + short code + number senders, 3-part concatenated SMS.
- Confirm the Data safety form matches reality after every dependency change.

## 8. PIN, backups and sensitive data
- The PIN is a salted PBKDF2-HMAC-SHA256 hash in app-private DataStore with throttled retries (30 s doubling to 30 min after 5 misses, persisted). There is no recovery; forgetting it means clearing app data.
- Locked lists/people are masked in the inbox, search results and notifications. Optional FLAG_SECURE hides the app in recents and blocks screenshots.
- The remote-AI API key is encrypted with an Android Keystore AES-GCM key. Backups (cloud and device transfer) are disabled.
- Locks protect against someone holding your unlocked phone; they are not encryption of the message database. Full-database encryption (for example SQLCipher) is a separate, larger change.
