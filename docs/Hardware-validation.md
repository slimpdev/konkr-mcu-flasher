# Hardware acceptance and release gates

Both the app and root worker block physical updates. No UI switch or donation can override these gates.

## Reference check on 2026-12-13

One Pocket FIT Elite running Android 16, build 01.00_20260409_private_user, was used with an existing working controller. The maintainer reported Alpha 6 already installed. No bootloader entry, UART open by the probe, MCU write, calibration reset or Android partition change was part of this check.

| Check | Observation | Remaining limit |
|---|---|---|
| Device | PocketFITElite, SM8750P, sun, arm64-v8a | No claim for other models or builds |
| Controller | Android joystick 4001:0428 detected | Model, version, input ID and file names cannot resolve KR02 B versus AB |
| Vendor root | The installed app obtained UID 0, GID 0 and u:r:xsud:s0 through /product/bin/xsu | The ordinary app process remains sandboxed |
| Staging | Root-owned mode 0700 directory and diagnostic journal verified | No transfer staged |
| ARM64 | The Alpha 6 helper rejected empty input before UART open | No hardware transport exercised |
| UART | /dev/ttyHS1 character device present with root read/write permissions. The owner PID matched com.ayaneo.gamewindow | Busy. Exclusive access and port settings untested |
| Power | USB connected and 64% at one check | Failure handling and settings restoration tested with mocks |
| Stock v8 | Raw image and a local ZIP fixture accepted through the Android picker. A different archive with a 58,592-byte B image was rejected | No authenticated official v8 archive available |
| Backup | Private original retained across app restart and update. Both 58,568-byte exports matched their private references byte for byte | No MCU readback |
| Recovery | No recovery attempted | A vendor procedure for this physical board remains necessary |

The [transport review](Transport-review.md) details the verified staging bridge, vendor selection logic and observed port lifecycle. Actual transfers remain locked.

## Controller evidence

The physical run recorded 2,566 motion samples. X/Y and Z/RZ reached -1 and +1, then returned within 0.000016 of zero. LT and RT each covered 0 to 1 and returned to zero. Both hat axes reached both endpoints and returned to zero. A/B/X/Y, LB/RB, L3/R3 and all D-pad directions registered. RT peaked at 0 during the separate right-stick sweep. One quiet sweep cannot rule out intermittent faults.

Confirmation started disabled, became available after the required inputs and was disabled again after resetting readings. The report was exported privately. No one confirmed a transfer or reset calibration. Displayed and exported values are raw. Thresholds used to score travel and release do not alter samples.

## Screen-off rehearsal

Start **Screen-off dry run** only with an idle controller and no other updater. Follow the prompt, leave the controls released and wake Android after at least ten seconds. Unlock normally and reopen the app if needed. The observer records power states in a private ticket. It never loads an image, opens the UART, changes system settings or starts the update worker.

The first observer survived termination of the app and the UI recovered its ticket. Android reported Dozing. The original Asleep-only observer timed out. The revised observer reports Dozing separately after six consecutive screen-off samples and wake. A later physical run reached WAIT_SLEEP, WAIT_WAKE and DOZE_OBSERVED across app termination. The two Android power settings were unchanged. The result was persisted while the keyguard covered the app. The actual worker still requires Asleep. A screen rehearsal cannot establish bootloader readiness or prove that a transfer will survive process death.

## Diagnostic cutoff · 2026-12-14

One Pocket FIT Elite on Android 16, build 01.00_20260409_private_user, USB power at 99%. The owner confirmed normal input after restoration. This was an isolated service test with the script extracted from the installed APK and verified against the local SHA-256. A maintainer launched the detached script through vendor xsu. The UI cannot invoke this test.

| Point | Observation |
|---|---|
| Baseline | AYASettings 1.1.109 and GameWindow 1.5.103 running on user 0. Only GameWindow held ttyHS1. |
| Pause | The desktop 0.13.0 order was used. Stop AYASettings, then GameWindow. No package was disabled. No vendor broadcast was sent. |
| Display off | Six samples at least one second apart showed OFF, Dozing, both processes absent and no UART descriptor by path or character device 239,1. |
| Ordinary wake | Both processes still absent and no owner sampled before restoration. No Navigation press, UART open, exclusive hold, receive helper or firmware transfer. |
| Restore | Started NotificationService and the settings launcher. Both package flags and PIDs, the window key, AIDL and notification service records and sole GameWindow ownership were checked. The ticket closed. A later wake confirmed the input device and baseline again. |
| UI | Both original 1920 × 1080 guides opened full screen on the console. No reset was performed. |

The initial check produced early pipe-close warnings from display and power dumps after grep found the requested line. The final script drains both streams and checks producer failure. Mock tests cover a truncated display report, partial stop, respawn, competing ownership and unresolved recovery. The physical pause was not repeated. Samples cannot exclude a restart between observations or prove exclusive access during a transfer.

## Receive-only rehearsal · 2026-12-15

A separate private build of the same application packaged only the receive helper. On one Pocket FIT Elite the detached observer reported RX_SLEEP, RX_READY, RX_RESTORE and RX_MARKER. The 38,326-byte capture contained one bootloader marker at its end. The UART was opened read-only, the driver TX counter was unchanged, exclusivity was released and the vendor service baseline returned. The owner reported normal operation after turning the display off and back on. Capture stopped at the boot marker. No later startup marker was recorded. The result cannot distinguish a screen effect from a timeout or establish recovery after interrupted writes.

## Controlled stock v8 trial

The standard and CI packages still block both targets. A private stock-only build uses the SHA-256 of the completed receive log, a matching closed root ticket and an independent verified stock file. Preparation consumes one attempt. Reinstalling the app cannot reset that root record. The trial is supervised and has no automatic retry.

The trial follows the rehearsed physical display OFF check for at least five seconds with power and UART owner checks. Android must report Asleep or Dozing. The receive capture did not establish which state occurred. Dozing by itself is insufficient. A double beep requires a fresh ready transcript and the intended engine as sole sampled port owner. Before accepting a second manual confirmation, the app verifies the bootloader marker, original session, awake power guard and paused services. The worker verifies the UART owner by PID, parent and executable identity. Sampling cannot eliminate every race.

An unresolved session remains blocked. Never automatically retry or reboot. Require 1,010 ordered ACKs, quit, normal startup, clean exit and a root release record before a supervised manual restart. After restart the expected GameWindow baseline is permitted. Verify input and restoration of both power settings and services before closing the session.

## Public release gate

The first physical stock restore from the app is pending. A separate owner decision is required for Alpha 6. Complete both supervised trials and validate Android and Armada OS before publishing a release-signed APK. Keep private images, receipts, logs, test builds and signing keys outside public assets.
