# 로그 tab

The board's recent log, read on demand into memory. Code: `HomeScreen.kt` → the `3 ->` branch;
`Console.run("logs")`; `Wifi.kt` → `logTail`/`readTar`. Contract:
[`GET /download`](../architecture/aa-proxy-contract.md#get-download).

## Layout

```
최근 로그                                 Title
/data/aa-proxy-rs.log                     Caption — the board's configured logfile
[ 최근 100줄 불러오기 ]                     Primary, full width
[ 로그 검색                              ]  TextField, local filter
─────────────────────────────────────────
<the excerpt, Caption, inside a SelectionContainer>
```

Before the first fetch the excerpt area is empty; after a fetch it holds the last 100 lines of the
configured log, minus lines the reader filtered out. `표시할 로그가 없습니다.` appears when nothing
matches the filter or the archive held no matching member.

## Behaviour

| Step | What happens |
| --- | --- |
| Tap `최근 100줄 불러오기` | `run("logs")` → `GET /config` for the `logfile` basename, then `GET /download` |
| Server side | a gzipped tar of `/var/log/aa-proxy-*log`, `/var/log/messages`, and the configured log |
| App side | streams the gzip, walks the tar in memory, keeps the target member (or `*.log`), last 100 lines, at most 64 KiB per member, 64 MiB total |
| Secret filter | drops any line matching `password`, `passphrase`, `token`, `secret`, `authorization` (case-insensitive) |
| Display | the excerpt is selectable (`SelectionContainer`) so a line can be copied into a bug report |
| Search | filters the already-loaded text locally, case-insensitive; it does not re-query the board |

Failure is one line: `로그를 읽지 못했습니다. 연결과 로그 경로를 확인하세요.` A wrong or empty
`logfile` is the common cause, which is why the path is printed above the button.

## Why it is built this way

- **No extraction, no temp files.** The tar is read as a stream; nothing is written to the phone. A
  hostile member name (`../../…`) cannot escape because only the trailing name component is compared
  and no file is created.
- **Bounded before allocation.** A member whose size does not parse as octal, or exceeds 64 MiB,
  throws instead of allocating; the total budget is 64 MiB. `TarTest` covers the truncated case.
- **Last 100 lines, not the whole log.** A log tail is a diagnostic glance, not a download. If the user
  needs the file, the board's web UI at `10.0.0.1` serves it.
- **Filtered, and still private.** The reader drops obvious secret-bearing lines, and that is all it
  is: a log can carry VINs, locations, SSIDs, and device names that no pattern catches. The README,
  and this tab's own copy, treat the content as private even after filtering. The app never uploads,
  never caches to disk, and clears the excerpt on every reload (`receive()`).
- **Selection, not share.** There is no share sheet or clipboard button; copying stays a deliberate
  user gesture on selected text.

## What this tab never does

- No live tail (no `/ws`, no polling).
- No crash report list, even though the firmware has `/crashes`: that is a separate feature with its
  own privacy question.
- No log level control, no log clearing, no download to device storage.
