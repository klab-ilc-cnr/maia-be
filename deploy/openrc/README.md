# Maia logging on Alpine/OpenRC

`logback-spring.xml` is an optional external configuration. Adding the example to the repository does not change existing deployments. Test on dev before installing it in production.

## Install on dev

For the existing `maia-vocabo-dev` service, `install-dev-audit.sh` is a manual helper to install the new jar and configuration together. It refuses other hosts and existing logging overrides, backs up the jar and properties, and prints the backup directory. Run it as root with the staged jar and XML paths. It attempts to roll back on a command failure; if OpenRC reports success but the application fails during asynchronous startup, stop `maia`, restore both backed-up files (using `cp -p`), remove the newly installed `/opt/maia-be/logback-spring.xml`, and start `maia` again. Do not use the helper on production.

To install only the configuration yourself after the matching jar is deployed:

1. Install `logback-spring.xml` as `/opt/maia-be/logback-spring.xml`, readable by `maia` but writable only by deployment administrators.
2. Make sure `/opt/maia-be/logs` and `/opt/maia-be/logs/archive` are writable by `maia`. Create `/opt/maia-be/logs/audit` and `/opt/maia-be/logs/audit/archive` owned by `maia`, with mode `0700` (or a dedicated group and mode `0750` if another agent must collect these logs). Check access rights on existing files and backups too. Do not place the audit directory under a web server document root.
3. Add this to `/opt/maia-be/maia.properties` and remove any redundant `logging.file.name` or `logging.file.path` setting. The optional banner setting keeps startup output quieter.

   ```properties
   logging.config=file:/opt/maia-be/logback-spring.xml
   maia.logging.directory=/opt/maia-be/logs
   # Optional: use Italian local time in logs and for daily rotation.
   maia.logging.time-zone=Europe/Rome
   spring.main.banner-mode=off
   ```

4. Keep OpenRC's stdout/stderr capture for JVM and early startup diagnostics. Prefer absolute paths in the service script:

   ```sh
   output_log="/opt/maia-be/logs/out.log"
   error_log="/opt/maia-be/logs/err.log"
   ```

   OpenRC distinguishes streams, not log levels. There is no console appender in this Logback config, so ordinary application and audit events should no longer be duplicated into `out.log`. Do not delete historical files as part of this change: retain, archive, or rotate `out.log` and `err.log` separately under the operations policy. If external rotation is added for these OpenRC streams, verify that it works with the service's open file descriptors; do not apply an external rotator to the files already managed by Logback.
5. Restart the **dev** OpenRC service and check that a login writes only to `logs/audit/authentication-audit.log` and that a known upstream error writes to `logs/application.log`. Check that `out.log` is no longer growing with ordinary events. To roll back, remove `logging.config` and restart.

## Rotation

Both logs rotate by date and by file size; archives are compressed. The time zone used for timestamps and for daily rotation is UTC by default. With `maia.logging.time-zone=Europe/Rome`, timestamps include `+01:00` or `+02:00` and daily rotation follows Rome midnight. This setting does not change the application's time zone or existing log entries. The defaults below are examples: set retention and access according to the instance policy before production rollout. The size caps apply to archives, not to the current active files.

| Property | Default |
|---|---|
| `maia.logging.max-file-size` | `20MB` |
| `maia.logging.application-history-days` | `14` |
| `maia.logging.application-total-size` | `500MB` |
| `maia.logging.audit-history-days` | `30` |
| `maia.logging.audit-total-size` | `200MB` |

For a local check, pass `--logging.config=file:/absolute/path/to/deploy/openrc/logback-spring.xml`, `--maia.logging.directory=/path/to/private/temp/logs`, and `--maia.logging.max-file-size=1KB`. Use an isolated instance, generate some audit and application events, and verify that both archive directories contain `.gz` files. Remove the test size override before deploying. This configuration has no effect on HTTP responses or frontend settings.
