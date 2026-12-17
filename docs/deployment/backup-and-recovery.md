# Backup and recovery

## What is backed up, and when

| | |
|---|---|
| What | The whole `hris` database: employees, government IDs and documents (encrypted), attendance, leave, payroll, users, the audit log. Everything HRIS knows is in the database. |
| How | `pg_dump` custom format, compressed, by `C:\HRIS\scripts\backup-database.ps1`. |
| When | Every night at 01:30 (scheduled task "HRIS nightly backup"). Also before every upgrade (file name ends in `_before-upgrade`). |
| Where | `C:\HRIS\backups\`, and a copy in the second place (`-BackupCopyTo`, for example a NAS). Each copy is compared with the original (SHA-256). |
| Kept | The newest 14 backups, plus the first backup of each of the last 12 months. Older files are deleted automatically, in both places. |
| Checked | Every backup is read back with `pg_restore --list` before it counts as good. Its SHA-256 is saved next to it (`.sha256`) and checked again before any restore. |
| Log | `C:\HRIS\logs\backup.log`. A failure also goes to the Windows Application event log (source HRIS, event 1101). The health check reports a missing backup when the newest is older than 26 hours. |

**What can be lost:** at most the work entered since the last backup. In a normal week that
means up to one day. On payroll days, take an extra backup after the payroll is finalized
(section 3). Continuous archiving (WAL) is not set up. Add it only if losing up to one day of
work is not acceptable.

The server files do not need a backup, except for these:

| File | Why | Where to keep it |
|---|---|---|
| `HRIS_DATA_ENCRYPTION_KEY` (in `hris.properties`) | Without it, the IDs and documents in every backup are unreadable. | On paper, in a sealed envelope in the safe. **Not** with the backups. |
| `C:\HRIS\config\hris.properties` | Settings and passwords. | The company password safe (the values, not the file). |
| `hris-ca.p12` (Option B certificates) | Needed to renew the certificate. | USB key in the safe. |

The program files (jar, scripts) come from the release, so they need no backup.

## Who can read backups

A backup holds the company's whole HR and payroll data. Names, addresses, salaries and payroll
are readable in it; government IDs and documents stay encrypted.

- `C:\HRIS\backups` can be opened by Administrators and SYSTEM only.
- The NAS share must be just as strict: only the server's computer account and named administrators.
- An external drive that leaves the building must be encrypted with BitLocker To Go.
- Never e-mail a backup or put it in a personal cloud drive.

## 1. Take a backup now (on demand)

On the server, in PowerShell opened with "Run as administrator", run:

```powershell
C:\HRIS\scripts\backup-database.ps1 -Label after-payroll -CopyTo '\\nas\hris-backups'
```

`-Label` is optional. It is added to the file name.

## 2. Monthly restore drill (do this every month)

A backup counts as good only after a restore of it has worked. Once a month, restore the newest
backup into a temporary database. This does not touch live HRIS.

```powershell
$newest = Get-ChildItem C:\HRIS\backups\*.dump | Sort-Object LastWriteTime | Select-Object -Last 1
C:\HRIS\scripts\restore-database.ps1 -DumpFile $newest.FullName -Mode Drill
```

The script:

1. asks for the `postgres` password;
2. checks the file's SHA-256;
3. restores it into `hris_restore_drill`;
4. shows each table's row count next to the live count;
5. deletes the drill database.

**Pass:**

- The script ends with `Restore drill PASSED`.
- Every table has a row count.
- The live counts are equal or a little higher. They include work done since the backup.

Write the date and result in the IT log. Also run the drill once on a copy from the second
backup place, every 3 months.

## 3. Recover after data loss or damage

Use this when the database is damaged, or data was deleted by mistake and must come back.

1. Tell the users to sign out. Everything entered after the chosen backup will be lost. Write
   down what users entered since then, so they can enter it again.
2. Choose the backup. Usually it is the newest backup from before the problem.
3. In PowerShell opened with "Run as administrator", run:
   ```powershell
   C:\HRIS\scripts\restore-database.ps1 -DumpFile C:\HRIS\backups\hris_20270105_013000.dump -Mode Replace
   ```
   Type `hris` to confirm, then give the `postgres` password. The script:
   1. stops HRIS;
   2. renames the current database to `hris_before_restore_<time>`. It is **kept**, in case it is needed later.
   3. creates a new `hris` database and restores the backup into it;
   4. starts HRIS.
4. Sign in and check the newest records: the last payroll, recent leave requests, recent audit log entries.
5. After a week without problems, drop the old copy. In psql, as `postgres`, run:
   `DROP DATABASE hris_before_restore_<time>;`

If the restore fails, the script says so and leaves the old database in place. To go back to
it, drop the new `hris` database, then rename `hris_before_restore_<time>` back to `hris`.

## 4. Recover after losing the server

1. Prepare a new Windows Server. Use the same name and IP address if you can, so the
   workstations and the certificate still match.
2. Follow the installation guide, sections 2 to 5:
   - In step 2, `create-database.sql` creates an empty `hris` database.
   - In step 4, restore the certificate files from the safe, or make a new certificate. If you make a new certificate with the old CA, the workstations need no change.
   - In step 5, use the **same** `HRIS_DATA_ENCRYPTION_KEY`, from the envelope in the safe.
3. Copy the newest backup from the second place (NAS) to the new server.
4. Restore into the empty database, before HRIS starts for the first time. `C:\HRIS\scripts`
   does not exist yet, so run the script from the release's `deploy\server` folder:
   ```powershell
   .\restore-database.ps1 -DumpFile D:\hris_20270105_013000.dump -Mode Existing -TargetDatabase hris
   ```
5. Run `install-server.ps1` (installation guide, section 6). It starts HRIS on the restored data.

## What was tested

These steps were tested on the development PC against a test database:

- backup with a copy to a second folder;
- SHA-256 check of the copy;
- cleanup of old backups over 400 days of files;
- restore into an empty database, with every table's row count equal before and after;
- government IDs readable after the restore with the same key;
- refusal of a damaged file;
- refusal of a non-empty target database;
- a backup with a wrong password failing cleanly.

`-Mode Drill` and `-Mode Replace` need the `postgres` administrator, so they were not run on
the development PC. Run the first drill during the user acceptance test (`uat-plan.md`, test
A-5) before go-live.
