# HRIS installation guide

This guide installs HRIS for real use:

- the server on Windows Server;
- the desktop applications on the office PCs.

There are three desktop applications. Install on each PC only the application its users need:

| Application | Start menu | For these roles | What it holds |
|---|---|---|---|
| HRIS HR & Admin | HRIS-HR | HR, Supervisor, Employee, Administrator | Employees, leave, schedules, users and roles, audit log |
| HRIS Timekeeping | HRIS-Timekeeping | Timekeeping, Administrator | Punches, Excel/CSV import, overtime, time records, time changes report |
| HRIS Payroll | HRIS-Payroll | Payroll, Accounting, Administrator | Payroll runs, loans, rates and government tables, payroll reports |

An account without a matching role cannot sign in to an application. It sees "This account cannot use
HRIS Payroll. Use the application for your role." The server checks every permission as well, so a
copied application gives no extra access.

Do the steps in order. Each step says who does it and how to check that it worked.

Related guides:

- [Backup and recovery](backup-and-recovery.md)
- [Operations: logs, monitoring, upgrades](operations.md)
- [User acceptance test](uat-plan.md)

## 1. What you need

**Server.** Windows Server 2019, 2022 or 2025, joined to the office network:

- 4 CPU cores, 8 GB RAM and 100 GB free disk. The data is small; most of the disk is for backups.
- A fixed IP address, or a DNS name that does not change, for example `payroll-server`.
- A second place for backups: another physical disk, a NAS, or an external drive.

**Software** (download on any PC, then copy to the server):

| Software | Where | Notes |
|---|---|---|
| PostgreSQL 18 | https://www.postgresql.org/download/windows/ (EDB installer) | Database |
| Eclipse Temurin 21 JRE, Windows x64 MSI | https://adoptium.net/temurin/releases/?version=21 | Runs the HRIS server |
| WinSW 2.12, `WinSW-x64.exe` | https://github.com/winsw/winsw/releases (tag v2.12.0) | Runs HRIS as a Windows service |

**From the HRIS build** (made on the build PC; see section 8):

- `hris-backend.jar`
- the folder `deploy\server\` (scripts and templates)
- the desktop installer `HRIS-<version>.msi`, or the `HRIS` app folder

**People:**

- the Windows administrator of the server;
- an HRIS administrator: the first person who signs in and creates the other accounts.

## 2. Install PostgreSQL (Windows administrator)

1. Run the PostgreSQL 18 installer. Accept the defaults. Choose a strong password for the
   `postgres` administrator, and store it in the company's password safe.
2. Let only the server itself connect to the database. In `C:\Program Files\PostgreSQL\18\data\postgresql.conf`, set:
   ```
   listen_addresses = 'localhost'
   ```
   Then restart the service `postgresql-x64-18`: open Services, right-click it, and choose Restart.
3. Make sure port 5432 is **not** open in Windows Firewall. The installer can add a rule for
   it; if there is one, disable it. Only HRIS on the same server uses the database.
4. Create the HRIS database and its login. In a Command Prompt, in the `deploy\server` folder, run:
   ```
   "C:\Program Files\PostgreSQL\18\bin\psql.exe" -U postgres -f create-database.sql
   ```
   - psql asks for the `postgres` password.
   - It then asks twice for a new password for the login `hris_app`. Use at least 16 characters, and write it down for step 5.

   **Check:** the last line says `Done: database hris, owned by the login hris_app.`

## 3. Install Java (Windows administrator)

Run the Temurin 21 JRE MSI. When it asks which features to install, select "Set JAVA_HOME variable".

**Check:** open a new PowerShell window and run `java -version`. It shows `21.`.

## 4. Create the HTTPS certificate (Windows administrator)

HRIS sends passwords and salaries over the network, so the connection must be encrypted.
Choose one option:

**Option A: the company has its own certificate authority, or bought a certificate.**
Get a `.pfx` file for the server's name. Save it as `C:\HRIS\config\hris-server.pfx`, and
use its path and password in step 5. Skip the rest of this section.

**Option B: no certificate.** HRIS makes its own small certificate authority (CA). In PowerShell
opened with "Run as administrator", in the `deploy\server` folder, run:

```powershell
Set-ExecutionPolicy -Scope Process Bypass
.\new-tls-certificate.ps1 -HostName payroll-server, payroll-server.company.local -IpAddress 192.168.1.10 -Organization "Company Name"
```

- List every name and IP address that the PCs will use to reach the server.
- The script asks for two passwords: one for the CA key and one for the server keystore. Store both in the password safe.

It creates these files in `C:\HRIS\config\`:

| File | Secret? | What to do with it |
|---|---|---|
| `hris-server.p12` | **Yes** | Stays on the server. |
| `hris-ca.p12` | **Yes** | The CA key. Copy it to a USB key kept in the safe, then delete it from the server. You need it only to renew the certificate, every 2 years. |
| `hris-ca.cer` | No | Used by the health check. |
| `hris-truststore.p12` | No | Copy it to the workstations (section 7). |

## 5. Fill in the server settings (Windows administrator)

1. Copy `deploy\server\hris.properties.example` to `C:\HRIS\config\hris.properties`.
   `install-server.ps1` also does this if the file is missing.
2. Open it in Notepad and fill in every empty value:
   - `HRIS_DB_PASSWORD`: the `hris_app` password from step 2.
   - `HRIS_DATA_ENCRYPTION_KEY`: this key encrypts government IDs and documents. Generate it once:
     ```powershell
     $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
     ```
     **Write the key on paper. Put it in a sealed envelope in the company safe.** Keep it apart
     from the backups. If this key is lost, the IDs and documents in the database and in every
     backup can never be read again. Never change it after HRIS holds data.
   - `HRIS_TLS_KEYSTORE_PATH` and `HRIS_TLS_KEYSTORE_PASSWORD`: from step 4.
   - `HRIS_BOOTSTRAP_ADMIN_USERNAME` and `HRIS_BOOTSTRAP_ADMIN_PASSWORD`: the first HRIS
     administrator account. The password needs at least 12 characters, with a letter and a digit.
3. Use `/`, not `\`, in paths. Do not use the `\` character in any value.
4. Do not set the same names as Windows environment variables. An environment variable wins
   over the file, which makes problems hard to find.

## 6. Install the HRIS service (Windows administrator)

In PowerShell opened with "Run as administrator", in the `deploy\server` folder, run:

```powershell
Set-ExecutionPolicy -Scope Process Bypass
.\install-server.ps1 -JarFile D:\release\hris-backend.jar -WinSWExe D:\release\WinSW-x64.exe `
    -JavaHome 'C:\Program Files\Eclipse Adoptium\jre-21.0.x-hotspot' -BackupCopyTo '\\nas\hris-backups'
```

- Use your real paths.
- `-BackupCopyTo` is the second backup place. Leave it out only if you will copy the backups some other way.
- For a NAS share: give the server's computer account (`COMPANY\PAYROLL-SERVER$`) write access to the share.

The script:

- creates `C:\HRIS\` and installs the service `hris-backend`;
- protects the folders (see the table below);
- opens port 8443 in the firewall, for the office network only;
- creates the nightly backup and the 5-minute health check;
- starts HRIS.

**Check:** the script ends with `HRIS is running: https://localhost:8443`.

If it says that values are missing, fill them in (step 5) and run `Start-Service hris-backend`.

The folders on the server:

| Folder | Holds | Who can open it |
|---|---|---|
| `C:\HRIS\app` | `hris-backend.jar` | Administrators; the service can read it |
| `C:\HRIS\config` | settings, certificates | Administrators; the service can read it |
| `C:\HRIS\logs` | logs | Administrators; the service can write |
| `C:\HRIS\backups` | nightly backups | Administrators only |
| `C:\HRIS\scripts` | backup, restore, health and certificate scripts | Administrators |
| `C:\HRIS\service` | the WinSW service wrapper | Administrators; the service can read it |

The service runs as `NT SERVICE\hris-backend`. This is a Windows "virtual account": it has no
password, cannot sign in, and has no rights beyond those listed above.

### First sign-in (HRIS administrator)

1. On a workstation (section 7), sign in with the first administrator account. HRIS asks for a new password.
2. Then, on the server, empty `HRIS_BOOTSTRAP_ADMIN_USERNAME` and `HRIS_BOOTSTRAP_ADMIN_PASSWORD` in `hris.properties`.
3. In HRIS:
   1. Open **Users & Roles** (in HRIS HR & Admin). Create an account for each user, with the roles they need. Give each person their temporary password face to face.
      Keep the duties apart: the timekeeper gets **Timekeeping**, the payroll officer gets **Payroll**,
      and the person who approves payroll gets **Accounting**. Do not give one person two of these roles.
   2. Open **Payroll Setup**. Enter the company profile and import the government tables (`docs/payroll-rules.md`).
   3. Ask the accountant to check the tables before the first payroll.

## 7. Set up the workstations (IT, on each PC)

1. Copy to a share that the PCs can read, for example `\\payroll-server\hris-setup`:
   - the installers the office needs: `HRIS-HR-<version>.msi`, `HRIS-Timekeeping-<version>.msi`,
     `HRIS-Payroll-<version>.msi`;
   - `hris-truststore.p12` (Option B only).

   Both files hold no secrets.
2. On each PC, in PowerShell opened with "Run as administrator", run:
   ```powershell
   Set-ExecutionPolicy -Scope Process Bypass
   .\configure-workstation.ps1 -ServerUrl https://payroll-server:8443 `
       -TruststoreFile \\payroll-server\hris-setup\hris-truststore.p12 `
       -MsiFile \\payroll-server\hris-setup\HRIS-Payroll-1.0.0.msi
   ```
   - Use the installer of the application that PC needs. For a second application on the same PC,
     run the script again with the other installer.
   - Option A (a purchased or company certificate): leave out `-TruststoreFile`.
   - The script is in `deploy\desktop\`.

   The script installs the application (Start menu folder: **HRIS**). It also writes the server address to
   `C:\ProgramData\HRIS\client.properties` for everyone who uses the PC.

**Check:** start the application. The left side shows its name, for example **HRIS Payroll**.
Under **Sign in**, the screen shows `Server: https://payroll-server:8443`,
with no "unencrypted connection" warning.

Without the MSI (no WiX on the build PC): copy the application folder, for example `HRIS-Payroll`,
to `C:\Program Files\HRIS-Payroll`. Run `configure-workstation.ps1` without `-MsiFile`. Then create a
shortcut to `C:\Program Files\HRIS-Payroll\HRIS-Payroll.exe`.

Each user's desktop log is in `%APPDATA%\HRIS\logs\hris-desktop.log`.

## 8. Build a release (developer, on the build PC)

1. Run the tests and build the server jar:
   ```
   mvnw.cmd clean verify
   ```
   The result is `hris-backend\target\hris-backend.jar`.
2. Build the three desktop applications. Each includes its own Java runtime, so the PCs need no Java:
   ```powershell
   .\deploy\desktop\build-desktop-package.ps1 -Type msi -Version 1.0.0
   ```
   - This needs the WiX Toolset 3.14 (https://wixtoolset.org/) on PATH.
   - Without WiX, use `-Type app-image`. That makes the folders `HRIS-HR`, `HRIS-Timekeeping` and `HRIS-Payroll`.
   - `-App Payroll` (or `HR`, `Timekeeping`) builds only one application.
   - The output is in `hris-desktop\target\package\output\`.
   - Raise `-Version` for every release, and build all three applications with the same version, for example 1.0.1 or 1.1.0, or Windows will not upgrade the installed app.

## 9. Uninstall

On the server, in PowerShell opened with "Run as administrator":

```powershell
Stop-Service hris-backend
C:\HRIS\service\hris-backend.exe uninstall
Unregister-ScheduledTask -TaskName 'HRIS nightly backup', 'HRIS health check' -Confirm:$false
Remove-NetFirewallRule -DisplayName 'HRIS backend (HTTPS)'
```

This keeps the database, `C:\HRIS\config` and `C:\HRIS\backups`. Delete them only after the
company's data-retention period has ended (Data Privacy Act), and only with the data
protection officer's approval.

On a workstation: uninstall HRIS in Settings, then Apps.
