#!/usr/bin/env python3
"""Portable Docker/Keycloak CLI for local configuration; no host shell required."""

import argparse
import json
import subprocess
import time
import uuid
from contextlib import contextmanager
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
KCADM = "/opt/keycloak/bin/kcadm.sh"


def compose(*args, capture=False, check=True):
    return subprocess.run(
        ["docker", "compose", *args],
        cwd=ROOT,
        check=check,
        capture_output=capture,
        text=True,
        shell=False,
    )


@contextmanager
def keycloak_admin():
    # Read the resolved Compose environment; do not print credentials.
    config = json.loads(compose("config", "--format", "json", capture=True).stdout)
    env = config["services"]["keycloak"]["environment"]
    path = f"/tmp/lab-kcadm-{uuid.uuid4().hex}.config"

    def cli(*args, check=True):
        return compose("exec", "-T", "keycloak", KCADM, *args, "--config", path,
                       capture=True, check=check)

    try:
        for _ in range(90):
            login = cli(
                "config", "credentials", "--server", "http://localhost:8080",
                "--realm", "master", "--user", env["KC_BOOTSTRAP_ADMIN_USERNAME"],
                "--password", env["KC_BOOTSTRAP_ADMIN_PASSWORD"], check=False,
            )
            if login.returncode == 0:
                break
            time.sleep(2)
        else:
            raise RuntimeError("Keycloak admin login failed; check container status and admin credentials")
        yield cli, env
    finally:
        compose("exec", "-T", "keycloak", "rm", "-f", path, capture=True, check=False)


def configure_keycloak():
    with keycloak_admin() as (cli, env):
        for role in ("USER", "ADMIN"):
            if cli("get", f"roles/{role}", "-r", "lab", check=False).returncode:
                cli("create", "roles", "-r", "lab", "-s", f"name={role}")
        cli("add-roles", "-r", "lab", "--rname", "default-roles-lab", "--rolename", "USER")

        clients = json.loads(cli("get", "clients", "-r", "lab", "-q", "clientId=user-service-admin").stdout)
        settings = (
            "-s", "enabled=true", "-s", "protocol=openid-connect", "-s", "publicClient=false",
            "-s", "serviceAccountsEnabled=true", "-s", "standardFlowEnabled=false",
            "-s", "directAccessGrantsEnabled=false", "-s", f"secret={env['KEYCLOAK_USER_SERVICE_SECRET']}",
        )
        if clients:
            cli("update", f"clients/{clients[0]['id']}", "-r", "lab", *settings)
        else:
            cli("create", "clients", "-r", "lab", "-s", "clientId=user-service-admin", *settings)
        cli("add-roles", "-r", "lab", "--uusername", "service-account-user-service-admin",
            "--cclientid", "realm-management", "--rolename", "manage-users")
    print("Keycloak configuration OK (USER, ADMIN, service account)")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("configure-keycloak", help="Apply missing settings to an existing realm")
    for command in ("grant-admin", "revoke-admin"):
        role = commands.add_parser(command, help=f"{command} for an existing lab user")
        role.add_argument("username")
    start = commands.add_parser("start", help="Start and reconcile the local lab without deleting volumes")
    start.add_argument("--no-build", action="store_true", help="Use existing application images")
    args = parser.parse_args()

    if args.command in ("grant-admin", "revoke-admin"):
        with keycloak_admin() as (admin, _):
            action = "add-roles" if args.command == "grant-admin" else "remove-roles"
            admin(action, "-r", "lab", "--uusername", args.username, "--rolename", "ADMIN")
        print("ADMIN role updated; obtain a new token.")
        return

    if args.command == "start":
        compose("up", "-d", "keycloak")
    configure_keycloak()
    if args.command == "start":
        compose("up", "-d", "--no-build" if args.no_build else "--build", "--remove-orphans")


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError:
        # CLI arguments can contain secrets; do not print the exception's command line.
        raise SystemExit("Docker/Keycloak CLI command failed. Check the container logs.") from None
