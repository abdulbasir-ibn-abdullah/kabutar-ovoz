# Public protocol: `ISpeechService` (AIDL, apiVersion 5)

This document describes the contract between the Ovoz ⇄ Matn service and any client app (Kabutar is one such client).
It is derived from `app/src/main/aidl/uz/oqkabutar/speech/*.aidl`, `service/LiveStream.kt`,
`live/LiveEventJson.kt` and `service/SpeechDesk.kt`. The AIDL files are the source of truth; a client may use the AIDL generator or hand-write the
Binder transactions, so the wire format below is frozen.

## Binding
- Service component: `uz.oqkabutar.speech/.service.SpeechService`, intent action `uz.oqkabutar.speech.action.TRANSCRIBE`.
- Binder interface descriptors: `uz.oqkabutar.speech.ISpeechService` and `uz.oqkabutar.speech.ISpeechCallback`
  (these never change).
- The service is exported and has no manifest permission. Access is guarded by a caller check in code on EVERY
  transaction (including `apiVersion`): a caller that is not trusted gets `SecurityException("caller_not_allowed")`.
  See "Trust list v1" below.

## Methods (transaction code = `FIRST_CALL_TRANSACTION + index`)
| # | Method | Since | Notes |
|---|---|---|---|
| 0 | `int apiVersion()` | v1 | returns the interface version (currently 5) |
| 1 | `String transcribe(in Uri audio, String language)` | v1 | file transcription, synchronous, returns JSON |
| 2 | `String startStream(in ParcelFileDescriptor pcm, String options, IBinder callback)` | v2 | live session |
| 3 | `void stopStream(String session)` | v2 | finish: pending words are committed, then `final` |
| 4 | `void cancelStream(String session)` | v2 | stop without result: `final` arrives, no `commit` |
| 5 | `void setStreamOptions(String session, String options)` | v3 | change language/script mid-session |
| 6 | `String startSpeech(String text, String options, IBinder callback)` | v5 | read text aloud, see "Reading aloud" |
| 7 | `void stopSpeech(String session)` | v5 | silence at once; `stopped` arrives |

`ISpeechCallback`: `oneway void onEvent(String json)` (index 0, `FLAG_ONEWAY`; parcel = interface token + one String).

### apiVersion history
- v1: `apiVersion`, `transcribe`.
- v2: live session (`startStream`, `stopStream`, `cancelStream`, `ISpeechCallback`).
- v3: `setStreamOptions` and the `mode` event.
- v4: certificate-allowlist caller trust on every transaction, session-owner check (`stopStream`/`cancelStream`/
  `setStreamOptions` only from the uid that started the session), `transcribe` URI provider must belong to the caller.
  No method or JSON change.
- v5: `startSpeech`, `stopSpeech` (Uzbek text-to-speech). Everything older is unchanged.

### Compatibility rule
Method order never changes. **New methods are appended at the END only** and `apiVersion` is incremented. Existing
JSON fields are never renamed or removed; clients must ignore unknown fields and unknown event types.

## `transcribe(audio, language)`
- `audio`: a `content://` URI; the caller grants read access (`grantUriPermission`). `language`: `uz|ru|en|auto`.
- Maximum 5 minutes of audio.
- Success: `{"ok":true,"text":"...","engine":"stub|tinyasr","audio_ms":1234,"decode_ms":12,"recognize_ms":5,"total_ms":20,"peak_db":-12.5}`
- Failure: `{"ok":false,"error":"<code>"}` with codes `bad_uri`, `unreadable`, `no_audio_track`, `too_long`,
  `decode_failed`, `engine_not_ready`, `engine_failed`, `busy`.
- `engine_not_ready` also means that no recognition model is installed (up to 0.2.0 this case returned `ok:true` with a
  test sentence starting with `[STUB]` and `"engine":"stub"`; clients should treat that as an error). `startStream`
  answers `no_model` in the same case. `"engine":"stub"` now only comes from debug builds without the native engine.

## Live session: `startStream`
- Audio: the caller writes **16 kHz, mono, PCM16 little-endian** into the write end of a pipe and passes the read end
  as `pcm`. Closing the write end (EOF) finishes the session exactly like `stopStream`.
- **Single session rule:** only one live session exists at a time; a second `startStream` while one is active returns
  `{"ok":false,"error":"busy"}`. The service ends the session when the caller process dies.
- Limits: a session is stopped with an `error` event of `too_long` after 15 minutes of audio, or `too_slow` when
  recognition falls about 16 s behind real time. For `too_long`/`too_slow` the `error` event comes first, then any
  pending words are still committed (`commit`), then `final`. For `engine_failed` there is no `commit`.
- `stopStream` closes the service side of the pipe only after about 3 s unless the client closes its write end sooner:
  **close the write end for an immediate finish**, otherwise expect up to 3 s before the pending words and `final`.
- `options` (JSON, every key optional; unknown keys ignored):
  - `lang`: `uz|ru|en`, the starting language (default `uz`);
  - `auto`: boolean, default `true`; `false` = the language was chosen manually, per-pause language detection off;
  - `script`: Uzbek orthography `latn|latn2027|cyrl|mixed` (default: the app's own setting);
  - `langs`, `context`: reserved (also mentioned in the AIDL comments); accepted and currently ignored by the service.
- Reply: `{"ok":true,"session":"<id>","lang":"uz","auto":true}`; `lang` is the language actually started, which can
  differ from the requested `lang` when that language pack is not installed (with `auto:false` a `pack_missing` event
  is sent for the requested language; with `auto:true` no such event is sent) or `{"ok":false,"error":"<code>"}` with codes
  `bad_args`, `busy`, `no_model`, `engine_not_ready`.
  `busy` also means the app's own screen or its voice keyboard is recording (one live recognition at a time).

### Events (`ISpeechCallback.onEvent`, one JSON object each)
- `{"t":"partial","seg":3,"lang":"ru","text":"..."}`: not final; REPLACES the previous partial.
- `{"t":"commit","seg":3,"lang":"ru","text":"..."}`: final text; takes the partial's place.
- `{"t":"lang","seg":3,"lang":"ru"}`: the segment language changed.
- `{"t":"pack_missing","lang":"ru"}`: that language was detected or manually requested (`auto:false`) but its model is not installed. When a start language is silently replaced under `auto:true`, no event is sent; check the reply `lang`.
- `{"t":"mode","auto":true,"lang":"uz"}`: (v3) the real state after `setStreamOptions`.
- `{"t":"error","error":"engine_failed|too_long|too_slow"}`: the session stopped; `final` follows.
- `{"t":"final"}`: the session is over; nothing else arrives.

`setStreamOptions` options: `{"lang":"auto|uz|ru|en","script":"latn|latn2027|cyrl|mixed"}` (both optional). Words
spoken so far are committed first; later audio uses the new choice. If the manually chosen language has no model,
`pack_missing` is sent. A `mode` event normally follows, but it is NOT guaranteed: it is not sent when the session id
is unknown, the options JSON is invalid, or the session is already ending/cancelled (then `final` arrives). Clients
must not block waiting for `mode`.

## Reading aloud: `startSpeech` / `stopSpeech` (v5)
Reads one text with the Uzbek voice through the phone's media volume. The audio is made and played by this app; the
client gets only state events. Call it only when `apiVersion() >= 5`: an older service does not know transaction 6.

Parcels (request, after the interface token `uz.oqkabutar.speech.ISpeechService`; neither call is oneway):
- transaction 6: `writeString(text)`, `writeString(options)`, `writeStrongBinder(callback)`; reply: exception header
  (`readException`), `readString()` = the JSON reply;
- transaction 7: `writeString(session)`; reply: exception header only.

Arguments:
- `text`: plain text, at most **10000 UTF-16 units** (`String.length`), otherwise `too_long`; nothing is cut silently.
  Latin, 2027 Latin or Cyrillic Uzbek; emoji and other scripts are skipped. The text is never logged or stored.
- `options`: JSON or null, unknown keys ignored. `focus`: `service` (default) = this app requests transient audio focus;
  `client` = the caller already holds audio focus and calls `stopSpeech` when it loses it. Android 15+ refuses focus to
  an app that is neither the top app nor running a foreground service, which may include this bound service (then the
  reply is `audio_busy`), so **a client on screen should request focus itself and pass `{"focus":"client"}`**.
- `callback`: an `ISpeechCallback` binder, required.

Reply: `{"ok":true,"session":"<id>"}` or `{"ok":false,"error":"<code>"}`. After `ok:false` no events arrive. Codes:
| Code | Meaning |
|---|---|
| `bad_args` | no text or no callback |
| `too_long` | more than 10000 UTF-16 units |
| `tts_unavailable` | this build has no speech engine |
| `no_voice` | the voice is not installed; offer the voice screen (below) |
| `nothing_to_read` | no letters or digits the voice can read |
| `busy` | another client app, or this app's own screen, is reading |
| `recording` | a live recognition is running (client session, app screen or voice keyboard) |
| `audio_busy` | audio focus was refused (for example during a call) |

Events, one JSON object each. `started` comes at most once; then exactly one of the other three, and it is the last:
- `{"t":"started","session":"<id>"}`: the first sound is ready. Loading the voice can take a moment before this.
- `{"t":"done","session":"<id>"}`: everything was heard.
- `{"t":"stopped","session":"<id>","reason":"<reason>"}`: silenced before the end. Reasons: `client` (`stopSpeech`),
  `replaced` (a newer `startSpeech` of the same client), `audio_focus` (call, other player), `headphones` (unplugged or
  disconnected), `recording` (a recognition started), `app` (this app's own screen started reading or the voice was
  deleted), `service` (the client unbound).
- `{"t":"error","session":"<id>","error":"<code>"}`: `voice_damaged` (the file was damaged and has been deleted, treat
  like `no_voice`), `audio_output`, `engine_failed`. Treat unknown codes like `engine_failed`.

Events are sent on another thread and may arrive before `startSpeech` returns. Use one callback object per call, or
match `session`. There is no `final` event here.

Rules:
- One reading at a time. The same uid replaces its own; no need to call `stopSpeech` first.
- `stopSpeech` from another uid throws `caller_not_allowed`; an unknown or finished session is ignored.
- Reading stops when the caller process dies or the last client unbinds: stay bound while it reads.
- Recording wins: `startStream` stops a reading. A client that records by itself must call `stopSpeech` first.
- The service cannot tell what kind of chat a text comes from. Clients must not send text of secret chats.

**Voice screen.** If the voice is missing, start the activity `Intent("uz.oqkabutar.speech.action.VOICE")` with
`setPackage("uz.oqkabutar.speech")`. It opens the text-to-speech screen, which downloads the voice (about 58 MB) and then
any missing Uzbek recognition files by itself, with progress and cancel; if the user deleted the voice or cancelled
the download earlier, the download dialog opens instead. Until the voice is ready `startSpeech` answers `no_voice`. For a missing recognition
model (`no_model`) open the app's launcher activity: it downloads the Uzbek files the same way. No extras are read and no result is returned: call `startSpeech` again later. The screen is exported and
needs no trust. Versions before v5 do not have it (`ActivityNotFoundException`).

## Known limits
- Reading aloud over AIDL has not been tried on a phone, including audio focus requested by the bound service on Android 15+.
- A session with no audio bytes for about 10 s is cancelled by the service; keep writing PCM (silence included) while
  the session is open. A session that has not ended about 5 s after `stopStream`/`cancelStream` (or after that cancel)
  is finished by the service itself: the engine is released and `{"t":"final"}` is sent, even if the blocked pipe read
  never wakes. Clients should still close the write end after `stopStream`/`cancelStream`. Not verified on a device.
- Any app can bind (no permission), which keeps the process alive. `onUnbind` only fires when every client has
  unbound, so a live session of the trusted client may not be cancelled by its unbind while an untrusted app stays
  bound; it still ends on caller death (`linkToDeath`) and pipe EOF. Resource use only; untrusted callers reach
  nothing heavy (accepted, no code change).

## Trust list v1
Per transaction the service reads the calling uid and `getPackagesForUid(uid)`. The call is allowed only if the uid is
the service's own, or EVERY package of the uid is listed below and its CURRENT signing certificate (SHA-256 of the
signer certificate, API 28+: only the current signer, multiple signers denied, no signing-lineage history; API 24-27:
exactly one signature) is one of the listed values for that package. Otherwise the call throws
`SecurityException("caller_not_allowed")` (stable string, part of the protocol). Digests are compared as uppercase hex
without colons.

| Package | SHA-256 | Role | Added | Min app version |
|---|---|---|---|---|
| `uz.oqkabutar.kabutar` | `4F402135F85E14142ABAD41C4D4526D1BA7BBB53F35C18015FB2CBCF60E97795` | Kabutar upload/site key | v1 | apiVersion 4 |
| `uz.oqkabutar.kabutar` | `11C8069749FC8B6B9E5BE5662DB2E772B9DBDD77AB1128C61E69D8E65E368523` | Kabutar Play App Signing key, original (what Play installs today) | v2 | apiVersion 4 |
| `uz.oqkabutar.kabutar` | `AFBCAFCD221D35B8779EBF240AA8CC7924AB5C5C0079AA9DE9EF7D5658D0A6BE` | Kabutar Play App Signing key, upgraded classic | v1 | apiVersion 4 |
| `uz.oqkabutar.kabutar` | `60B4C839D2D64F9134F7388743B43DCD7F73BF97056F3E891A68B6877103C242` | Kabutar Play App Signing key, upgraded post-quantum | v2 | apiVersion 4 |
| `uz.oqkabutar.kabutar.pentest` | `4F402135F85E14142ABAD41C4D4526D1BA7BBB53F35C18015FB2CBCF60E97795` | Kabutar test build (signed with the upload key) | v1 | apiVersion 4 |

Rules:
- The list is a constant in code (`TrustedCallers.RELEASE`); there is no remote or server-updatable list. A release
  test parses this table and fails if it differs from the code constant. A change needs a new table version.
- Debug builds may add callers with `-PspeechDevCallers=pkg:SHA256,...` (debug source set only); the release build
  never contains development certificates.
- Key rotation: ship the new certificate in the other app first, wait for adoption, then rotate; never remove an old
  certificate while devices that still report it are supported.
- `transcribe(uri)`: the URI must be `content://` and its authority must resolve to a provider owned by one of the
  caller's packages (otherwise `bad_uri`). Live sessions are bound to the uid that started them; another uid calling
  `stopStream`/`cancelStream`/`setStreamOptions` gets `caller_not_allowed`.
- Clients should treat `caller_not_allowed` as "update Ovoz ⇄ Matn / unofficial build" and fall back silently.
