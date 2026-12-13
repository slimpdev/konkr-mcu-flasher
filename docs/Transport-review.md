# Transport review and proposed receive-only rehearsal

Reference baseline ff27356, Pocket FIT Elite on Android 16, 01.00_20260409_private_user. All observations refer to one unit. No vendor broadcast was sent. No vendor service was stopped. No physical UART open, bootloader entry, MCU transfer or calibration reset was part of this review.

## 1. Vendor root and staging

The vendor xsu joined arguments and discarded stdin. Long arguments also failed or lost output. The APK caps the bootstrap at 1,200 characters and checks both process status and an exact final status line bound to a new random nonce. A missing, duplicated, stale, truncated or nonzero frame fails. A failed response after an operation leaves the outcome unknown. It never schedules a second authorization.

The bootstrap creates a fresh root-only call directory and verifies the extracted bridge against bytes read from the installed APK. The [bridge](../assets/bridge.sh) checks SHA-256, owner, mode and link count of the task, selected ELF and copied input. A user-0 private file is accepted only from the app UID at mode 0600. The untrusted source is never executed. The trusted copy is checked after copying. No image travels in an argument or in the APK. Temporary files are cleaned on normal exit. A killed process may leave a private orphan, which must never be reused. A hostile root or a compromised installed APK is outside this trust model.

On the handheld, Check compatibility transferred two independent random 58,568-byte fixtures and verified the Alpha 6 and stock helpers. The Alpha 6 probe still rejected empty input before UART open. No call or staging files remained at inspection. Real images, long live status transcripts and power changes were not exercised through xsu.

## 2. B and AB are package choices

The on-device AYASettings classes.dex shows the following chain. Offsets are DEX instruction offsets in the named methods.

* SoftwareOTAModel.Q at 0086 through 00b0 compares a numeric version with HandlerUpdateInfoFragment.K3 and consults IAyaDeviceHardware.i0. The class initializer selects a threshold of 5 or 0. The version check coroutine references aya_firmware_local_version.conf.
* SoftwareOTAFragment.l3 at 0046 through 007f derives a Boolean from the version and device flags and puts isBaseElseB into the arguments. HandlerUpdateInfoFragment.q1 at 0074 through 0095 reads it, can force it false and chooses Q0 or m.
* KR02 inherits AR14. Its inherited Q0 and m delegate through IAyaDeviceConfig.DefaultImpls.p and q. The default URL builders c/k select dfu_update_ab.txt and d/l select dfu_update_b.txt. These describe vendor distribution policy. A version 8 input is outside both positive below-threshold ranges.
* The inspected device properties, device tree names, SPI attributes, controller configuration, installed serial libraries and historical packages yielded no independently authenticated physical revision. A B image and a larger AB package alone cannot establish mutually exclusive physical boards.

Keep the gate closed. Request a manufacturer mapping from a physical PCB marking or immutable, documented board ID to the supported image and recovery package. Verify on independently identified B and AB units, including a negative test. If the vendor instead confirms these are different update regions, review the memory map before changing compatibility rules. A user checkbox cannot replace this evidence.

## 3. Port lifecycle

In AYASettings, HandlerUpdateInfoFragment.B4 at 00b8 calls HandlerUpdateInfoFragmentKt.b. The conditional broadcast AYA_CONTROLLER_UPDATE_RIGHT_NOW targets GameWindow. onDismiss calls the matching finish path. In AYAWindow, LauncherApp.onCreate registers the update actions. PowerScreenReceiver.onReceive at 0144 through 0169 cancels and clears a reader job. FINISH or SUCCESS reaches AyaSerialPort.a at 0193. Cancellation alone does not establish descriptor closure. SCREEN_OFF has a separate SerialPort.close call at 0064.

In the 0.13.0 desktop scripts, both community_flash.py variants force-stopped the configured apps and checked ownership on either side of the manual screen-off wait. The detached worker checked process presence and lsof again. The historical Alpha 6 result ends with 1,010 acknowledgments, quit, startup and exit 0. It provides no concurrent Android sleep-state proof.

On this device the same GameWindow PID held ttyHS1 while awake, remained alive with no matching lsof entry over six consecutive OFF samples and owned the port again after wake. An earlier run was already awake at the second sample. No process restart was necessary to reacquire the port. Behavior after a forced stop remains untested. Do not rely on a polling snapshot for exclusivity. TIOCEXCL also cannot evict existing descriptors or prevent privileged opens.

## 4. Screen state

PowerManager reported mDozeAfterScreenOff=true. SystemUI DozeService was active with isDozing=true while the display reported mScreenState=OFF and wakefulness was Dozing. The desktop tool asked for five seconds of screen-off time. Its arm step checked Awake and stay-on. The evidence supports a screen-off interval as the desktop prerequisite. Whether the MCU recognizes the transition during Dozing remains unknown. The locked Android worker continues to require Asleep. No power protection was disabled.

## Independent review of both write targets

The two original ELFs and patch are unchanged. Each target has its own image digest. Before launch, the worker verifies the copied script, helper, image, ownership, permissions and fresh session directory. A saved power snapshot precedes changes. Pre-engine failure handlers attempt restoration and retain the unresolved ticket. Abrupt termination, a lost bootstrap response, full storage or an uncertain launch can prevent cleanup. Never infer restored settings from an exit code.

Status checks compare PID birth time, and authorization requires a fresh one-use directory, matching ticket, live worker, power, boot marker and WAIT_ARM. The engine independently bounds the authorization wait to 45 seconds. A late authorization response alone cannot establish a write. No automatic retry or reboot occurs. Completion still requires strict ordered transcript validation, a released port, confirmed restart and manual controller check. Errors after the engine might have started require supervised recovery. Unplugging or retrying is unsafe. Neither path is cleared for physical use.

## Proposed supervised rehearsal and recovery

**Suspended.** The later [exclusive wake test](Ownership.md) disrupted GameWindow. Do not proceed with the sequence below until the ownership conflict has been resolved and independently reviewed.

1. Obtain vendor recovery instructions for this exact board, ensure an independent control path, keep verified backups and stable external power. Agree on a stop condition and obtain separate owner approval before any bootloader entry.
2. First demonstrate that ownership remains unambiguous through wake. Check existing descriptors before and after the exclusive claim, including privileged reopen races. Abort on any competing owner or uncertain configuration. The current build has no launch route and an unconditional receive interlock.
3. Only in a later reviewed diagnostic build, use the isolated [receiver](../native/receive.c) with a fresh private ticket and a regular-file log. It opens read-only, rejects unsafe terminal settings, checks TIOCEXCL, limits capture to 35 seconds and 64 KiB, records hex input and handles split markers. The detached wrapper persists state. The UI understands pending, observed and inconclusive results. Device integration remains untested.
4. Verify zero writes independently with an external passive trace if available. The zero counter describes helper-issued UART writes only. A PTY peer and emulated syscall checks provide independent test evidence. Neither measures electrical traffic on the console.
5. On timeout, normal startup instead of the expected marker, lost status or conflicting ownership, stop. Keep power connected. Do not retry, reboot, calibrate, authorize a transfer or assume stock rollback is safe. Use only the agreed manufacturer recovery procedure. Confirm normal controller enumeration and full input travel before closing the session.
