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

## Ownership-only trial

The dedicated diagnostics APK has a different package ID and contains only the hold and receive helpers, fonts, UI and controller test. It has no root command API or hardware launch button. The host instrument is a separate supervised tool. Neither the APK nor CI can start a physical test automatically.

1. Obtain explicit consent for one attempt. Require the exact reference build, USB or AC power, at least 60% charge, no active transfer and GameWindow as the sole baseline owner. Never press a controller shortcut.
2. Let Android turn off the display normally. Require OFF with Dozing or Asleep and two empty owner samples by path or character device. This is only an observation gate for the hold probe. Keep the write worker unchanged.
3. [The supervisor](../tools/hold.sh) runs the hold-only ELF once. It uses O_RDONLY, O_NOCTTY, O_NONBLOCK and O_CLOEXEC. Check TCGETS and reject unsafe echo, translation or software flow control. Do not set termios, toggle modem lines, consume UART data or send a command. Query and claim TIOCEXCL, verify the claim and sample descriptors before wake. Opening a device can itself affect driver state.
4. Wake normally and sample competing owners. Abort on an extra FD, a missing owner or uncertain inspection. The normal hold expires after six seconds on CLOCK_BOOTTIME. Verify TIOCNXCL, close and check that the original GameWindow process owns the port again. A prior FD survives exclusivity. A privileged process can be exempt. The inspected GameWindow process had zero effective capabilities. No privileged second open is part of the one-shot test.
5. The observer uses lsof independently of the helper. Sampling can miss transient opens. TIOCGICOUNT provides an additional TX check where supported. Unsupported counters stay unknown. Neither a counter nor a self-report proves electrical silence. Use an external passive trace for that claim.
6. Review the saved report in KONKR RX Diagnostics, then perform a fresh full controller test. An attached input device alone is insufficient. Verify both sticks, quiet right-stick sweep, full triggers, D-pad and all required buttons before acknowledging.

## Future receive-only rehearsal

Obtain separate consent, documented recovery and prior ownership evidence first. The current build keeps bootloader launch locked. A future supervised observer must check owner samples throughout the entire hold, compare the driver TX counter and an independent trace, bound RX to 35 seconds and 64 KiB, preserve a private log and distinguish the expected marker from normal startup. Any lost sample, unexpected TX, unknown recovery or competing owner invalidates the run. A saved report is informational and cannot authorize a transfer.

## Recovery

On a hold-only anomaly, release and close the diagnostic descriptor, keep external power connected, inspect the owner list and allow normal wake. If the controller is known to be running normally but the service has not reacquired the port, use a normal screen cycle without controller shortcuts and recheck. Do not repeat the UART probe. If state is uncertain, stop, preserve evidence and use manufacturer support. Never force-stop services or attempt an automatic write, rollback, calibration reset or reboot. After a future bootloader trial use only a separately confirmed board-specific vendor recovery procedure. No such procedure is certified by this project.
