# Audit logging and local checks

## Logs

- `maia.audit.authentication`: `login_succeeded` (internal user ID and the authenticated account's username, omitted if it contains unsafe characters), `login_rejected` (pseudonym of the exact submitted username and the stored username if the attempted name matches a known account and the stored name is safe to log), `login_error`, `token_renewal_failed`, and `logout_requested` (internal user ID). The IP comes from the servlet request, not from a header read by Maia. Behind Apache it may be the proxy's IP; configure client-IP forwarding only at a trusted proxy/container boundary.
- `maia.upstream`: `upstream_failure` records the destination, method, route pattern, status (if available), failure category and elapsed milliseconds. Known corpus, search and lexicon routes also get a fixed `operation` name and a more specific route template (e.g. `corpus_tree` and `/texto/user/{userId}/tree`). Unknown routes keep the MVC pattern, without logging raw paths, IDs or query strings. For errors that reach the controller advice, `upstream_error_response` records the HTTP `500` returned by Maia at `WARN` under the same request ID. An upstream `401` or `403` is distinguishable from a `5xx` even when Maia still responds with `500`. Both events include a human-readable `message` generated from fixed text, not from the remote error body.
- `maia.application`: `lexo_delete_rejected` for deletions blocked by existing annotations and `search_request_rejected` for unsupported search or co-occurrence modes and missing co-occurrence mode. These known rejections produce one `WARN` without a stack trace, query, entity ID or search term. Unexpected response-processing and database errors are not handled by this rule.
- These loggers use the application's normal logging output. IPs, usernames and pseudonyms are sensitive: restrict access and set a retention policy (for example, 30 days) in the log collector before enabling persistent collection. Keep HTTP client/framework logging below DEBUG verbosity (INFO or higher severity); wire/debug logging is not redacted by these loggers.
- If correlation across restarts/replicas is required, supply a random secret (at least 32 random bytes, e.g. encoded as hex) via external configuration as `maia.audit.username-key`. If omitted, a process-local random key is used. Do not share the key with the JWT signer or commit it.
- `POST /api/authentication/logout` accepts the current JWT as a Bearer header, with no body. It returns `204` and records `logout_requested` only when the JWT is valid and the user exists. Missing, expired or invalid tokens return `401` with no logout audit event. This endpoint is for audit only: a client must still clear its session locally; Maia does not revoke the token. An absent `logout_requested` does not imply an active session (e.g. expiry, closed tab, or failed notification). Login payloads rejected by MVC before reaching the controller are not included in these audit events.

## Frontend handoff

Existing clients do not need to change for the logging improvements. To emit the optional logout event, `maia-fe` should send `POST /api/authentication/logout` with the current Bearer on explicit **Esci**, after the workspace layout save and before clearing local credentials. Local logout must not depend on the response. Do not notify for idle expiry or tab close. The existing API error contracts and permissions on `/lexo/**` are unchanged. If a later change proposes `409` for deletion blocked by annotations or `400` for an invalid search mode, agree on both the status and error shape with `maia-fe` first, and check compatibility for other clients, including the public Vocabo frontend.

## Production log collection

Use stdout/stderr with a managed collector such as `journald` (when running under systemd), or configure rotated Logback files. Avoid keeping both as unbounded copies. For Alpine/OpenRC see [the optional configuration and rollout instructions](deploy/openrc/README.md). It separates the audit and application files; it is not applied automatically to any deploy.

## Tests

Run `./mvnw test` with JDK 21. The tests use local stubs; they need neither a tunnel nor a database.

For a read-only integration check, keep the SSH tunnel to the dev VM open (adapt host, user and key to your environment):

```sh
ssh -N -T -p 19022 -o ExitOnForwardFailure=yes \
  -L 127.0.0.1:17400:127.0.0.1:7400 \
  -L 127.0.0.1:18080:127.0.0.1:8080 \
  <user>@<ssh-host>
```

Override the following in a file **outside the repository** for the local Maia process:

```properties
server.address=127.0.0.1
server.port=19400
server.port-shutdown=19401
texto.url=https://127.0.0.1:17400/texto
lexo.url=http://127.0.0.1:18080/LexO-backend-maia-repo-localhost/service/
```

Also configure a dedicated local database (`spring.datasource.*`) and dev JWT key paths (`jwt.public-key`, `jwt.private-key`). To initialize a fresh local MySQL schema, set `spring.jpa.hibernate.ddl-auto=update` only in the local profile. Maia can create a default administrator on startup: keep it bound to loopback and do not point it at a shared or production database. The local signer must be trusted by the dev services for protected routes to work, and the username must resolve there. Do not copy a production private key. For the dev-only TexO certificate the existing client behavior is unchanged; it currently does not verify the certificate or hostname.

With JDK 21, build and run (assuming the rest of the local options above are in the private properties file):

```sh
./mvnw package
java -jar target/maia.jar \
  --spring.config.additional-location="file:$HOME/.config/maia/audit-local.properties" \
  --server.ssl.enabled=false
```

Disable inbound TLS only for the loopback-bound local instance; this does not change the HTTPS connection to TexO.

After login on local Maia (`/maia/api/authentication/authenticate`), check `/maia/texto/user/me` with the local token. Check `/maia/lexo/repository/namespaces` for basic routing; it is public and is not evidence that LexO accepts the JWT. Use a protected read to check JWT compatibility where available. Do not make writes to the remote services. If using Angular, point its dev proxy at local Maia for `/api`, `/texto` and `/lexo`.

### Smoke test results

With a dedicated local MySQL schema and a temporary local signing key, a bad login returned `401`, a valid login returned `200`, and `/maia/api/users/current` accepted the local JWT. The LexO namespaces route returned `200` through Maia and the tunnel. TexO returned `401` for the local token and Maia returned `500`; the two log records shared one request ID. As a control, opening Search in a browser session on Maia dev returned `200` for the five initialization GETs that had failed through local Maia: `/texto/user/me`, `/texto/user/home`, `/texto/user/tree`, `/texto/util/upos`, and `/texto/layer/list`. This control did not test a KWIC query. No keys were changed and neither upstream was written to in the smoke test. An authenticated success from the local instance against the shared dev services was not established.

### LexO compatibility

`/lexo/**` is not covered by Maia's JWT interceptor. On dev, `GET` requests to `repository/namespaces`, `data/languages`, and `statistics/lexicon/languages` returned `200` both without a bearer and with a synthetic invalid bearer, directly and through Maia. This does not establish how other routes, especially writes, are authorized. Some LexO mutations use GET; use only known read operations in smoke tests.

The public Vocabo frontend was observed calling Maia's `/lexo` routes (`data/dictionaryEntries`, `dictionary/authorDocuments`, `dictionary/sortingTree`). It sent `Authorization`, so these observations alone do not prove that the production routes require or validate a bearer. Treat Vocabo as a separate client when reviewing any change to authentication or HTTP responses. This logging branch does not add JWT requirements or change upstream error statuses.
