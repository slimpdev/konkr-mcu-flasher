# Why moving the right stick could look like a trigger press

On one Pocket FIT Elite, moving the right stick occasionally produced a short analog right-trigger press with neither trigger touched. A game could fire an action even though the next poll looked normal. This investigation followed the value from the controller's SPI replies to the Linux input events consumed by Android.

**What we know.** In eight Alpha 5 incidents, the unexpected RT value was already in the SPI reply. A two-byte change to the controller's SPI completion routine was followed by a clean 120-second capture on Alpha 6. The controller's internal busy flag was never measured on the board. The precise physical cause remains open.

## 1. Capture both sides of the symptom

For each run the operator moved the right stick through its range without touching LT, RT or the stick clicks. We recorded Linux SPI transfer events and raw input events together. We paired each transfer start with its stop, used the completed receive buffer and grouped 11 exchanges into a poll. A missing pair, trace overflow or `SYN_DROPPED` would undermine the comparison. Neither the Alpha 5 nor the Alpha 6 run showed any of those gaps.

The controller returns the answer to a request on the following exchange. Here are the relevant slots in the observed sequence. Words are normalized from the trace buffer's byte order.

| Current outgoing word | Reply in this slot | How we used it |
|---|---|---|
| `8087` | Right-stick X | Compare against the next slot |
| `8088` | Right-stick Y | Check for a repeated X value |
| `8080` | RT in the high byte, LT in the low byte | Expect `0000` with both triggers released |
| `8081 8082 0000` | `4159 414E 454F` | Check the AYANEO signature |

We looked for a matching nonzero `ABS_GAS` within 2 ms of the end of the `0000` exchange. Requiring simultaneous changes on both trigger axes misses cases where the low byte stays zero. All eight matches arrived within 126–244 microseconds. The analog RT pulses lasted 3.775–7.987 ms.

## 2. Two incidents in the Alpha 5 logs

These are selected, reformatted fields from the SPI anomaly report and the matching input events. Times are relative. Device identifiers, paths, unrelated input and raw recordings are omitted.

```text
Cycle 6521   elapsed 40.587867 s
             right X   right Y   RT/LT
previous       484E      8000     0000
observed       48FE      48FE     8000    signature 4159 414E 454F
next           47F7      8000     0000
evdev          +244 us   ABS_GAS=128
release                  ABS_GAS=0 after 3989 us
```

X repeated in the Y slot. The value in the trigger slot matched the surrounding Y samples. Its upper byte, `0x80`, is exactly 128. The signature still passed, so checking the signature alone would not have caught the error.

```text
Cycle 6852   elapsed 42.171856 s
             right X   right Y   RT/LT
previous       26E5      2B9F     0000
observed       2A52      2A52     312B    signature 4159 414E 454F
next           2F4A      3B80     0000
evdev          +126 us   ABS_BRAKE=43  ABS_GAS=49
release                  both axes returned to zero after 7987 us
```

Here `0x31` and `0x2B` decode to 49 and 43. Both appeared in the input stream. Of 21 isolated nonzero trigger words, 13 had damaged signatures and none of those 13 matched an RT rise. The other eight did. Filtering short RT pulses in Android could also hide legitimate input and would leave the underlying reply unchanged.

## 3. Test the timing hypothesis

Raising SPI interrupt priority in Alpha 5 left the symptom reproducible. We then modeled a delay at the end of an SPI word. If the next request arrives while the previous completion path is polling the busy flag, cleanup can consume an incoming word before the normal handler processes it. The model reproduced the repeated axis and shifted trigger word. A late interrupt could produce a similar result.

Alpha 6 starts from the original **KR02 B v8** application. It does not stack earlier experiments. The [patch definition](../patches/kr02-b-v8.1-alpha6.json) and [implementation](../src/dev/slimp/konkrmcu/FirmwarePatch.java) constrain the input and output by SHA-256.

| Property | Stock v8 | v8.1 Alpha 6 |
|---|---|---|
| Application size | 58,568 bytes | 58,568 bytes |
| Bytes at file offset `0x8828` | `48 43` | `20 20` |
| Thumb instruction at `0x08014828` | `muls r0, r1, r0` | `movs r0, #32` |
| SHA-256 | `fd48a4b0852e3f888874cf1acce4ca2cfd7225ad3b40581e144d69a6a9f1e3cd` | `23b688c47f481ba1128fb61a805c63d131a9853380eaef96dc46b8e81dad0ff3` |

The new value caps the number of busy checks. It is not a fixed delay. When the flag clears immediately the routine still exits on its first check. The two bytes fall at positions 56 and 57 of zero-based payload block 600. All other payload blocks are unchanged. Calibration tables, mappings, sensitivity and the vendor version field are untouched.

The model still failed with some late interrupts or very short spacing between words. The [SPI busy-flag discussion in ST's errata, section 2.12.5](https://www.st.com/resource/en/errata_sheet/dm00037591.pdf#page=28) provided an analogy. The chip revision and applicability of that erratum to this board have not been established.

## 4. Compare the captures

| One 120-second run per build | Alpha 4 | Alpha 5 | Alpha 6 |
|---|---:|---:|---:|
| Complete polls | 20,226 | 23,163 | 21,173 |
| Polls with changing right-stick samples | 15,964 | 20,700 | 16,261 |
| Damaged AYANEO signatures | 45 | 51 | 0 |
| Shifted EO words | 16 | 27 | 0 |
| Nonzero trigger words | 12 | 21 | 0 |
| Unexpected Android RT events | 7 | 8 | 0 |
| Median spacing between transfer starts, µs | 143 | 142 | 96 |
| Median poll period, µs | 4,025 | 4,011 | 4,008 |

The Alpha 6 recording contained 232,903 completed exchanges, 465,806 SPI events and 40,011 input events. All 21,173 trigger replies were zero. The measured spacing changed, so the patch cannot be isolated as the only reason for the improvement. The no-touch test also cannot verify real trigger travel. A separate [controller test](Calibration.md) covered full travel and release.

## 5. From the PC flasher to Android

- **Image selection.** Comparing vendor packages and interrupt vectors showed that the KR02 B application and AB composite have different layouts. The exact stock B image was absent from the AB sample. We kept independent device checks and restricted imports to the one tested B digest. See the [Flash map](Flash-layout.md).
- **Reliable local execution.** The vendor root utility did not reliably accept scripts on standard input. The app now stages private files, checks ownership and hashes, and requires a verifiable command result. A detached worker keeps the session alive across Activity recreation.
- **UART ownership.** GameWindow normally owns the serial port. A wake experiment while holding the port proved unstable. We adopted the desktop procedure of pausing the vendor apps, checking for a competing owner and verifying restoration. The [ownership notes](Ownership.md) record the rejected approach.
- **Bootloader rehearsal.** Android could report Dozing with the display off. The worker checks the actual display state and port ownership. A receive-only rehearsal captured 38,326 bytes ending in a bootloader marker with no change in the driver transmit counter. Only then did supervised transfer tests begin.
- **Restart handling.** After the Alpha 6 restart the UI could remain in progress and block the controller test. We corrected target selection and how the session parser handles the restored vendor owner. Reopening the app resumes the recorded operation. An ambiguous transfer stays locked.

## 6. Verify the transfers

The original PC run and both Android trial logs were checked independently for every TX/ACK pair. Elapsed time runs from the first transmitted block to the last acknowledgement. It excludes preparation and restart.

| Operator-approved run | Ordered pairs | Elapsed | Startup marker | Exit |
|---|---:|---:|---|---:|
| PC 0.13.0 → Alpha 6 | 1,010 | 34.630 s | Verified | 0 |
| Android → stock v8 | 1,010 | 34.589 s | Verified | 0 |
| Android → Alpha 6 | 1,010 | 34.974 s | Verified | 0 |

Selected lines from the Android Alpha 6 trial follow. The ellipses stand for the countdown and intermediate packets. The actual verifier requires the complete sequence.

```text
ALPHA 6 SHA256 VERIFIED
READY ALPHA 6 UART
WAIT_BOOT_MARKER
BOOT_MARKER VERIFIED
WAIT_ARM
ARM_CONFIRMED
...
FIRST_WRITE_ATTEMPT
TX_BLOCK 0 T_MS 671954
ACK_BLOCK 0 T_MS 674318
...
TX_BLOCK 1009 T_MS 706914
ACK_BLOCK 1009 T_MS 706928
PROGRESS_ACK 1010
SENDING_QUIT
WAIT_STARTUP_MARKER
STARTUP_MARKER VERIFIED
BLOCKS_SENT 1010
ACKS_VERIFIED 1010
QUIT_SENT 1
STARTUP_MARKER 1
ENGINE_CODE 0
EXIT_CODE 0
```

The [engine](../native/engine.c) checks full acknowledgements, then quit and startup. The [worker](../assets/session.sh) records UART release. The [session parser](../src/dev/slimp/konkrmcu/Session.java) checks the selected target, reboot and restoration before closing a session. No Flash readback was available.

After the supervised Android trials the owner tested the controls and reported normal gameplay with Alpha 6 in **Android and Armada OS**. All of these tests used one Elite. The public combined build has not repeated the physical transfers. Battery-only writing and recovery from an arbitrary interrupted write remain unverified.

[Hardware validation](Hardware-validation.md) · [Installation](Installation.md) · [Recovery](Recovery.md) · [Automated tests](Build.md)
