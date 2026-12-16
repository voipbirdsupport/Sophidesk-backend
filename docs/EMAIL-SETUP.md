# V1.6 note: Microsoft Graph is now the default Microsoft email option

Use [GRAPH-EMAIL-SETUP.md](GRAPH-EMAIL-SETUP.md) for delegated Microsoft Graph sign-in without Exchange PowerShell. The
following guide describes retained legacy SMTP/IMAP modes only.

---

# Sophidesk V1.4 — per-account email integration

Use the Super Admin portal: **Integrations → Connect account → Email · Gmail / Outlook / Custom**. Select a department,
provider and authentication method. The account starts disabled. Save the configuration, open Setup, select Test
connection, then edit and enable it. An SMTP login test does not prove Send As rights or delivery. The IMAP test opens
the configured folder read-only without consuming messages or advancing the sync cursor. Test actual receive and reply
with an authorized mailbox.

## Deployment preparation

Keep the existing database and encryption key. No new database migration is needed; existing encrypted key/value tables
store the new settings. Add the selected hosts to the existing backend `.env` (merge with existing approved custom
hosts):

```properties
MAIL_ALLOWED_HOSTS=smtp.gmail.com,imap.gmail.com,smtp.office365.com,outlook.office365.com,smtp-mail.outlook.com
```

Restart the backend after editing `.env`. Restrict egress by destination and port: SMTP 587/STARTTLS (or 465/TLS where
supported), IMAP 993/TLS (or 143/STARTTLS where supported), and HTTPS 443 to the appropriate fixed OAuth endpoint
(`login.microsoftonline.com` or `oauth2.googleapis.com`). Don't disable certificate verification. Use HTTPS for the
admin portal; do not enter real mailbox credentials on a plain HTTP or unverified host. The previous Vite
security-update precautions continue to apply. OAuth token endpoints are fixed in Java, not user-entered URLs.

## Microsoft 365 / Office 365 — Azure Entra ID application OAuth2

This corresponds to the `azure.tenant-id`, `azure.client-id`, `azure.client-secret` settings often used in a standalone
Spring Mail application. Sophidesk stores them separately per mailbox. Do not set global `spring.mail.password` or
global Azure secrets for this feature.

| UI field                      | Value                                            |
|-------------------------------|--------------------------------------------------|
| Email provider                | Microsoft 365 / Office 365                       |
| Authentication                | Azure Entra ID application (client credentials)  |
| Mailbox email / username      | your permitted mailbox, e.g. support@example.com |
| Azure tenant ID               | actual Entra directory UUID                      |
| Azure application (client) ID | actual application UUID                          |
| Client secret                 | secret **value**, not secret ID                  |
| SMTP                          | smtp.office365.com:587 / STARTTLS                |
| IMAP                          | outlook.office365.com:993 / TLS                  |
| Folder                        | INBOX                                            |
| Initial import                | NEW_ONLY or ALL                                  |

No mailbox password or refresh token is required for this option. Sophidesk requests a client credentials token using
the Exchange Online resource scope `https://outlook.office365.com/.default` and supplies it to IMAP and SMTP via
XOAUTH2. Access tokens are cached in memory and renewed before expiration.

The Microsoft tenant administrator must register an Entra application, add **Office 365 Exchange Online application
permissions** `IMAP.AccessAsApp` and `SMTP.SendAsApp`, and grant admin consent. Register the application's service
principal in Exchange Online (`New-ServicePrincipal`, with the enterprise application's object ID, not the app
registration's object ID). Give that service principal access to only the intended mailbox (`Add-MailboxPermission`
FullAccess) and appropriate Send As (`Add-RecipientPermission`). Enable the mailbox's IMAP and SMTP AUTH only as allowed
by the tenant's security policies; do not weaken organization-wide security to make a test pass. Microsoft Graph
Mail.Read/Mail.Send permissions alone do not authorize these legacy protocols. See the Microsoft guide for exact tenant
commands and verify permissions with the administrator:

https://learn.microsoft.com/en-us/exchange/client-developer/legacy-protocols/how-to-authenticate-an-imap-pop-smtp-application-by-using-oauth/

## Microsoft 365 delegated OAuth2 and Outlook.com / Hotmail

Select Delegated OAuth2 (refresh token). Enter the mailbox, tenant ID (for personal Outlook accounts `consumers` or
`common`), client ID, confidential client secret and an already issued refresh token for that same OAuth client. Acquire
the token through your organization's trusted OAuth authorization-code flow with user consent for
`https://outlook.office.com/IMAP.AccessAsUser.All`, `https://outlook.office.com/SMTP.Send` and `offline_access`; do not
use a Graph-only refresh-token grant. Interactive sign-in and OAuth callback registration are not included in V1.4.
Ensure the app registration allows the intended account type. For personal Outlook.com, use `smtp-mail.outlook.com:587`
and `outlook.office365.com:993`, and enable IMAP in the account settings. For Microsoft 365 use the above organizational
SMTP host. Microsoft 365/Outlook.com ordinary password authentication for IMAP is not offered.

## Gmail / Google Workspace

**App password:** enable 2-Step Verification, create a Google app password if the account/organization permits it, and
enter that value in the password field (not the ordinary Google account password). SMTP defaults to `smtp.gmail.com:587`
STARTTLS; IMAP to `imap.gmail.com:993` TLS. Google Workspace may disallow app passwords. Use OAuth2 instead in that
case.

**Delegated OAuth2 (refresh token):** use a Google OAuth confidential client ID, client secret and an existing
authorized refresh token obtained for `https://mail.google.com/` with offline access, after any required Google
consent/verification. No tenant ID is needed. Interactive provider login is not included; token provisioning is
external. The token endpoint is `https://oauth2.googleapis.com/token`. Sophidesk automatically renews access tokens and
encrypts a replacement refresh token if Google/Microsoft returns one. Revoked/expired refresh tokens require new
administrator consent and re-entry. Do not use third-party token generator sites for production credentials.

Official guidance:

- https://developers.google.com/workspace/gmail/imap/xoauth2-protocol
- https://support.google.com/accounts/answer/185833
- https://support.microsoft.com/en-us/outlook/settings-for-imap4-access-to-microsoft-personal-email-accounts

## Custom SMTP / IMAP server

Select Email username & password. Set your approved hostnames, mailbox, username, TLS modes and ports. Enter a shared
password or separate SMTP and IMAP passwords. A protocol-specific password overrides the shared one. Plaintext transport
and arbitrary OAuth token destinations are not supported. Add your custom DNS hosts to MAIL_ALLOWED_HOSTS before
testing.

## API contract and lifecycle

Existing provider enum `EMAIL_SMTP_IMAP` is preserved. Public settings now include `mailProvider` (`CUSTOM`, `GMAIL`,
`MICROSOFT_365`, `OUTLOOK_COM`), `mailAuthMode` (`PASSWORD`, `APP_PASSWORD`, `OAUTH2_CLIENT_CREDENTIALS`,
`OAUTH2_REFRESH_TOKEN`), `tenantId` and `clientId` plus prior transport fields. Write-only credential fields:
`password`, `smtpPassword`, `imapPassword`, `clientSecret`, `refreshToken`. Access tokens are runtime-only. OAuth modes
never fall back to basic authentication. Account and transport identities are bound to their credentials: changing
provider, mode, mailbox, username, host/port/security, client ID or tenant ID clears previous stored secrets; re-enter
credentials before activating. Editing only display name, folder or initial import does not change credentials. The old
UID cursor behavior is preserved; test mode does not import mail. Legacy configs without new keys default to the
existing custom password behavior; move Gmail/Microsoft accounts to their explicit provider settings when editing,
re-enter credentials if required.

`POST /api/v1/integrations/{id}/test-email` is Super Admin-only and tests the saved account even if disabled. Example
response (not a live result):

```json
{"imap":{"ok":true,"code":"AUTHENTICATED"},"smtp":{"ok":false,"code":"AUTHENTICATION_FAILED"}}
```

The endpoint returns separate sanitized outcomes, not raw authentication exceptions, credential values or tokens. The
existing integration API reports only configured credential key names. Refresh-token rotation can change the integration
version; reload after testing or if an edit returns HTTP 409.

Email transport changes do not change business logic: IMAP stages incoming mail in the durable queue, A&S receives the
sender email to identify the customer, Sophidesk reuses an active ticket when applicable and creates a task. Outbound
text replies use the same mailbox and create activity after provider acceptance. Attachments, forwarding and full RFC
threading are not included.

## Acceptance tests (still required on your environment)

- Run `mvn clean verify` and start the backend against a test copy of PostgreSQL. Confirm all nine migrations still
  validate.
- Create a disabled mailbox for each intended provider/mode. Confirm Test connection succeeds separately for IMAP and
  SMTP, and invalid credentials fail safely.
- Verify an authorized mailbox receives a new test email after initial cursor setup, the A&S email lookup runs, and the
  expected ticket/task is created or reused.
- Verify a text reply is actually received by the intended test recipient, and duplicate send protection remains
  effective.
- Verify OAuth renewal, encrypted refresh-token replacement, restart, concurrent SMTP/IMAP access, credential changes,
  disabled-account behavior and admin-only connection testing.
- Verify unauthorized users cannot access integration management or credentials.

Only isolated policy/syntax and frontend offline tests were run in the preparation environment. Provider authentication,
full Java dependency compilation, PostgreSQL concurrency and Vite/browser builds remain unverified.
