# Installation guide and compatibility matrix

| Check | Requirement | Current status |
|---|---|---|
| Product | Pocket FIT Elite, device PocketFITElite | Exact match required |
| Platform | SM8750P, sun, arm64-v8a | Checked before the vendor probe |
| Android build | 01.00_20260409_private_user | Other builds blocked |
| Controller | Working 4001:0428 joystick on the reference platform | Input test required separately from image verification |
| Root | Vendor xsu, uid 0, u:r:xsud:s0 | Verified from the APK on one Elite |
| UART | Expected GameWindow owner before pause, free before open, exclusive during transfer | A baseline pass does not establish exclusive access |
| Power | USB or AC, at least 60%, confirmed awake before authorization | USB and charge detected. Guard tested with mocks |
| Recovery | Separate verified original stock v8 backup | Stock restore tested on one working unit. Interrupted-write recovery is not guaranteed |
| Prior session | Resolved ticket, no concurrent updater | Required |
| Mobile bootloader sequence | Confirmed display off and free UART, then boot marker | Tested on one Elite |

KR02 AB, non-Elite Pocket FIT, other AYANEO devices and unknown variants are excluded. A cached version, input ID, image hash or platform alone cannot establish MCU identity. The app never reports the installed firmware based on these values.

## Local installation

1. Obtain the APK and SHA256SUMS from the same **MCU Android** test run. Compare the SHA-256 before installation. Test keys differ between independent builds. Back up stock and diagnostics before changing builds. Never uninstall or clear data with an unresolved session.
2. Open the APK from Files. If Android asks, allow installation for this file source and revoke that allowance afterwards. The app uses a separate package, dev.slimp.konkrmcu. No PC or ADB is required to use it.
3. Start with **Test controller**. Then run **Check compatibility**. Record only the listed failures. If xsu is unavailable, stop there. Do not modify the OS or install a root framework.

## Obtaining the original

Request the original **Pocket FIT Elite KR02 B controller firmware version 8** from AYANEO support or use your own authorized backup of its update package. Ask for the exact B payload and recovery instructions. A current updater may offer a different version. The factory Android image and the cached version number are not reliable sources. No verified public v8 download or dependable on-device cache was found.

Use **Import original firmware** to select the original file (usually dfu_update_b_kr02.bin) or a small unencrypted ZIP containing the exact unmodified file. For a larger package extract the vendor payload locally first. ZIP inspection stops at 512 entries or 32 MiB of input or expanded data. No archive paths are written to disk. Renaming a different file cannot make it valid.

The accepted image has 58,568 bytes and SHA-256 `fd48a4b0852e3f888874cf1acce4ca2cfd7225ad3b40581e144d69a6a9f1e3cd`. The app stores it privately and verifies the derived image before allowing export. Use **Back up original stock v8** to preserve your copy outside app storage. Never post either image publicly.

## Community alpha only

1. Keep a separate copy of the exact stock v8 file. Select **Back up original stock v8** and choose a private location. The community app reads back the export and verifies a protected copy outside the app. A previously completed stock trial can supply this protected copy. Keep a separate PC backup as well.
2. Connect external power, charge to at least 60% and make media audio audible. Complete **Test controller** and **Check compatibility**. Check any unresolved item before continuing. Use only a working controller with a known recovery path.
3. Choose **Install community firmware** for Alpha 6 or **Restore original firmware** for stock v8. Review the guide in the warning. Tap it to enlarge. **Decline** returns without preparing anything.
4. **Prepare** starts a single attempt. Wait for the screen-off prompt. Turn off the display and wait for the double beep. If it does not sound, stop. Do not try the shortcut.
5. After the beep, hold Navigation above the left stick for two seconds. Press Power once, keep holding Navigation for three more seconds and release it. Do not repeat the sequence.
6. Only after bootloader detection, review **Authorize physical write** and confirm the named target within 45 seconds. Keep the screen on and USB connected. Do not press Power during transfer.
7. Only after **Transfer confirmed**, restart Android once and reopen Flasher. If prompted, open AYASettings and return without starting an update. Complete [the controller test](Calibration.md). For any other result, follow [Recovery](Recovery.md).
