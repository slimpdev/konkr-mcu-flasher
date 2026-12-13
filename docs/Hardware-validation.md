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

The vendor xsu on this build joined command arguments, discarded standard input and could hide command failures. The probe and screen observer use fixed scripts from the installed APK and require explicit return markers. The disabled transfer path still relies on standard input. Its command and data delivery need separate implementation and review before any live trial.

## Controller evidence

The physical run recorded 2,566 motion samples. X/Y and Z/RZ reached -1 and +1, then returned within 0.000016 of zero. LT and RT each covered 0 to 1 and returned to zero. Both hat axes reached both endpoints and returned to zero. A/B/X/Y, LB/RB, L3/R3 and all D-pad directions registered. RT peaked at 0 during the separate right-stick sweep. One quiet sweep cannot rule out intermittent faults.

Confirmation started disabled, became available after the required inputs and was disabled again after resetting readings. The report was exported privately. No one confirmed a transfer or reset calibration. Displayed and exported values are raw. Thresholds used to score travel and release do not alter samples.

## Screen-off rehearsal

Start **Screen-off dry run** only with an idle controller and no other updater. Follow the prompt, leave the controls released and wake Android after at least ten seconds. Unlock normally and reopen the app if needed. The observer records power states in a private ticket. It never loads an image, opens the UART, changes system settings or starts the update worker.

The first observer survived termination of the app and the UI recovered its ticket. Android reported Dozing. The original Asleep-only observer timed out. The revised observer reports Dozing separately after six consecutive screen-off samples and wake. A later physical run reached WAIT_SLEEP, WAIT_WAKE and DOZE_OBSERVED across app termination. The two Android power settings were unchanged. The result was persisted while the keyguard covered the app. The actual worker still requires Asleep. A screen rehearsal cannot establish bootloader readiness or prove that a transfer will survive process death.

## Remaining gates

1. Review vendor command delivery and repeat diagnostic checks without firmware or transport access. Validate a genuine stock v8 archive and independently verify the backup.
2. Establish independent evidence distinguishing physical KR02 B from AB and validate vendor recovery availability. Cached version numbers and filenames cannot provide that evidence. Confirm how the vendor updater releases the UART. Do not automatically force-stop OS services.
3. Before any write-capable trial, use a separately reviewed receive-only build for a supervised no-write rehearsal. Verify screen-off timing, a reliable ready cue, keyguard and wake behavior, boot marker and authorization window. Prove that the detached process survives Activity recreation and app termination. Confirm zero transmitted bytes without authorization, including after timeout. Plan recovery with the maintainer before any bootloader entry.
4. Exercise lost status, stale tickets, worker death, power loss before authorization, full storage, reboot tracking, completion after a manual controller check, restored power values and persistent reminders on the physical device. A disconnected UI must only reattach to the current session.
5. Only after these gates pass, replace the unverified checks with measured evidence and review both targets. Obtain separate explicit permission before each physical operation. Avoid rewriting an already working Alpha 6 solely to demonstrate the UI.
6. Require physical acceptance and separate publication approval before tagging. Keep firmware, private evidence and signing keys outside Git and CI artifacts.
