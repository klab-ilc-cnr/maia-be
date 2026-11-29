# Operational activity status

`GET /api/system/activity` requires a current Maia Bearer and the `ADMINISTRATOR` role. The endpoint is read-only, sends `Cache-Control: no-store`, does not count its own requests, and returns `401` for missing/invalid authentication or `403` with an empty body for a non-admin. For administrators it returns aggregates and, for other recently active users, only their usernames and last activity timestamps. It does not expose internal user IDs, email fields, IPs, session IDs or tokens.

Example `200` response:

```json
{
  "observedSince": "2026-11-28T08:00:00Z",
  "observedAt": "2026-11-28T12:30:00Z",
  "windowMinutes": 10,
  "activeUsers": 2,
  "otherActiveUsers": 1,
  "inFlightRequests": 0,
  "lastAuthenticatedActivityAt": "2026-11-28T12:29:42.996663699Z",
  "otherActiveUserDetails": [
    { "username": "editor", "lastActivityAt": "2026-11-28T12:27:08Z" }
  ]
}
```

- `activeUsers`: distinct Maia users seen in the last `windowMinutes`. Successful login/logout and requests authenticated by Maia count as activity. Logout is itself activity; it does not remove the account from this metric. The administrator reading this endpoint is included only if they have had other qualifying activity in the window; the status request itself does not add or refresh them. Public LexO traffic is not attributed to users. There is no new authentication requirement on LexO and no session revocation.
- `otherActiveUsers`: distinct Maia users active in the same window, excluding the authenticated caller by internal user ID. If the caller is not active in that window, this equals `activeUsers`. This field is optional for the frontend so it can still work with older backend builds.
- `otherActiveUserDetails`: one row per distinct user ID active in that window, excluding the caller by ID. Each row contains the username observed with that user's most recent activity and its `lastActivityAt`. Rows are sorted by `lastActivityAt` descending, then by username in case-sensitive ascending order. There is no row cap. The array and `otherActiveUsers` come from the same snapshot, so the array length equals the count. An empty array means nobody else was active; an absent or malformed array should be ignored by clients.
- `inFlightRequests`: requests currently handled by this process on `/api`, `/texto` or `/lexo`, including anonymous LexO requests but excluding preflight and the status request itself.
- `lastAuthenticatedActivityAt`: last activity observed by this process, even if older than the window; `null` means none observed so far. Timestamps are ISO-8601 UTC (`Z`) with a variable fractional-second precision, possibly no fraction. `observedSince` is the start of observation, reset on process restart; on a newly restarted instance a zero does not tell you what happened before startup. The status is per instance, not aggregated across servers.

For a quick maintenance check, look for zero other recent users and zero requests in flight, and confirm that observation began long enough ago and the last activity was not recent. This is not a maintenance lock: a user can connect immediately afterward, and a browser can hold unsaved edits without sending any request.

## Read from a terminal

Use your application's API base URL (`http://127.0.0.1:19400/maia` in the local setup) and a current admin token. In Bash, paste it at the silent prompt, not in a command or a shared log:

```bash
read -r -s -p 'Admin JWT: ' maia_token; printf '\n'
printf 'Authorization: Bearer %s\n' "$maia_token" | curl -sS --fail-with-body -H @- 'http://127.0.0.1:19400/maia/api/system/activity'
unset maia_token
```

## Frontend handoff

Under **User management**, add an administrator-only submenu **Attività recente** (Recent activity), not **Logged-in users**. The API stays at `/api/system/activity`; the menu location does not affect it. Show distinct users in the server's `windowMinutes`, other active users and their details (only if those fields are present and well-formed), in-flight requests, last authenticated activity (or “none observed since startup”), and `observedSince`. Format timestamps in the user's local time. A manual Refresh button is sufficient. Report endpoint failures as unavailable, not as zeros, and do not change login, logout, session handling, or Vocabo.
