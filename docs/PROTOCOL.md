# Public protocol: `ISpeechService` (AIDL, apiVersion 3)

This document describes the contract between the Ovoz ⇄ Matn service and any client app (Kabutar is one such client).
It is derived from `app/src/main/aidl/uz/oqkabutar/speech/*.aidl`, `service/LiveStream.kt` and
`live/LiveEventJson.kt`. The AIDL files are the source of truth; a client may use the AIDL generator or hand-write the
Binder transactions, so the wire format below is frozen.

## Binding
- Service component: `uz.oqkabutar.speech/.service.SpeechService`, intent action `uz.oqkabutar.speech.action.TRANSCRIBE`.
- Binder interface descriptors: `uz.oqkabutar.speech.ISpeechService` and `uz.oqkabutar.speech.ISpeechCallback`
  (these never change).
- Access is guarded by the permission `uz.oqkabutar.speech.permission.TRANSCRIBE` (`protectionLevel="signature"`) and
  a caller check in code. A caller that is not allowed gets a `SecurityException`. See "Caller trust" below.

## Methods (transaction code = `FIRST_CALL_TRANSACTION + index`)
| # | Method | Since | Notes |
|---|---|---|---|
| 0 | `int apiVersion()` | v1 | returns the interface version (currently 3) |
| 1 | `String transcribe(in Uri audio, String language)` | v1 | file transcription, synchronous, returns JSON |
| 2 | `String startStream(in ParcelFileDescriptor pcm, String options, IBinder callback)` | v2 | live session |
| 3 | `void stopStream(String session)` | v2 | finish: pending words are committed, then `final` |
| 4 | `void cancelStream(String session)` | v2 | stop without result: `final` arrives, no `commit` |
| 5 | `void setStreamOptions(String session, String options)` | v3 | change language/script mid-session |

`ISpeechCallback`: `oneway void onEvent(String json)` (index 0, `FLAG_ONEWAY`; parcel = interface token + one String).

### apiVersion history
- v1: `apiVersion`, `transcribe`.
- v2: live session (`startStream`, `stopStream`, `cancelStream`, `ISpeechCallback`).
- v3: `setStreamOptions` and the `mode` event.

### Compatibility rule
Method order never changes. **New methods are appended at the END only** and `apiVersion` is incremented. Existing
JSON fields are never renamed or removed; clients must ignore unknown fields and unknown event types.

## `transcribe(audio, language)`
- `audio`: a `content://` URI; the caller grants read access (`grantUriPermission`). `language`: `uz|ru|en|auto`.
- Maximum 5 minutes of audio.
- Success: `{"ok":true,"text":"...","engine":"stub|tinyasr","audio_ms":1234,"decode_ms":12,"recognize_ms":5,"total_ms":20,"peak_db":-12.5}`
- Failure: `{"ok":false,"error":"<code>"}` with codes `bad_uri`, `unreadable`, `no_audio_track`, `too_long`,
  `decode_failed`, `engine_not_ready`, `engine_failed`, `busy`.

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

## Known limits
- Verify on device: `stopStream`/`cancelStream` waking a blocked pipe read. If a client keeps the write end open, the
  pipe is closed by the service from another thread, which may not interrupt a blocked read on all devices; the
  session might then stay active and further `startStream` calls return `busy` until the client closes its end or
  the process dies. Clients should close the write end after `stopStream`/`cancelStream`.

## Caller trust (certificate allowlist)
TODO (coordinator): section to be written when the certificate-allowlist design is applied. Until then the service
accepts callers signed with the same key as this app (signature-level permission + in-code check).
