# Fingerprint Scanner Integration

Status: **not connected.** The scanner is a Live10R USB optical fingerprint reader (model given
2026-12-19). No scanner code is written yet. Punches come from file import (Excel or CSV) and manual entry, which are implemented (Phase 3).

## Decided design

The company uses **USB fingerprint scanners** attached to workstations, not standalone network time
clocks. The HRIS reads the finger through the scanner's own SDK, and everything is stored in the HRIS
database (decision recorded 2026-12-16).

```
USB scanner ── vendor SDK ── desktop client (time-clock screen) ── HTTPS ── backend ── PostgreSQL
                              capture + match                                attendance_punches
                                                                             (source BIOMETRIC)
```

1. **Punches use the existing raw log.** A scan becomes a row in `attendance_punches` with source
   `BIOMETRIC`, append-only like every other punch. The DTR already reads every source, so nothing
   downstream changes.
2. **Fingerprint templates.** Storing templates is biometric personal information under the Data Privacy
   Act (sensitive processing). They will be stored only with:
   - the employee's written consent, recorded with the enrollment (who, when, consent document);
   - AES-256-GCM encryption with the same key management as government IDs;
   - templates only, never fingerprint images;
   - deletion of the template when consent is withdrawn or the employee separates, with an audit entry;
   - a template that never leaves the server except to the enrolled time-clock workstation.
3. **Where matching happens** depends on the SDK. Most USB SDKs match on the workstation (1:N against
   downloaded templates) or on the server. The choice is made once the SDK is known.
4. **No invented device APIs.** The code is written against the vendor's documented SDK for the exact
   model, and is not marked working until it has been tested with the physical scanner.

## Information needed

- Confirmation of the manufacturer from the device label. Sellers list the Live10R as a ZKTeco ZK9500,
  which ZKTeco's ZKFinger SDK for Windows supports. This is not confirmed for our unit.
- The SDK files that come with the scanner, or the seller's download link, and the licence terms.
- Whether the SDK has a Java binding. Seller listings disagree: some mention only C#.
- The template formats the SDK supports.
- How many time-clock workstations there will be, and whether they are Windows PCs.

## Until then

- Timekeeping imports punches from an Excel or CSV file laid out like the template (Attendance & DTR → Import punches), or adds them manually
  with a reason.
- The desktop shows "Fingerprint scanner: not set up yet" on the attendance screen, and the sidebar item
  is disabled.
