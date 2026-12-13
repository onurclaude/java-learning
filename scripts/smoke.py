#!/usr/bin/env python3
"""Verify order success, idempotency and compensation without Bash."""

import json
import os
import time
import urllib.error
import urllib.request
import uuid


BASE = os.environ.get("BASE_URL", "http://localhost:28080").rstrip("/")


def call(path, method="GET", body=None, token=None, key=None):
    headers = {"Accept": "application/json"}
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    if token:
        headers["Authorization"] = f"Bearer {token}"
    if key:
        headers["Idempotency-Key"] = key
    request = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    with urllib.request.urlopen(request, timeout=35) as response:
        return json.load(response)


def wait_for_token():
    for _ in range(90):
        try:
            token = call("/api/users/login", "POST", {"username": "learner", "password": "learner"})["access_token"]
            call("/api/products/2", token=token)
            return token
        except (OSError, ValueError, KeyError):
            time.sleep(2)
    raise RuntimeError("Gateway or login did not become ready")


def order(token, key, decline):
    return call("/api/orders", "POST", {
        "productId": 2,
        "quantity": 1,
        "simulateDecline": decline,
    }, token=token, key=key)["orderId"]


def wait_status(token, order_id, expected):
    actual = None
    for _ in range(60):
        actual = call(f"/api/orders/{order_id}", token=token)["status"]
        if actual == expected:
            print(f"{order_id} -> {actual}")
            return
        time.sleep(1)
    raise RuntimeError(f"Expected {expected}; got {actual}")


def main():
    token = wait_for_token()
    key = f"smoke-{uuid.uuid4().hex}"
    order_id = order(token, key, False)
    if order_id != order(token, key, False):
        raise RuntimeError("Idempotency failed")
    wait_status(token, order_id, "CONFIRMED")
    before = call("/api/products/2/stock", token=token)["stock"]
    cancelled = order(token, f"{key}-decline", True)
    wait_status(token, cancelled, "CANCELLED")
    after = call("/api/products/2/stock", token=token)["stock"]
    if before != after:
        raise RuntimeError("Stock compensation failed")
    print("Smoke OK: success, idempotency, compensation")


if __name__ == "__main__":
    main()
