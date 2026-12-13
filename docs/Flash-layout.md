# What B and AB identify

## Evidence and limits

The vendor files support distinct **update payloads**. KR02 B looks like a linked application. AB 05 is a composite 128 KiB image containing startup code and a second executable. It may be a base update for a different layout. Its length does not establish total physical Flash capacity, and it does not contain either tested KR02 B file. The samples do not establish that AB is safe for the Elite or prove that every controller shares a board revision.

Run [flash_layout.py](../tools/flash_layout.py) locally with one or more authorized vendor archives and an optional private stock image. It prints sizes, hashes, candidate vectors, erased-looking gaps, exact inclusion and shared byte windows. It never writes an image.

| Package | Bytes | Initial MSP | Reset vector | In AB 05 |
|---|---:|---|---|---|
| AB 05, KONKR / AR14 / NEW_AR14 | 131072 | 0x20000568 | 0x080001ED | Same digest in all three packages |
| Embedded AB second image | starts at file offset 0x8000 | 0x20005D18 | 0x080081ED | Yes |
| KR02 B stock 8 | 58568 | 0x200058A0 | 0x0800C19D | No |
| KR02 B 9 | 58592 | 0x200058A0 | 0x0800C19D | No |
| AR14 B 31 | 82448 | 0x20006FA8 | 0x0800C19D | No |
| NEW_AR14 B 10 | 81228 | No conventional table at offset zero | Unknown | No |

AB 05 SHA-256 is `293a95ac8a545db1b9872d75964a05a97246a42c6268bc9e99f665c96d924715`. The KR02 B 9 payload digest is `1a43b810b4a5d19ea6e41c14b2b4b1b734b2959a12b200f38868221dc01ee0fe`. Version labels are vendor metadata. They are not device identity. NEW_AR14 B has its length at offset 0x18. Do not assign a Flash base from this header.

The two KR02 B files share 7541 distinct aligned 32-byte windows. Each shares 813 with AB. The metric uses a four-byte stride and excludes windows with fewer than eight distinct bytes. Common routines do not imply binary containment. The matching AB in three archives is one sample reused three times.

## Inferred map of AB 05

Ranges include both endpoints. These are file extents mapped to a candidate Cortex-M base, not erase boundaries.

| Address range | Evidence |
|---|---|
| 0x08000000–0x080001D7 | 118 vector slots including MSP, 80 nonzero Thumb vectors |
| 0x080001D8–0x08003FAF | First startup stub, loader code and data |
| 0x08003FB0–0x08007FFF | Mostly FF, with non-FF islands at offsets 0x5500–0x555F and 0x5F00–0x5F07. Preserve as unknown |
| 0x08008000–0x080081D7 | Second table, same slot count, distinct stack and handlers |
| 0x080081D8–0x080179AF | Second executable and data |
| 0x080179B0–0x0801FFFF | FF tail of this file |

Thumb decoding at 0x08000438 and 0x0800043C constructs 0x08008000. The code checks the first word for an SRAM address, loads the reset vector at 0x08000450, loads MSP at 0x08000454 and branches through the saved vector at 0x08000506. This is stronger evidence than size or string matches. Reset pointers include the Thumb bit.

## Alternative map for KR02 B

Both stock 8 and version 9 start with 98 candidate slots including MSP and 91 nonzero Thumb vectors. The startup stub begins at file offset 0x188 and the reset code at 0x19C. The absolute reset vector minus the Thumb bit and offset yields 0x0800C000. This agrees with the prior stock disassembly and patch address.

| Address range | Interpretation |
|---|---|
| 0x08000000–0x0800BFFF | Outside B. The actual loader, persistent data and any reserved pages are unknown |
| 0x0800C000–0x0800C187 | Application vector table |
| 0x0800C188–0x0801A4C7 | Stock 8 startup, code and data |
| 0x0800C188–0x0801A4DF | Alternative extent for version 9 |
| Beyond the relevant end | Unknown |

The larger AR14 B 31 would extend past the end of the AB file if mapped at the same base. Never infer physical capacity from that file. No Flash readback was performed.

## Selection and proposed compatibility rules

AYASettings 1.1.109 SoftwareOTAModel.Q computes a positive version below K3 with a hardware-feature gate. HandlerUpdateInfoFragment initializes K3 to 5 or 0. SoftwareOTAFragment.l3 compares a nonzero parsed version against K3, applies device exceptions and passes isBaseElseB. HandlerUpdateInfoFragment.q1 may force it false when i0 is false. True selects Q0 and the AB URL family, false selects m and the B family. Version 8 is outside either below-threshold interval. The local version cache is not physical proof.

For a future review, distinguish payload kind from hardware identification. Require an independently confirmed board and application layout, exact stock hash and length, matching vectors and valid Thumb handlers, a known recovery path and explicit authorization. Reject AB, wrapped files, other product packages and unknown versions. Do not treat isBaseElseB or a matching reset vector as permission to write. The production gate is unchanged.
