# Projection snapshots

How the 화면 tab turns the board's Android Auto video into one still image on the phone, and why it
looks the way it does. Screen layout: [screens/projection.md](screens/projection.md). Firmware side:
[aa-proxy-contract.md](architecture/aa-proxy-contract.md#get-sdr-uicurrent).

## The path

```
MediaSink (board)                            WeftNetworkClient.preview(previous)          ProjectionPreview
  │ cached IDR burst + codec config            │                                             │
  │                                            ├─ GET /sdr-ui/current                       │
  │  displays[] ──► pick DISPLAY_TYPE_MAIN ──► │   service_id (0..255) = media channel       │
  │                                            ├─ GET /sdr-ui/preview/<channel>             │
  │                                            │   If-None-Match: previous.tag (same channel)│
  │  decode burst → PNG ≤960 px ──────────────►│ 200 PNG + ETag + X-Frame-Age-Secs           │
  │  (blocking pool, may take seconds)         │ 304 → reuse previous frame (no decode here) │
  │                                            │ 404 → FramePending(reason, channel, body)   │
  │                                            └─ ProjectedFrame(png, tag, age, channel) ──►│
  │                                                                                          ├─ decodeProjection(png)
  │                                                                                          │  BitmapFactory, PNG, ≤1920 px
  │                                                                                          └─ Image(bitmap) in the panel
```

## Three facts that shape the whole design

1. **The board serves a snapshot, not a stream.** `sdr-ui/preview` decodes the *cached IDR burst* — the
   last keyframe and the contiguous units after it — and scales it to fit 960 px. It is a still frame
   that can be seconds old. Nothing in the app may present it as live.
2. **A preview request can be expensive.** The firmware decodes on a blocking thread pool precisely
   because a decode can stall the proxy. Polling this endpoint as if it were cheap would hurt the car's
   video, so the app fetches on demand, or every 5 seconds with an explicit switch, and never in the
   background.
3. **The channel is a service ID, not a display index.** `display_id` and TCP port offsets are
   plausible-looking numbers that are not the media channel. Only `displays[].service_id` on the
   `DISPLAY_TYPE_MAIN` entry identifies the stream, and only in `0..255`.

## Frame identity

`ProjectedFrame(png, tag, age, channel)` is the unit of caching:

| Field | From | Used for |
| --- | --- | --- |
| `png` | the 200 body, ≤ 4 MiB, `Content-Type: image/png` | decoding |
| `tag` | the `ETag` response header | the next request's `If-None-Match` |
| `age` | `X-Frame-Age-Secs`, clamped to ≥ 0 | the "N초 전" caption, and the base for live ticking |
| `channel` | the `service_id` this request was built for | deciding whether a cached frame may be reused |

The channel in the frame is what makes a 304 safe: the app sends `If-None-Match` **only when the
channel it is asking for equals the cached frame's channel**. If the main display's service ID changed
(a reconnect, a different phone), the conditional header is dropped so the board cannot answer 304 for
a burst that belongs to the old channel.

## ETag / 304

The firmware's ETag is `"<channel>-<first_pts>-<unit_count>"` in hex — a fingerprint of the burst, not
of the HTTP resource. The flow on a repeat request:

```
previous frame exists and previous.channel == channel
   → GET /sdr-ui/preview/<channel>  with  If-None-Match: previous.tag
        304  → return previous (the same object; no read, no decode, no re-render)
        200  → new tag, new PNG, new age, decode
```

`ProtocolTest.projectionSelectsMainServiceAndReusesUnchangedCapture` pins this: after the first frame,
the second call asserts `assertSame(frame, client.preview(frame))` — the client must not rebuild an
equal frame, because the composable compares identity (`next !== frame`) before decoding.

A 304 does **not** mean "nothing to show"; it means "the same still frame as before". The age keeps
growing, which is exactly what the caption is for: an unchanging image on a paused car screen shows
"N초 전" climbing instead of pretending to be fresh.

## Age

```
frame.age (seconds at fetch)  +  elapsed since the frame was received, ticked every second
                                 while the window has focus
```

`LaunchedEffect(frame, focused)` starts a 1-second ticker when a frame arrives and stops when the
window loses focus. A background app does not accumulate UI work, and returning to the app resumes
from the same base age rather than inventing a new one. The caption is
`마지막 캡처 · N초 전 · W × H`; with no age from the board it says `시각 미상`.

## Refresh

| Mode | Trigger | Loop |
| --- | --- | --- |
| Manual | `화면 불러오기` (increments `request`) | one request, then stop |
| Auto | `자동 새로고침` switch | request → `delay(5000)` → request … while `isActive` |

Both go through one `LaunchedEffect(ready, auto, request, focused, s.busy)` and both stop when any of
these is false: `ready`, the window focused, not demo, not busy. That is the app's whole polling
policy — in automatic mode at most one request per 5 seconds, in manual mode exactly one request per
tap, and never while the app is in the background or another action is in flight. Turning the auto
switch on resets `request` to 0 so the switch itself does not double-fetch.

`loading` disables the button and shows `화면을 불러오는 중…` in the panel; the panel keeps the last
frame visible while a new one loads, so a refresh does not flash empty.

## Decoding and limits

`decodeProjection` (androidMain `PreviewBitmap.kt`):

- `BitmapFactory.Options(inJustDecodeBounds = true)` first; `require(outMimeType == "image/png" &&
  outWidth in 1..1920 && outHeight in 1..1920)`, then decode.
- The client already refuses a non-PNG content type and a body over 4 MiB (read with a `limit + 1`
  bound), so the decoder is the second line of defence against a misbehaving board.
- Decoding runs on `Dispatchers.Default` (`withContext`), never on the composition thread.
- The panel's aspect ratio is `2.05` before the first frame and the image's own ratio afterwards,
  clamped to `0.8..3` so a wildly shaped frame cannot blow up the layout.

## Failure states

| Cause | Panel / caption |
| --- | --- |
| 404 from `/sdr-ui/current` | `아직 Android Auto 화면 정보가 없습니다. AA 연결을 끊고 다시 연결한 뒤 불러오세요.` |
| no main display in `/sdr-ui/current` | `메인 화면 채널을 찾지 못했습니다…` |
| 404 no media sink on `preview` | `미디어 수신 채널이 없습니다 (채널 N). 미디어 공유와 MITM을 켜서 저장한 뒤, AA 연결을 끊고 다시 연결하세요…` |
| 404 no codec config / no IDR / wrong channel | Reason-specific text with the channel (`코덱 설정이 아직 없습니다…`, `키프레임(IDR)이 아직 없습니다…`, `동글이 다른 채널로 응답했습니다…`) |
| any other exception (timeout, no Wi-Fi) | `화면을 불러오지 못했습니다. 동글 Wi-Fi를 확인하세요.` (non-2xx shows the HTTP status) |
| media sharing off | `미디어 공유 꺼짐` |
| media/MITM/overlay saved, AA not yet reconnected | `AA 연결을 끊고 다시 연결하세요` + `AA 다시 연결했어요` button; fetching is gated |
| media share / MITM edited, not yet saved | `설정을 저장하세요` |
| nothing fetched yet | `Android Auto 연결 후 화면을 불러오세요` |

Errors are shown inside the panel area as a `Label` in `colors.error`, and the last successful frame
stays visible above them — a failed refresh never replaces a good frame with a blank box.

## Security and privacy of the snapshot

The snapshot path exists only when `media_dump_base_port` is set and `mitm = true`. Enabling it opens
**unauthenticated TCP listeners** on the board's subnet, for video and audio; anyone on that Wi-Fi can
consume them. The app:

- warns in the save confirmation before enabling it,
- keeps the switch in the 화면 tab rather than hiding it,
- states that turning it off requires saving **and rebooting** the board, because closing the preview
  stops app polling only — the listeners live on the board,
- never exports the PNG. The image is composition state, not a file; there is no screenshot button, no
  share sheet, and nothing written to storage. A captured car screen can show a route, a contact, or a
  message, so "no local export" is a feature, not an omission.

## Changing this

- A new refresh interval, a different max dimension, or a second display are contract changes: record
  them here and in [aa-proxy-contract.md](architecture/aa-proxy-contract.md), and keep the 304 path
  channel-aware.
- Do not add a cache keyed by time or by URL alone. The ETag is the board's statement that the burst
  is unchanged; a client-side timer that assumes "same URL means same image" would show a frame from
  another channel.
- Do not poll without the focus and `ready` guards. The endpoint costs the board a decode, and the
  board is busy proxying the car's video.
