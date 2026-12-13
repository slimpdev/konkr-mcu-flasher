# UART ownership and recovery protocol

## Vendor mechanism

These observations apply to the inspected AYASettings 1.1.109 and GameWindow 1.5.103 builds. No control broadcast was sent.

| Event | Producer and conditions | Observed receiver code |
|---|---|---|
| AYA_CONTROLLER_UPDATE_RIGHT_NOW | HandlerUpdateInfoFragment.B4 at 00B8 calls HandlerUpdateInfoFragmentKt.b. The conditional sender explicitly targets com.ayaneo.gamewindow | PowerScreenReceiver.onReceive at 0144–0169 cancels and clears the reader coroutine. This path alone does not demonstrate a closed descriptor |
| AYA_CONTROLLER_UPDATE_FINISH | HandlerUpdateInfoFragment.onDismiss calls HandlerUpdateInfoFragmentKt.a under the same product restrictions | Shares the restart path at 0182–0193, calling AyaSerialPort.a, which starts reading |
| AYA_CONTROLLER_UPDATE_SUCCESS | Registered and handled by GameWindow. No corresponding sender was established in the inspected AYASettings code | Same restart branch as FINISH. Do not synthesize success |
| SCREEN_OFF | Normal system event | Separate close path reaches SerialPort.close at 0064 |

Both sender predicates check AyaDevicesUtilKt.u() or flags v/w, corresponding to product codes 30002, 14 and 16. The Pocket FIT Elite mapping returns 30002. Both calls use setPackage and the one-argument sendBroadcast. GameWindow LauncherApp.onCreate sets v7 to 4 at 01AF and passes it to registerReceiver at 01EF. The installed SDK defines 4 as RECEIVER_NOT_EXPORTED. The runtime registration contains all three actions. Both vendor packages share system UID 1000. The community app has a separate UID. No additional named permission was found on this registration. A package target does not make this a third-party interface. Do not impersonate a vendor sender.

**Separate vendor diagnostic scenario.** Only with vendor support and separate consent, observe a sanctioned maintenance session. Establish a baseline of owner descriptors, reader state and controller input. Compare reader cancellation with actual FD closure and check return on a normal dismissal. Do not initiate an update for this test. Never inject SUCCESS. Abort if a non-writing maintenance path is unavailable.

## Physical ownership trial — failed, retired

**Do not wake the reference Elite while holding the UART exclusively.** The one supervised test on revision 67c00fb caused a disruption to GameWindow. Both launchers have been retired. The former command-line option cannot start another trial. The native binaries remain available for synthetic tests. The diagnostics APK cannot launch them.

The test used Android 16 build 01.00_20260409_private_user, USB power and a full battery. GameWindow closed its descriptor on screen-off. Two pre-open samples found no visible owner. The hold-only process opened ttyHS1 once with O_RDONLY, O_NOCTTY, O_NONBLOCK and O_CLOEXEC. No terminal settings were changed. TCGETS returned the following flags in hexadecimal.

| Input | Output | Control | Local |
|---|---|---|---|
| 00000000 | 00000004 | 00001CB2 | 00000A30 |

Echo and software flow control were off. The process verified TIOCEXCL and later verified its release. Two post-wake samples showed only the diagnostic descriptor. The driver TX counter was unchanged and the helper issued no UART writes or reads. No independent electrical capture was made. Samples do not exclude brief competing descriptors.

| Event | Observed outcome |
|---|---|
| First wake | GameWindow logged a failed open. Its original process then terminated with SIGABRT and a Scudo invalid chunk state. This sequence alone cannot establish the cause of the native failure. |
| First restart | The serial open failed again. LauncherApp failed with IOException from the SerialPort constructor. |
| Release and recovery | The supervisor returned GAMEWINDOW_UNCONFIRMED, exit 19. A new process subsequently held ttyHS1. The original process did not survive. No successful ownership report was issued. |
| Controller retest | Android re-enumerated the controller. 1,376 motion samples covered both sticks from -1 to +1, both triggers from 0 to 1 and back, the D-pad and all required buttons including stick clicks. Start and Select were also observed. Peak RT was 0 during the separate right-stick sweep. |

The serial log gave a negative descriptor without an errno. Do not report a measured EBUSY or assume a privileged reopen is impossible. No second open was attempted by the operator. There was no vendor control broadcast, forced service stop, bootloader entry, calibration reset or firmware write.

The earlier trial concluded that a new design must demonstrate a supported, cooperative way to keep the vendor reader suspended across wake and to restore it without a crash. A new PID, delayed reopen or successful manual controller test cannot turn this trial into a pass. Until this is resolved, do not perform an on-device receiver rehearsal.

## Follow-up

The [supervised service test](Hardware-validation.md) stopped both packages temporarily with no open descriptor held by the test. The retired exclusive wake procedure must never be repeated. Diagnostic users should leave service management to Android.

## Future receive-only rehearsal

Obtain separate consent, documented recovery and prior ownership evidence first. The current build keeps bootloader launch locked. A future supervised observer must check owner samples throughout the entire hold, compare the driver TX counter and an independent trace, bound RX to 35 seconds and 64 KiB, preserve a private log and distinguish the expected marker from normal startup. Any lost sample, unexpected TX, unknown recovery or competing owner invalidates the run. A saved report is informational and cannot authorize a transfer.

## Recovery

On a hold-only anomaly, release and close the diagnostic descriptor, keep external power connected, inspect the owner list and allow normal wake. If the controller is known to be running normally but the service has not reacquired the port, use a normal screen cycle without controller shortcuts and recheck. Do not repeat the UART probe. If state is uncertain, stop, preserve evidence and use manufacturer support. Never force-stop services or attempt an automatic write, rollback, calibration reset or reboot. After a future bootloader trial use only a separately confirmed board-specific vendor recovery procedure. No such procedure is certified by this project.
