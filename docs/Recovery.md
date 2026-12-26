# Recovery guide

**If transfer status is uncertain, leave any connected charger in place. Do not press Power, retry, reboot, recalibrate, clear app data or launch another updater.** Keep the session intact. A failed controller can leave the handheld without usable game controls.

| What you see | Next step |
|---|---|
| Blocked before preparation | Review compatibility and the original hash. Do not force a different variant. |
| App closed during a managed operation | Reopen it to inspect the same ticket. Never start a second worker. |
| Waiting for authorization | Only a separate confirmation after the expected boot marker can arm the worker. Declining sends no command. Timeout leaves the controller state uncertain. |
| Bootloader not confirmed (code 10) | The engine did not accept a boot marker. This can happen before the wait expires. If closure is offered, restore the session first. Read the reported cause, byte count and elapsed time. After confirmed pre-write closure and service restoration, if the controls are unresponsive, turn the screen off for 10 seconds and turn it on without Navigation. Check for normal input. A lock screen is not required for entry on the reference Elite. |
| Close failed session | Available only with evidence that no write started. Tap to restore power settings and AYANEO services. If restoration fails, the session stays locked. Check normal controller operation and run compatibility checks before any new attempt. |
| Writing or unknown state | Leave the console and any attached cables alone. Preserve local logs. Seek help from the maintainer and AYANEO before changing anything. |
| Transfer confirmed | This means 1010 ordered block acknowledgments, quit, startup, clean exit and UART release. It cannot verify Flash contents. Follow the approved restart procedure only after those checks. |
| Controller check required | Use the [calibration guide](Calibration.md). Confirm only after the controller works. Previous power settings are restored on confirmed completion. |

## Original firmware

Vendor recovery previously worked on a single unit. Recovery cannot be guaranteed. Ask AYANEO for the appropriate procedure for the exact physical board and state. A stock restore is a separate operation for a working controller with a known state, using the original verified image, the stock-only engine and both confirmations. Diagnostic builds keep both operations locked. No automatic rollback, reset, retry or reboot occurs. Android partition backups are not MCU backups.

## After a restart

If GameWindow has the UART and AYASettings is missing, choose **Open AYASettings** and return to Flasher. Do not launch an update. A complete journal, a release record and a reboot are required before the controller check. If Flasher reports that preparation stopped before engine launch, check the controller and compatibility again. Any ambiguous write remains locked.

## Button identification only

[View the firmware-mode diagram](../assets/firmware-mode.png). Navigation is above the left stick. The diagnostic build never issues a ready signal. Do not follow the entry steps.

## Exiting a receive-only test

Only after a confirmed receive-only test with zero transmitted bytes, select **Finish entry test** and wait for restoration. If controls remain unresponsive, turn the screen off for 10 seconds, then press Power once without holding Navigation. Check both sticks and buttons. Never use this procedure during a write or when the result is unknown.

## After app data loss

Open the signed community build. It checks the protected active ticket against the original operation and target. A recovered session cannot authorize a new write. A completed transfer still requires the restart and controller check. A missing or ambiguous record is not evidence that a write never started.

## Reset application data

Save the original stock v8 file and session logs outside the app first. A protected stock backup can be exported even if the private app copy was lost. This is a saved file, not a readback from the MCU.

Reset closes a verified pre-write failure, restores its original power settings and checks AYANEO services. It refuses to erase an unresolved transfer. It does not replay settings from historical sessions. Confirming **Erase data** removes protected backups, archived sessions and application data, then closes Flasher. It does not change controller firmware.
