# Operations: logs, monitoring, upgrades

## Logs

All server logs are in `C:\HRIS\logs\`.

| File | What | Kept |
|---|---|---|
| `hris-backend.log` | Application log: start, stop, errors, warnings. Each line has the request's correlation ID. When a server error happens, the user's message ends with "Reference: <id>": search the log for that ID. | 90 days, max 5 GB, compressed daily (`hris-backend.<date>.<n>.log.gz`) |
| `access.<date>.log` | One line per request: time, PC address, method, path, status, milliseconds. The query string is not logged, so search text such as names is not in this log. | 90 days |
| `backup.log` | Every backup: file, size, SHA-256, copies, deleted old files, failures. | Grows slowly; trim once a year |
| `restore.log` | Every restore and restore drill. | Keep |
| `health.log` | Problems found by the health check, and when they ended. | Grows only on problems |
| `service\` | WinSW: service start and stop, and the console output. | 8 files of 10 MB |

What is **not** in the logs:

- passwords, tokens, or the encryption key;
- government ID numbers, salaries, or document contents.

Who did what in HRIS (sign-ins, changes, exports, permission changes) is in the **audit log**
inside the database. Open it from **Audit Log** in the app. It is kept with the data and backed
up with it.

On the workstations, each user's desktop log is `%APPDATA%\HRIS\logs\hris-desktop.log`
(30 days).

## Monitoring

The scheduled task **HRIS health check** runs every 5 minutes, as SYSTEM. It checks:

1. **The server answers.** `https://localhost:8443/actuator/health` must say `UP`. UP means
   the application runs, the database answers, and the disk has free space.
2. **The backup ran.** The newest file in `C:\HRIS\backups` must be younger than 26 hours.
3. **The certificate is valid.** The HTTPS certificate must have more than 30 days left.

When a check fails, it is written once to `health.log` and to the Windows Application event
log. When the problem ends, that is written once too.

| Event ID (source HRIS) | Meaning |
|---|---|
| 1000 | Information: a problem is resolved |
| 1001 | Error: the server does not answer, the backup is late, or the certificate expires soon |
| 1101 | Error: a backup failed |

**Who looks:** IT checks the Application event log (filter: source HRIS) every working morning.
If the company has a monitoring system that reads the Windows event log, point it at source
HRIS, events 1001 and 1101. Then an e-mail or text goes out automatically.

The service restarts by itself after a crash: after 30 seconds, then after 2 minutes, then every
5 minutes. A restart does not help when the database is down or the disk is full. The health
check reports these as "reports DOWN".

## Routine tasks

| When | Task | How |
|---|---|---|
| Every working day | Look at events 1001 and 1101 | Event Viewer, then Windows Logs, then Application; filter on source HRIS |
| Every month | Restore drill | [backup-and-recovery.md](backup-and-recovery.md), section 2 |
| Every month | Windows and PostgreSQL updates | Install the updates, restart the server outside office hours, then check that HRIS answers |
| Every 3 months | Review user accounts | In HRIS, open **Users & Roles**. Disable accounts of people who left. Check who has the Admin and Accounting roles. |
| Every 3 months | Drill from the second backup place | As the monthly drill, with a file from the NAS |
| Every 2 years | Renew the certificate | Section "Certificate renewal" below; the health check warns 30 days before |
| Every year | Trim `backup.log` and `health.log` | Move them to an archive folder |

## Upgrade HRIS

1. Build the release (installation guide, section 8), or receive it from the developer:
   - the new `hris-backend.jar`;
   - the new desktop MSIs (HR & Admin, Timekeeping, Payroll);
   - the `deploy\server` folder.
2. Read the release notes. If they say that the database changes, plan the upgrade for after
   office hours.
3. On the server, in PowerShell opened with "Run as administrator", in the new `deploy\server` folder:
   ```powershell
   Set-ExecutionPolicy -Scope Process Bypass
   .\install-server.ps1 -JarFile D:\release\hris-backend.jar
   ```
   The script:
   - backs up the database first (`*_before-upgrade.dump`), and stops if the backup fails;
   - stops HRIS, keeps the old jar as `hris-backend.jar.previous`, and starts the new version;
   - waits until the new version answers. Database changes run by themselves at this start.
4. Install the new MSI on the workstations: run `configure-workstation.ps1 -MsiFile ...` again,
   or use group policy. A higher MSI version replaces the old one in place.

**Upgrading to the release with separate Timekeeping and Payroll roles:** the database update takes
time editing, overtime approval and payroll away from HR, and payroll preparation away from
Accounting. Right after the upgrade, the administrator opens **Users & Roles** and gives the
timekeeper the **Timekeeping** role and the payroll officer the **Payroll** role. Replace the old
**HRIS** application on each PC with the application for its users (installation guide, section 7),
then uninstall the old **HRIS** from Apps & features. The HR & Admin installer replaces it in place.

**If the new version does not start**, the script prints the steps to go back:

1. Stop the service.
2. Copy `hris-backend.jar.previous` back to `hris-backend.jar`.
3. If the database changed, restore the `before-upgrade` backup with `-Mode Replace`.
4. Start the service.

## Certificate renewal (Option B certificates)

1. Copy `hris-ca.p12` from the USB key in the safe to `C:\HRIS\config\`.
2. Run `C:\HRIS\scripts\new-tls-certificate.ps1` with the same `-HostName` and `-IpAddress`
   values as the first time. It reuses the CA and makes a new `hris-server.p12`. The old one is
   kept as `hris-server.p12.<time>.old`.
3. If you chose a new keystore password, update `HRIS_TLS_KEYSTORE_PASSWORD` in `hris.properties`.
4. Run `Restart-Service hris-backend`.
5. Delete `hris-ca.p12` from the server again.

The workstations need no change, because the CA is the same.

With Option A certificates: put the new `.pfx` file in place of the old one, and restart the service.

## Troubleshooting

| What you see | Likely cause | What to do |
|---|---|---|
| The service stops right after it starts | A setting is missing or wrong | Read the end of `logs\hris-backend.log`. It names the setting. Common causes: the database password; `HRIS_DATA_ENCRYPTION_KEY` (must be 32 bytes, Base64); the keystore path or password. |
| "Cannot connect" on every PC | The service is stopped, the firewall blocks the port, or the network is down | On the server: `Get-Service hris-backend`. Then, from a PC: `Test-NetConnection payroll-server -Port 8443`. |
| A certificate error on one PC | The truststore is missing on that PC, or the PC uses a name that is not in the certificate | Run `configure-workstation.ps1` again. Use one of the names given to `new-tls-certificate.ps1`. |
| The health check says "reports DOWN" | The database is down, or the disk is full | Check the service `postgresql-x64-18` and the free disk space. |
| Event 1101: backup failed | The database password changed, the disk is full, or the NAS is not reachable | Read `logs\backup.log`. It shows the exact error. |
| A user cannot sign in | The account is locked after 5 wrong passwords, or disabled | In HRIS, open **Users & Roles**, then use Unlock or Reset password. |
| HRIS is slow | Usually the network or the server's load | Look at the slow requests in `access.<date>.log` (last column, in ms), and at CPU and memory in Task Manager. |
