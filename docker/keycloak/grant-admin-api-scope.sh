#!/bin/bash
# Gives the kc-admin-api client scope to the backend service client.
#
# Keycloak 26.8 accepts Admin REST API tokens only with the audience that
# this scope adds. The realm file gives it to new realms, but the realm
# import skips a realm that exists already, so this runs on every start.
# It is safe to run again: adding a scope that is there changes nothing.
set -euo pipefail

kcadm=/opt/keycloak/bin/kcadm.sh
realm=wrp-registry
client=wrp-registration-service
scope=kc-admin-api

# Wait for Keycloak; the first start can take a minute.
for attempt in $(seq 1 60); do
  if "$kcadm" config credentials --server "$KEYCLOAK_URL" --realm master \
    --user "$KEYCLOAK_ADMIN" --password "$KEYCLOAK_ADMIN_PASSWORD" >/dev/null 2>&1; then
    break
  fi
  if [ "$attempt" -eq 60 ]; then
    echo "Could not sign in to Keycloak at $KEYCLOAK_URL as $KEYCLOAK_ADMIN" >&2
    exit 1
  fi
  sleep 5
done

client_id=$("$kcadm" get clients -r "$realm" -q clientId="$client" --fields id --format csv --noquotes)
scope_id=$("$kcadm" get client-scopes -r "$realm" --fields id,name --format csv --noquotes |
  grep ",$scope\$" | cut -d, -f1)

if [ -z "$client_id" ] || [ -z "$scope_id" ]; then
  echo "Realm $realm has no client $client or no client scope $scope" >&2
  exit 1
fi

"$kcadm" update "clients/$client_id/default-client-scopes/$scope_id" -r "$realm"
echo "Client $client has the $scope client scope"
