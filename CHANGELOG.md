# Changelog

## v0.1.1-alpha

- Both firmware targets report why bootloader detection stopped, how many bytes arrived and how long the check ran. The app only suggests a screen cycle after verified pre-write cleanup.
- Recover the active session after app data loss. Export stock and session logs before using **Reset application data**. Unresolved writes block reset.
- **Close failed session** restores AYANEO services and power settings after a verified failure before writing. Interrupted writes and uncertain results stay locked with their logs.
- The manual controller test is optional before flashing and required after a confirmed transfer. Controller detection and both manual confirmations remain mandatory.
- A disabled **Install community firmware** button now explains what needs attention.
- **IMPORTANT: Physically press the Power button. Do not wake the screen using the fingerprint sensor.**

## v0.1.0-alpha · 2026-12-17

- Made charging optional for both firmware targets and the screen-off dry run. The 60% minimum still applies. The worker now verifies a timed CPU wake lock and the effective Android screen timeout.
- Reuse successful device checks during import, run missing checks automatically and verify a protected stock backup. Preparation still requires a fresh check.
- Added an optional **Support developer** link to the Device panel and About.
- Combined Alpha 6 installation and original v8 restoration in one signed community release. CI artifacts remain diagnostic.
- Corrected target selection on restart, added a guided AYASettings restart and handled interrupted completion and verified cancellation before engine launch.
- Added the expandable firmware-mode diagram to both preparation dialogs and bold mint instructions to the session and input test.

- Verified bootloader detection in a receive-only session on one Elite. Added a private stock restore trial with a single-use ticket, readiness tone and explicit manual authorization. Standard builds retain the write interlock.

- Separate expected vendor UART baseline from transfer exclusivity; require recorded release and confirmed reboot for restored ownership. Physical interlocks unchanged.

- Retired both physical wake probe launchers after GameWindow failures on the reference Elite. Reject conflicting recovery reports.
- Single diagnostic APK with full-screen button guides and independent hardware and KR02 B payload checks.
- Added a guarded service pause and restoration path. The detached service-only trial passed on one Elite. Safe bootloader exit remains unresolved.
- Verified file-based xsu bridge, one-use authorization and worker identity checks for both targets.
- Isolated ARM64 receiver with hardware launch disabled, PTY tests and emulated syscall checks.
- Adaptive dark home screen, structured compatibility results, consistent dialogs, a custom launcher icon and English text across system locales.
- Live stick and trigger indicators, separate right-stick sweep evidence and a confirmation gate that checks connection, full input coverage and session state.
- Read-only APK diagnostics on the reference Elite and a detached screen-only rehearsal that distinguishes Android Dozing from Asleep.
- Standalone MIT project with independent MCU firmware v8.1 Alpha 6 and app versions.
- English-only test APK with separate Android package, compatibility diagnostics and optional browser support link disabled by default.
- Private original storage, bounded raw or ZIP import, exact two-byte patch and verified exports.
- Separate ARM64 targets, detached worker, two authorization stages, power checks, persistent ticket and strict transcript validation. Hardware writes remain locked.
- Controller diagnostics with raw MotionRange readings, RT peak, button checks, calibration guidance and local export.
- Dedicated test workflow with APK signing, content audit, ARM64 emulation, Linux PTY tests and Android emulator checks.
