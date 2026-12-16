# Microsoft Graph email setup — Sophidesk V1.6

## What changed

Choose **Microsoft Graph - Connect with Microsoft** for Microsoft 365 or Outlook.com. This is delegated OAuth2
(authorization code + PKCE), not Exchange Online application-only IMAP/SMTP. It uses HTTPS to Microsoft Graph, not TCP
587 or 993. Existing mail modes remain available. The mailbox must be an account that can sign in; shared-mailbox
delegation, Graph application-only authentication and external mailbox aliases are not implemented in this mode.

## Step 1: Azure Entra

Open App registrations → your Sophidesk application → API permissions. Add Microsoft Graph **Delegated** permissions
`Mail.Read`, `Mail.Send`, `User.Read`, `offline_access`. Grant consent as required by your tenant. For an app dedicated
to Graph email, revoke unused Exchange Online permissions (especially `full_access_as_app`) after verifying that no
other system uses them. No `New-ServicePrincipal`, `Add-MailboxPermission`, or enabling SMTP AUTH is required for Graph
delegated access to the signed-in user's mailbox.

Copy the Application (client) ID and Directory (tenant) ID from the app Overview. Use the existing valid client secret
**Value** for this same app, not its Secret ID. Never place the secret in frontend environment variables or commit it.
Personal Outlook.com requires an app registration supporting personal Microsoft accounts; use tenant `consumers` or
`common`.

## Step 2: register the Web redirect URI

For local development on the computer running Spring Boot, the default callback is:

```
http://localhost:8085/api/v1/integrations/microsoft-graph/callback
```

In Entra: App registrations → your app → Authentication → Add redirect URI / Add a platform → **Web** (not SPA). Enter
the exact URL. Implicit grant is not needed.

For a remote or production installation, use the HTTPS Sophidesk backend/reverse-proxy address instead. In backend
`.env`:

```properties
GRAPH_OAUTH_REDIRECT_URI=https://crm.example.com/api/v1/integrations/microsoft-graph/callback
```

Register that exact URL in Entra and ensure Nginx forwards `/api/` to Spring Boot, including the callback's POST
request. Restart Spring Boot after changing `.env`. Microsoft does not permit a plain HTTP LAN IP redirect. The default
localhost callback only works when the browser can reach the backend on its own localhost. Use the localhost development
frontend on a verified clean machine or the built frontend over trusted HTTPS, not a network-exposed Vite development
server. Allow outbound TCP 443 to `login.microsoftonline.com` and `graph.microsoft.com`. `MAIL_ALLOWED_HOSTS` does not
apply to Graph's fixed HTTPS endpoints; it still applies to SMTP/IMAP modes.

## Step 3: connect in Sophidesk

1. Integrations → edit the existing email account (or create one). Disable the old mailbox first. Choose Microsoft 365 /
   Office 365 → Microsoft Graph - Connect with Microsoft.
2. Enter the mailbox address, tenant ID, application client ID, and client secret Value. Changing the auth method clears
   the previous encrypted credentials. Username automatically matches the mailbox.
3. Select **New messages only** when moving from IMAP to Graph, to avoid importing old mail again. Save the account
   disabled. No SMTP/IMAP host or password is needed.
4. Open Setup. It shows the exact registered redirect URI. Click **Connect with Microsoft** and sign in as the
   configured mailbox account (not a different administrator account). Grant any required consent, complete MFA, and
   wait for the callback page to say Microsoft connected. Close that tab. The original setup dialog polls status while
   visible; Refresh status also works.
5. Click Test connection. `GRAPH_MAILBOX_READ_OK` means Graph access and the mailbox read test succeeded. It does not
   send a message and does not guarantee delivery. Click Enable mailbox, or enable it from Edit after testing.
6. Send a fresh test email to the mailbox. Graph polls the Inbox, stages the message and calls the configured Ali & Sons
   email lookup. If A&S is unavailable, email stays in the existing durable identity queue; the mailbox connection alone
   does not create a classified ticket. Once the lookup completes, the existing ticket/task workflow applies. Reply from
   that ticket in the inbox to test sending; a 202 result means provider acceptance, not delivery.

## Security and operation

- Server-side OAuth code exchange, PKCE S256, one-use state, ten-minute authorization window and initiating Super Admin
  session revalidation. The state/verifier lives in bounded single-instance memory, so a restart requires a new
  connection. Tokens are not sent to browser JavaScript; the refresh token is encrypted in PostgreSQL using the existing
  integration encryption key. Access tokens are cached in memory. A revoked token or changed consent can require
  reconnecting.
- Graph checks the mailbox identity against `/me`; it will reject a different signed-in account. Read is limited to
  Inbox delta sync, with immutable message IDs. The cursor is durable and advances only after ingestion/staging
  succeeds. Deleted messages that disappear before import cannot be recovered by this connector. Message IDs deduplicate
  Graph deliveries; changing between IMAP and Graph does not automatically reconcile old provider IDs, so use New
  messages only. That mode establishes its cutoff at the first enabled Graph synchronization. An expired Graph delta
  cursor is not silently reset; consult the administrator and back up the database before manually resetting the
  affected cursor. Do not log or disclose cursor URLs or tokens.
- Text is imported with a bounded body; oversized emails use a preview and attachments are retained in the original
  mailbox. HTML-only content is not rendered. Attachment upload/download and shared mailbox support remain pending.
  Sending uses the existing authorized reply queue with MIME headers for basic threading. The generated local Message-ID
  is not a Graph message object ID. An ambiguous send is not replayed automatically.
- If the old IMAP integration is no longer needed, leave it disabled rather than allowing two active connectors for the
  same address. Switching auth modes on the same integration preserves routing/history. Existing application-level
  permission and ticket privacy rules remain unchanged. The Graph connection test is read-only and available while
  disabled. Keep the account disabled if it fails.

## Troubleshooting

| Result                                        | Check                                                                                   |
|-----------------------------------------------|-----------------------------------------------------------------------------------------|
| AADSTS50011                                   | Exact Web redirect URI registered; use localhost or HTTPS                               |
| AADSTS700016                                  | Client ID and tenant match the app                                                      |
| AADSTS7000215                                 | Client secret Value is correct                                                          |
| Microsoft connection failed                   | Sign in to configured mailbox, verify consent and active admin session; reconnect       |
| GRAPH_NOT_AUTHORIZED_OR_CONFIGURATION_INVALID | Save secret, finish Microsoft connection, then test                                     |
| PROVIDER_HTTP_401 / 403                       | Microsoft consent, account policy and Graph delegated permissions; reconnect if revoked |
| GRAPH_MAILBOX_MISMATCH                        | Use the mailbox account itself, not a different identity                                |
| GRAPH_MAILBOX_READ_OK but no ticket           | Check enabled state, fresh incoming email, Graph worker logs and A&S email lookup       |

Official documentation:

- https://learn.microsoft.com/en-us/entra/identity-platform/v2-oauth2-auth-code-flow
- https://learn.microsoft.com/en-us/entra/identity-platform/reply-url
- https://learn.microsoft.com/en-us/graph/delta-query-messages
- https://learn.microsoft.com/en-us/graph/api/user-sendmail

This is a development source release. Complete Maven/Vite builds, live OAuth callback, Graph polling, mail reply, and
migration tests must be performed in your environment before production deployment.
