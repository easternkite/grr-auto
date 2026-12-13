# GRR Auto

Android controller for [aa-proxy-rs v1.3.0](https://github.com/aa-proxy/aa-proxy-rs/tree/v1.3.0)
on the Radxa ZERO 3W. Weft 0.10.0, Compose Multiplatform, Montage and Navigation 3.

## Use

1. While parked, join the board Wi-Fi in Android settings and keep the connection without internet.
2. Open GRR Auto. Tap 동글 찾기 to retry. 연결 없이 체험하기 uses sample data only.
3. Edit the device, projection or overlay tabs. Confirm 설정 저장. A fresh read checks for conflicts.
4. Reconnect Android Auto after projection changes. For network changes use 기기 → 동글 재부팅,
   then rejoin Wi-Fi. If the overlay path is under /dev/shm, apply the overlay after reboot.
5. 로그 reads a recent log excerpt into memory. Treat logs as private even after filtering.

The app talks to http://10.0.0.1 through a Wi-Fi socket on the board subnet. Only use a trusted
board network. Firmware HTTP is unencrypted. No saved Wi-Fi password is displayed. The gauge
is decorative. The map preview simulates speed and time. Real values depend on vehicle sensors.
Only selected settings are editable. No BLE reader, trip storage or firmware flashing is included.

## Documentation

`docs/` keeps the context that outlives the code: the board contract, the `Console` state model, every
screen and its failure states, the snapshot cache, and the release process. Start at
[docs/README.md](docs/README.md). `WEFT.md` records the generated decisions and `DESIGN.md` the visual
contract; a change to a request, a tab, a validation rule, or a workflow updates the matching file in
`docs/` in the same commit.

## Build

With JDK 17, Android SDK 37 and ANDROID_HOME configured, run

    ./gradlew :androidApp:assembleDebug testAndroidHostTest verifyWeftPlugins verifyWeftDependencies verifyWeftAgents

Install androidApp/build/outputs/apk/debug/androidApp-debug.apk. Release signing is external.
Host tests use a loopback fixture. Test Wi-Fi routing, vehicle video latency and firmware writes
on a parked vehicle before relying on the app.

## Projection snapshots (0.2.0)

In 화면 enable 미디어 공유, confirm 설정 저장, reboot the dongle and reconnect Android Auto.
Use 화면 불러오기 or 자동 새로고침. The firmware supplies cached PNG snapshots, so a static
image may be old. The seconds indicator uses X-Frame-Age-Secs plus elapsed time. The app
checks the main display service ID and reuses the image on HTTP 304. It makes no local export.
The screenshot projection-preview.png shows simulated data from a local test server.

Media sharing enables MITM and unauthenticated TCP media listeners on the board, including
audio. Only enable it on a trusted network. Closing the preview stops app polling only.
To close the listeners, switch off 미디어 공유, save, and reboot the board.
