#!/bin/sh
# Run manually as root on maia-vocabo-dev, with the two staged files as arguments.
set -eu

if [ "$(hostname)" != maia-vocabo-dev ] || [ "$(id -u)" != 0 ] || [ "$#" -ne 2 ]; then
    printf 'Usage (root on maia-vocabo-dev only): %s /path/to/maia.jar /path/to/logback-spring.xml\n' "$0" >&2
    exit 1
fi

jar=$1
config=$2
app=/opt/maia-be
properties=$app/maia.properties
logback=$app/logback-spring.xml

if [ ! -s "$jar" ] || [ ! -s "$config" ]; then
    printf 'Missing or empty staged files.\n' >&2
    exit 1
fi

if [ -e "$logback" ] || grep -Eq '^[[:space:]]*(logging\.(config|file\.(name|path))|maia\.logging\.directory)([[:space:]]|[=:])' "$properties"; then
    printf 'Existing logging configuration found. Review and merge it manually.\n' >&2
    exit 1
fi

rc-service maia status
umask 077
backup=$(mktemp -d "$app/audit-deploy-backup.XXXXXXXX")
cp -p "$app/maia.jar" "$properties" "$backup/"
printf 'Backup: %s\n' "$backup"

install -d -m 0750 -o maia -g maia "$app/logs/archive"
install -d -m 0700 -o maia -g maia "$app/logs/audit" "$app/logs/audit/archive"

rc-service maia stop
rollback_on_failure() {
    result=$?
    trap - EXIT
    if [ "$result" -ne 0 ]; then
        printf 'Installation failed. Restoring files from %s\n' "$backup" >&2
        rc-service maia stop || true
        cp -p "$backup/maia.jar" "$app/maia.jar"
        cp -p "$backup/maia.properties" "$properties"
        rm -f "$logback"
        rc-service maia start
    fi
    exit "$result"
}
trap rollback_on_failure EXIT

install -m 0644 -o maia -g maia "$jar" "$app/maia.jar"
install -m 0640 -o root -g maia "$config" "$logback"
printf '\nlogging.config=file:/opt/maia-be/logback-spring.xml\n' >> "$properties"
rc-service maia start

printf 'Service start requested. Verify startup in %s/logs/application.log and check the dev frontend.\n' "$app"
