#!/bin/sh
set -eu

: "${AUTH_SERVICE_HOST:?Render nao definiu AUTH_SERVICE_HOST}"
: "${ESTOQUE_SERVICE_HOST:?Render nao definiu ESTOQUE_SERVICE_HOST}"

NGINX_DNS_RESOLVER=$(awk '$1 == "nameserver" { print $2; exit }' /etc/resolv.conf)
if [ -z "$NGINX_DNS_RESOLVER" ]; then
  echo "Nao foi possivel encontrar o DNS resolver do Render" >&2
  exit 1
fi
export NGINX_DNS_RESOLVER

envsubst '${AUTH_SERVICE_HOST} ${ESTOQUE_SERVICE_HOST} ${NGINX_DNS_RESOLVER}' \
  < /etc/nginx/templates/default.conf.template \
  > /etc/nginx/conf.d/default.conf

exec nginx -g 'daemon off;'
