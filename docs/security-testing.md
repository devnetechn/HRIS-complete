# Security Testing

This page lists each security control, the automated test that checks it, and what still needs a
person to check. Run every automated test with `./mvnw clean verify` (see the README).

## Automated checks

| Threat | Control | Test |
|---|---|---|
| An endpoint is added without an access rule | Every controller method has `@PreAuthorize`; only `/auth/*` is exempt | `SecurityControlsIntegrationTest.everyEndpointDeclaresItsAuthorization` scans every API endpoint at startup |
| A user with no permissions reads data | Permission checks on the server for each request | `SecurityControlsIntegrationTest.aUserWithoutPermissionsIsRefusedEverywhere` and the `*AuthorizationIntegrationTest` classes for each domain |
| The desktop hides a button but the API still allows the action | The server never trusts the client | The authorization tests call the API directly, without the desktop |
| A user manager takes over an administrator account | A user can only manage accounts whose permissions are all within their own | `UserAdminIntegrationTest.rolePermissionsApplyImmediatelyAndCannotBeUsedToEscalate` |
| A role manager grants more than they have | Roles and permissions can only be granted from the manager's own permissions | Same test: grant ADMIN to self, create an HR user and add a permission to a role are all refused |
| Lock-out of the last administrator | Users cannot disable themselves or remove their own ADMIN role; the last active administrator cannot be removed | `UserAdminIntegrationTest.administratorsCannotLockThemselvesOut` |
| A removed permission still works until sign-out | Permissions are read again on every request | `UserAdminIntegrationTest.rolePermissionsApply…`; `disablingSignsTheUserOutAndBlocksSignIn` |
| A disabled or reset account keeps a session | Disable, password reset and "sign out everywhere" revoke every session | `UserAdminIntegrationTest.disablingSignsTheUserOutAndBlocksSignIn`, `passwordResetSignsOutAndIssuesATemporaryPassword` |
| Temporary passwords leak | Shown once; never logged or audited; the user must change it at first sign-in | `UserAdminIntegrationTest.newUserSignsIn…` and `passwordReset…` search the audit log for the password |
| Password guessing | 5 failures lock the account for 15 minutes; an administrator can unlock | `AuthApiIntegrationTest.accountLocks…`, `UserAdminIntegrationTest.lockedAccountsCanBeUnlocked` |
| Username discovery | Wrong user and wrong password give the same answer | `AuthApiIntegrationTest.wrongPasswordAndUnknownUserGetTheSameResponse` |
| Stolen or idle session | 30-minute idle and 12-hour absolute expiry; logout revokes | `AuthApiIntegrationTest.idleSessionExpires`, `sessionExpiresAtAbsoluteLimitEvenWhenActive`, `logoutRevokesToken` |
| Forged token | Opaque random tokens, stored only as hashes | `SecurityControlsIntegrationTest.forgedAndMalformedTokensAreRejected`, `SessionTokensTest` |
| SQL injection | Bound parameters only; report column names are fixed in code | `SecurityControlsIntegrationTest.forgedAndMalformed…` (login), `ReportsIntegrationTest.leaveAndAuditReports…` (report filters) |
| Error details reveal internals | Problem documents with a code and correlation id; no stack traces or class names | `SecurityControlsIntegrationTest.responsesCarrySecurityHeadersAndNoInternals` |
| Browser-based attacks on the API | CSP `default-src 'none'`, `X-Frame-Options: DENY`, `nosniff`, HSTS | Same test |
| Government ID numbers seen without permission | Encrypted at rest. Shown only with `EMPLOYEE_SENSITIVE_READ`, and each viewing is audited | `EmployeeApiIntegrationTest`, `PayrollApiIntegrationTest.reportsReadTheFinalizedPayroll` |
| Salary rates seen without permission | The masterlist adds rates only for `COMPENSATION_READ` | `ReportsIntegrationTest.masterlistShowsRatesOnlyToThoseAllowedToSeeThem` |
| Data leaves the building unnoticed | Every Excel or PDF export is audited as `REPORT_EXPORTED` with its filters | `PayrollApiIntegrationTest.reportsReadTheFinalizedPayroll`, `ReportsIntegrationTest` |
| Finalized payroll or audit history is changed | Database triggers refuse updates and deletes | `PayrollApiIntegrationTest`, `MigrationIntegrationTest` |

## Checks a person must do before go-live (Phase 7)

These cannot be automated on the development workstation:

1. **TLS.** On the Windows Server, check that the backend answers only on HTTPS and that the
   certificate is trusted by every workstation. Check that TLS 1.0 and 1.1 are refused. A tool such
   as `testssl.sh`, or `nmap --script ssl-enum-ciphers`, can do this.
2. **Firewall.** Only the HRIS port is open to the office network. PostgreSQL (5432) is not reachable
   from workstations.
3. **Service account.** The backend runs as a low-privilege Windows account that can read only its
   folder and its keystore.
4. **Secrets.** `HRIS_DATA_ENCRYPTION_KEY`, the database password and the keystore password are set as
   machine environment variables or in a protected file. They are not in the code, not in Git and not in
   a shared folder. Keep a sealed offline copy of the encryption key: without it, encrypted
   government IDs and documents cannot be read.
5. **Backups.** Restore a backup to a separate database and sign in to it, to prove that the backup works.
6. **Accounts.** Remove test accounts. Give each person their own account, with only the roles they
   need. Check the Users & Roles screen: no shared accounts, and no more than two administrators.
7. **Penetration test.** If the company requires one, have an independent tester run it against the
   staging server, not production.

## Known limits

- The desktop app stores nothing sensitive on disk, but a temporary password copied with the Copy
  button stays in the Windows clipboard until something else is copied.
- Reports run on request and are not rate-limited. A user with report permissions could slow the server
  with many large attendance reports. Attendance reports are limited to 93 days and the audit report to
  one year and 10,000 rows for this reason.
- There is no two-factor sign-in. If it is needed, it would be added in a later phase.
