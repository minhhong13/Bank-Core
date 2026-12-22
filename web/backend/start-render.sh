#!/bin/sh
set -eu

# Allow a staged deployment with Oracle entirely unconfigured. The API remains
# fail-closed until the operator supplies the complete cloud configuration.
if [ -z "${TS_AUTHKEY:-}" ] && [ -z "${ORACLE_HOST:-}" ] && \
   [ -z "${ORACLE_PASSWORD:-}" ] && [ -z "${ORACLE_SOCKS_HOST:-}" ]; then
  exec java -jar /app/app.jar
fi

: "${TS_AUTHKEY:?Missing TS_AUTHKEY}"
: "${ORACLE_SOCKS_HOST:?Missing ORACLE_SOCKS_HOST}"
: "${ORACLE_HOST:?Missing ORACLE_HOST}"
: "${ORACLE_PASSWORD:?Missing ORACLE_PASSWORD}"

mkdir -p /tmp/tailscale
tailscaled --tun=userspace-networking \
  --socks5-server=127.0.0.1:1055 --state=mem: \
  --socket=/tmp/tailscale/tailscaled.sock &
ts_pid=$!
i=0
while [ ! -S /tmp/tailscale/tailscaled.sock ]; do
  kill -0 "$ts_pid" || exit 1
  i=$((i + 1))
  [ "$i" -lt 30 ] || exit 1
  sleep 1
done

tailscale --socket=/tmp/tailscale/tailscaled.sock up \
  --auth-key="$TS_AUTHKEY" --hostname=bankcore-render --accept-dns=false
unset TS_AUTHKEY
exec java -jar /app/app.jar
