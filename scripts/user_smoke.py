#!/usr/bin/env python3
"""Exercise the public registration and authenticated profile API through the Gateway."""

import json
import os
import secrets
import subprocess
import time
import urllib.error
import urllib.request


BASE = os.environ.get("BASE_URL", "http://localhost:28080").rstrip("/")
USERS = f"{BASE}/api/users"


def call(url, method="GET", body=None, token=None, expected=200):
    headers = {"Accept": "application/json"}
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    if token:
        headers["Authorization"] = f"Bearer {token}"
    request = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=35) as response:
            status, payload = response.status, response.read()
    except urllib.error.HTTPError as error:
        status, payload = error.code, error.read()
    if status != expected:
        raise RuntimeError(f"{method} {url}: expected {expected}, got {status}")
    return json.loads(payload) if payload and expected < 300 else None


def login(user, expected=200):
    return call(f"{USERS}/login", "POST", {
        "username": user["username"],
        "password": user["password"],
    }, expected=expected)


def check_tokens(response):
    require(response.get("access_token") and response.get("refresh_token"), "Missing tokens")
    require(response.get("token_type", "").lower() == "bearer", "Expected bearer token")
    require(response.get("expires_in", 0) > 0, "Invalid access token expiry")
    require("password" not in response, "Password must not be returned")


def sql(query):
    result = subprocess.run(
        ["docker", "compose", "exec", "-T", "user-db", "psql", "-U", "lab", "-d", "userdb",
         "-At", "-v", "ON_ERROR_STOP=1", "-c", query],
        check=True,
        capture_output=True,
        text=True,
    )
    return result.stdout.strip()


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def main():
    last_error = None
    for _ in range(90):
        try:
            call(f"{USERS}/me", expected=401)
            # A validation error confirms the registration route and user-service are reachable.
            call(f"{USERS}/register", "POST", {}, expected=400)
            call(f"{USERS}/login", "POST", {}, expected=400)
            call(f"{USERS}/refresh", "POST", {}, expected=400)
            break
        except (OSError, RuntimeError) as error:
            last_error = error
            time.sleep(2)
    else:
        raise RuntimeError(f"User service did not become ready: {last_error}")

    username = f"api-{secrets.token_hex(8)}"
    user = {
        "username": username,
        "email": f"{username}@example.invalid",
        "firstName": "Api",
        "lastName": "Smoke",
        "password": secrets.token_urlsafe(24) + "aA1!",
    }
    registered = call(f"{USERS}/register", "POST", user, expected=201)
    check_tokens(registered)
    profile = {key: registered[key] for key in ("id", "username", "email", "displayName")}
    require(profile["username"] == username, "Unexpected registration response")
    require(call(f"{USERS}/me", token=registered["access_token"]) == profile, "Registration token unusable")
    call(f"{USERS}/register", "POST", user, expected=409)

    logged_in = login(user)
    check_tokens(logged_in)
    login({**user, "password": "WrongPassword123!"}, expected=401)
    refreshed = call(f"{USERS}/refresh", "POST", {"refresh_token": logged_in["refresh_token"]})
    check_tokens(refreshed)
    call(f"{USERS}/refresh", "POST", {"refresh_token": "invalid-token"}, expected=401)
    token = refreshed["access_token"]
    me = call(f"{USERS}/me", token=token)
    require(me == profile, "Registration and profile differ")
    updated = call(f"{USERS}/me", "PUT", {"displayName": "Updated profile"}, token=token)
    require(updated["displayName"] == "Updated profile", "Profile update failed")
    require(call(f"{USERS}/me", token=token) == updated, "Profile update not persisted")
    require(sql(f"select id from users where username='{username}'") == profile["id"], "User DB identity mismatch")
    require(sql("select count(*) from information_schema.columns where table_name='users' "
                "and column_name like '%password%'") == "0", "Unexpected password column")
    call(f"{USERS}/me", "DELETE", token=token, expected=204)
    call(f"{USERS}/me", token=token, expected=401)
    login(user, expected=401)
    call(f"{USERS}/refresh", "POST", {"refresh_token": refreshed["refresh_token"]}, expected=401)
    require(sql(f"select count(*) from users where username='{username}'") == "0", "Deleted profile still exists")
    print("User service smoke OK: registration tokens, login, refresh, duplicate, profile, DB and deletion")


if __name__ == "__main__":
    main()
