#!/usr/bin/env bash
set -euo pipefail

config=$(mktemp -d)
trap 'rm -rf "$config"' EXIT
kcadm() {
    /opt/keycloak/bin/kcadm.sh "$@" --config "$config/kcadm.config"
}

ready=false
for attempt in $(seq 1 90); do
    if kcadm config credentials --server http://keycloak:8080 --realm master \
        --user admin --password "$KEYCLOAK_ADMIN_PASSWORD" >/dev/null 2>&1; then
        ready=true
        break
    fi
    sleep 2
done

if [[ "$ready" != true ]]; then
    echo "Keycloak admin login failed" >&2
    exit 1
fi

client_id=$(kcadm get clients -r lab -q clientId=user-service-admin --fields id --format csv --noquotes | tail -n 1)
if [[ ! "$client_id" =~ ^[0-9a-fA-F-]{36}$ ]]; then
    client_id=$(kcadm create clients -r lab -i \
        -s clientId=user-service-admin -s enabled=true -s protocol=openid-connect \
        -s publicClient=false -s serviceAccountsEnabled=true \
        -s standardFlowEnabled=false -s directAccessGrantsEnabled=false \
        -s "secret=$KEYCLOAK_USER_SERVICE_SECRET")
else
    kcadm update "clients/$client_id" -r lab \
        -s enabled=true -s publicClient=false -s serviceAccountsEnabled=true \
        -s standardFlowEnabled=false -s directAccessGrantsEnabled=false \
        -s "secret=$KEYCLOAK_USER_SERVICE_SECRET"
fi

kcadm add-roles -r lab --uusername service-account-user-service-admin \
    --cclientid realm-management --rolename manage-users

# Reconcile roles on both fresh and already imported realms.
for role in USER ADMIN; do
    if ! kcadm get "roles/$role" -r lab >/dev/null 2>&1; then
        kcadm create roles -r lab -s "name=$role"
    fi
done

# Only USER is inherited by new and existing holders of the realm default role.
kcadm add-roles -r lab --rname default-roles-lab --rolename USER
echo "Keycloak user-service service account and application roles configured"
