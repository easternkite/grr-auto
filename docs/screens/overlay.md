# 오버레이 tab

A WYSIWYG-ish editor for the text the board burns onto the Android Auto video. Code:
`HomeScreen.kt` → `Overlay`; screenshot [`overlay.png`](../../screenshots/overlay.png). The firmware
side of this (file path, latching, templates, fonts) is
[../architecture/aa-proxy-contract.md](../architecture/aa-proxy-contract.md#get-overlay-and-put-overlay).

## Layout, top to bottom

| Control | Draft key | Notes |
| --- | --- | --- |
| `화면 오버레이` switch | `overlay_enabled` | Turning it on **also turns on `mitm`** — an overlay without MITM has nothing to draw on |
| Sample canvas, aspect 2.05 | — | Navy road illustration; the overlay text is drawn where it will appear |
| `예시 화면 · 드래그해 위치를 선택하세요.` (Caption) | — | The canvas is an input: dragging sets the anchor |
| `WeftSegmentedControl("왼쪽" "가운데" "오른쪽")` | `anchor_horizontal` | Sets the anchor and the 12 px offsets |
| `WeftSegmentedControl("위" "중간" "아래")` | `anchor_vertical` | Same |
| `표시할 문구` field | `text` | Multi-line; supports the firmware's `{{variable}}` templates |
| `속도와 시각 넣기` (Secondary) | `text` | Inserts `{{speed_kmh:0}} km/h   |   {{time}}` |
| `차량이 속도를 제공해야 …` (Caption) | — | Templates render only when the car delivers the value; Hangul needs a font on the board |
| `글자 크기  N` + slider | `text_scale` | 1–6, or 1–64 when the board has a `font_path` |
| `배경 불투명도  N%` + slider | `box_opacity_percent` | 0–100 |
| Colour chips: `흰색` `민트` `노랑` | `text_rgb` | `[255,255,255]`, `[92,255,201]`, `[255,210,50]` |
| `동글의 /dev/shm 파일은 재부팅하면 …` (Caption) | — | The default overlay file is in RAM |

## The canvas

- It draws the **text only**, on a fixed navy background with a road illustration, at the anchor the
  draft holds, with the draft's scale, opacity, and colour. It is not the car's video and it is not a
  live preview: it is a layout check.
- Dragging maps the touch point to a 3 × 3 grid (`x*3/width`, `y*3/height`) and writes
  `anchor_horizontal`, `anchor_vertical`, `offset_x_px = 12`, `offset_y_px = 12`. There is no free
  positioning: the firmware anchors to an edge and applies an offset, so the editor exposes exactly
  that.
- The two segmented controls are the same anchor written from the other side; whichever the user
  touches last wins because both write the same keys.
- The sample text substitutes `{{speed_kmh:0}}` → `82` and `{{time}}` → `14:32` for display only. The
  draft keeps the template, so the board renders live values.
- Text is capped at 3 lines in the sample (`maxLines = 3`); the firmware's own `max_display_lines`
  decides what the video shows.

## Interaction rules

- **Overlay implies MITM.** Enabling `overlay_enabled` also sets `mitm = true` in the same edit
  (`Toggle`'s callback). Validation refuses the reverse pairing with
  `오버레이를 쓰려면 화면 탭에서 MITM을 켜세요.` if the user turns MITM off while the overlay is on.
- **Every edit is a dirty edit.** `text`, anchors, scale, opacity and colour go through `paint()`, so
  they dirty the draft without appearing in `edits`; `save` sends the overlay separately with
  `PUT /overlay` when it differs from the loaded one **or** when `overlay_enabled` was toggled
  (a toggle-only save must still PUT, or the session-latched flag never moves).
- **Size depends on the font.** Without a `font_path` the board draws a built-in bitmap font and the
  slider stops at 6; with a `.ttf` it reaches 64. The editor reads the loaded `font_path` to decide,
  so changing the font on the board changes the slider's range on the next reload.
- **Copy is data, not code.** The text field is a plain string; `{{…}}` is expanded by the firmware.
  No template syntax is validated in the app beyond the 8192-byte limit.

## Reboot and persistence

The default overlay path is `/dev/shm/overlay.json`, which is RAM: after `동글 재부팅` the file is
gone and the overlay disappears until it is written again. The app cannot move the path (it is a
board-side config), so the caption tells the user. The tab therefore has two distinct "applies":

- enabling/disabling the overlay is latched per Android Auto session — reconnect the phone;
- the overlay body itself is read on every poll — no reconnect needed, but a reboot forgets it.

## What this tab never does

- No font upload, no image overlay, no per-display overlays (`?display=` is not exposed).
- No colour picker beyond the three chips: a free colour would be a `text_rgb` array with values the
  firmware accepts but the app cannot preview honestly.
- No "apply now" for the `/dev/shm` caveat: the write itself is the apply, and a reboot is the user's
  decision on the 기기 tab.
