#!/usr/bin/env python3
"""Exercise Keycloak native registration and PostgreSQL persistence in the local lab."""

import argparse
import base64
import hashlib
import http.cookiejar
import json
import os
import secrets
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
from html.parser import HTMLParser


AUTH_URL = os.environ.get("AUTH_URL", "http://localhost:28180").rstrip("/")
BASE_URL = os.environ.get("BASE_URL", "http://localhost:28080").rstrip("/")
REALM_URL = f"{AUTH_URL}/realms/lab"
TOKEN_URL = f"{REALM_URL}/protocol/openid-connect/token"
CALLBACK = f"{REALM_URL}/account/"


class RegistrationPage(HTMLParser):
    def __init__(self):
        super().__init__()
        self.registration_link = None
        self.form_action = None
        self.hidden = {}
        self.in_registration_form = False

    def handle_starttag(self, tag, attributes):
        attrs = dict(attributes)
        if tag == "a" and "/login-actions/registration" in attrs.get("href", ""):
            self.registration_link = attrs["href"]
        if tag == "form" and attrs.get("id") == "kc-register-form":
            self.in_registration_form = True
            self.form_action = attrs.get("action")
        if tag == "input" and self.in_registration_form and attrs.get("type") == "hidden":
            if attrs.get("name"):
                self.hidden[attrs["name"]] = attrs.get("value", "")

    def handle_endtag(self, tag):
        if tag == "form":
            self.in_registration_form = False


class LocalBrowserCookiePolicy(http.cookiejar.DefaultCookiePolicy):
    def return_ok_secure(self, cookie, request):
        # Modern browsers treat loopback HTTP as trustworthy; urllib does not.
        # Allow this exception only for the explicitly local lab origin.
        url = urllib.parse.urlsplit(request.get_full_url())
        if cookie.secure and url.scheme == "http" and url.hostname in ("localhost", "127.0.0.1", "::1"):
            return True
        return super().return_ok_secure(cookie, request)


class CallbackCapture(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if newurl.split("?", 1)[0] == CALLBACK and "?" in newurl:
            return None
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def request_json(url, fields=None, token=None):
    data = urllib.parse.urlencode(fields).encode() if fields is not None else None
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    request = urllib.request.Request(url, data=data, headers=headers)
    with urllib.request.urlopen(request, timeout=15) as response:
        return json.load(response)


def wait_for_keycloak():
    for _ in range(90):
        try:
            discovery = request_json(f"{REALM_URL}/.well-known/openid-configuration")
            if discovery.get("issuer") == REALM_URL:
                return
        except (OSError, ValueError):
            pass
        time.sleep(2)
    raise RuntimeError("Keycloak realm did not become ready")


def register(username, password):
    cookies = http.cookiejar.CookieJar(policy=LocalBrowserCookiePolicy())
    browser = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cookies), CallbackCapture())
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip("=")
    state = secrets.token_urlsafe(24)
    params = {
        "client_id": "account-console",
        "response_type": "code",
        "response_mode": "query",
        "redirect_uri": CALLBACK,
        "scope": "openid",
        "state": state,
        "code_challenge": challenge,
        "code_challenge_method": "S256",
    }
    login_url = f"{REALM_URL}/protocol/openid-connect/auth?{urllib.parse.urlencode(params)}"
    with browser.open(login_url, timeout=15) as response:
        login_page = RegistrationPage()
        login_page.feed(response.read().decode())
        registration_url = urllib.parse.urljoin(response.url, login_page.registration_link or "")
    require(login_page.registration_link, "Keycloak login page has no registration link")

    with browser.open(registration_url, timeout=15) as response:
        page = RegistrationPage()
        page.feed(response.read().decode())
        action = urllib.parse.urljoin(response.url, page.form_action or "")
    require(page.form_action, "Keycloak native registration form not found")

    fields = {
        **page.hidden,
        "username": username,
        "firstName": "Smoke",
        "lastName": "Registration",
        "email": f"{username}@example.invalid",
        "password": password,
        "password-confirm": password,
    }
    try:
        with browser.open(action, data=urllib.parse.urlencode(fields).encode(), timeout=20):
            raise RuntimeError("Registration did not return an authorization code")
    except urllib.error.HTTPError as error:
        require(error.code in (302, 303), f"Registration failed: HTTP {error.code}")
        location = urllib.parse.urljoin(action, error.headers.get("Location", ""))
    require(location.split("?", 1)[0] == CALLBACK, "Registration callback mismatch")
    query = urllib.parse.parse_qs(urllib.parse.urlsplit(location).query)
    require(query.get("state") == [state] and query.get("code"), "Missing code or invalid state")
    tokens = request_json(TOKEN_URL, {
        "grant_type": "authorization_code",
        "client_id": "account-console",
        "redirect_uri": CALLBACK,
        "code": query["code"][0],
        "code_verifier": verifier,
    })
    return tokens["access_token"]


def login(username, password):
    return request_json(TOKEN_URL, {
        "client_id": "lab-cli",
        "grant_type": "password",
        "scope": "openid",
        "username": username,
        "password": password,
    })["access_token"]


def userinfo(token):
    return request_json(f"{REALM_URL}/protocol/openid-connect/userinfo", token=token)


def check_gateway(token):
    for _ in range(90):
        try:
            product = request_json(f"{BASE_URL}/api/products/2", token=token)
            require(product.get("id") == 2, "Unexpected product response")
            return
        except (OSError, ValueError):
            time.sleep(2)
    raise RuntimeError("Newly registered user could not access the Gateway")


def check_database(username, subject):
    # Username is generated locally from a fixed prefix and random hex.
    require(username.startswith("smoke-") and username[6:].isalnum(), "Invalid test username")
    query = (
        "SELECT u.id FROM user_entity u JOIN realm r ON r.id = u.realm_id "
        f"WHERE r.name = 'lab' AND u.username = '{username}'"
    )
    result = subprocess.run(
        ["docker", "compose", "exec", "-T", "keycloak-db", "psql", "-U", "keycloak", "-d", "keycloak",
         "-At", "-v", "ON_ERROR_STOP=1", "-c", query],
        check=True,
        capture_output=True,
        text=True,
    )
    require(result.stdout.strip() == subject, "Registered user not found in Keycloak PostgreSQL")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--recreate", action="store_true", help="Recreate Keycloak and verify account persistence")
    args = parser.parse_args()

    wait_for_keycloak()
    username = f"smoke-{secrets.token_hex(8)}"
    password = secrets.token_urlsafe(24) + "aA1!"
    browser_token = register(username, password)
    subject = userinfo(browser_token)["sub"]
    token = login(username, password)
    require(userinfo(token)["sub"] == subject, "New account login identity mismatch")
    check_gateway(token)
    check_database(username, subject)
    print("Keycloak registration OK: native form, PKCE, JWT, Gateway and PostgreSQL")

    if args.recreate:
        subprocess.run(
            ["docker", "compose", "up", "-d", "--force-recreate", "--no-deps", "keycloak"],
            check=True,
        )
        wait_for_keycloak()
        token = login(username, password)
        require(userinfo(token)["sub"] == subject, "User identity changed after Keycloak recreation")
        check_database(username, subject)
        check_gateway(token)
        print("Keycloak persistence OK: same user after container recreation")


if __name__ == "__main__":
    main()
