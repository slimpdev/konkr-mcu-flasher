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

## Release decision

The desktop updater waits at least five seconds with the screen off. Its successful transcript shows 1,010 acknowledgments followed by quit and startup. The earlier capture ending at a boot marker contains no proof of a safe return without transmission. Starting Android services does not take the MCU out of its bootloader. A known non-writing exit is required before a supervised receive-only rehearsal. The Android worker still requires Asleep and display OFF. Dozing alone never authorizes entry.

The session logic distinguishes the verified vendor preflight baseline from the free UART required during a transfer. For a future completed transfer, a root-owned release record must be captured before reboot, with the expected authorization and successful exit. Only a verified subsequent boot and vendor baseline may replace a currently free port in status reconstruction. A complete ordered transcript and manual controller confirmation remain necessary. Old or incomplete tickets without the release record stay unresolved. Tests replay the historical desktop transcript with simulated ownership and reboot states. No mobile transfer has occurred.

Both write paths stay disabled. Future acceptance requires a proven recovery procedure, a successful supervised receive-only rehearsal and separate owner authorization for each write. Verify the backed-up stock v8 first, then Alpha 6, including ordered acknowledgments, startup, power restoration, input and calibration on Android and Armada OS. Release signing and publication remain pending.

## PR 1 readiness review · 2026-12-15

**NO-GO for bootloader entry and both writes.** The private PC rollback package matches the original files. It requires a working controller in a known state and a separate authorized write. It cannot establish a safe exit from a receive-only session. Obtain a device-specific recovery procedure with evidence of a return to normal input without sending an image. A missing marker, a timeout and a lost connection must each have a defined response. Never send an early quit based on a successful post-transfer log.

1. Before entry, verify the exact Elite build, controller, backup, hashes, power and absence of an unresolved ticket. The only expected initial UART owner is GameWindow. Pause both vendor packages, check for respawn and verify a free port before opening. The existing authorization check tests paused processes. Before enabling writes, independently verify sole ownership by the intended helper at authorization.
2. Keep the Asleep and display-off requirements. The earlier Dozing samples established a quiet port only. A future supervised receive-only rehearsal requires an unambiguous ready signal while the screen is off, a confirmed recovery path and explicit approval. Check zero TX, marker, wake, recovery and restored input. No live GameWindow exclusive wake test.
3. Treat interrupted preparation, missing release evidence, failed restoration and a partial transcript as unresolved. Keep the ticket, external power and logs. A normal service restart cannot resolve an uncertain MCU state. Do not retry automatically. A pre-engine failure attempts to restore services and power. A killed worker cannot guarantee cleanup.
4. Only after a successful rehearsal and separate approval for each target, validate stock v8 followed by Alpha 6. Require both confirmations, all 1,010 ordered ACKs, quit, normal startup, clean exit and recorded release before reboot. Verify both vendor services, saved power values and manual controller input before closing. Retest Android and Armada OS before publication.
