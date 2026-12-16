# Sophidesk V27 CRM integration — one XML

1. In Sophidesk Users, map the actual extension of every agent and include the integration's department in their
   memberships. Give ticket read access.
2. In Sophidesk Integrations, configure 3CX PBX, active department, and **CRM UI base URL** (the agent-reachable
   frontend URL, e.g. http://192.168.0.95:3001). Enable the integration. Copy its generated UUID and webhook key; the
   key is write-only and can be rotated.
3. 3CX Admin > Integrations > CRM > Add Template: upload `3cx-call-journaling.xml`. Select SophideskV27. Configure API
   base URL (e.g. http://192.168.0.95:8085; no trailing slash or /api/v1), integration UUID (not a URL), webhook key.
   Enable Call Journaling and the four call-type options. Save. Only one template should be active.
4. In the agent 3CX Web Client, turn off automatic opening of the server-side CRM Contact URL (wording varies by
   version). Keep journaling enabled. Keep Sophidesk open in a browser logged in as that agent. Optional: turn off
   adding CRM placeholder contacts to the 3CX phonebook. The TEST button tests lookup, not after-call journaling.
5. Make an external answered call, disconnect, then check the backend log for `3CX journal accepted`. The mapped agent
   receives a personal post-call notification; the new or existing ticket appears. If A&S is unavailable, the call stays
   saved and classification pending. Repeat with a second call and verify a second task under the same ticket.

## Diagnostic test

On the PBX, check `curl -i http://192.168.0.95:8085/actuator/health` first. Test a synthetic **real database event**
only against your development backend:

```bash
read -rp 'Integration UUID: ' ID
read -rsp 'Webhook key: ' KEY; echo
START=$(($(date +%s) * 1000 - 5000))
END=$(($(date +%s) * 1000))
curl -i -X POST "http://192.168.0.95:8085/api/v1/webhooks/3cx/$ID/calls" \
  -H 'Content-Type: application/json' -H "X-Integration-Key: $KEY" \
  -d "{\"callType\":\"Inbound\",\"number\":\"0501234567\",\"agent\":\"100\",\"queueExtension\":\"\",\"startTimeMillis\":$START,\"endTimeMillis\":$END,\"duration\":\"00:00:05\"}"
unset KEY
```

Use an authorized test number and mapped extension. This creates a ticket/task and may call the configured A&S API. A
successful lookup alone never establishes journaling. If actual calls do not arrive, check verbose
`3cxSystemService.log` for ReportCall and the server access logs; no `/calls` means PBX did not send the event. Internal
calls or calls abandoned before agent connection may not be reported by certain PBX builds. The XML is validated
structurally only; actual PBX behavior remains to test.

API: POST `/api/v1/webhooks/3cx/{id}/lookup`, POST `/api/v1/webhooks/3cx/{id}/calls`. Both require `X-Integration-Key`.
The user-scoped call followup endpoints require JWT. HTTP is only for trusted LAN testing; use HTTPS in production.
