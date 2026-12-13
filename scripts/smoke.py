#!/usr/bin/env python3
"""Verify order success, idempotency and compensation without Bash."""

import argparse
import json
import os
import subprocess
import time
import urllib.error
import urllib.request
import uuid


BASE = os.environ.get("BASE_URL", "http://localhost:28080").rstrip("/")


def call(path, method="GET", body=None, token=None, key=None, expected=200):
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
    try:
        with urllib.request.urlopen(request, timeout=35) as response:
            if response.status != expected:
                raise RuntimeError(f"{method} {path}: expected {expected}, got {response.status}")
            payload = response.read()
            return json.loads(payload) if payload else None
    except urllib.error.HTTPError as error:
        if error.code != expected:
            raise RuntimeError(f"{method} {path}: expected {expected}, got {error.code}") from None
        return None


def wait_for_token():
    for _ in range(90):
        try:
            token = call("/api/users/login", "POST", {"username": "learner", "password": "learner"})["access_token"]
            call("/api/products/2", token=token)
            return token
        except (OSError, ValueError, KeyError, RuntimeError):
            time.sleep(2)
    raise RuntimeError("Gateway or login did not become ready")


def order(token, key, decline):
    return call("/api/orders", "POST", {
        "productId": 2,
        "quantity": 1,
        "simulateDecline": decline,
    }, token=token, key=key, expected=202)["orderId"]


def wait_status(token, order_id, expected):
    actual = None
    for _ in range(120):
        actual = call(f"/api/orders/{order_id}", token=token)["status"]
        if actual == expected:
            print(f"{order_id} -> {actual}")
            return
        time.sleep(1)
    raise RuntimeError(f"Expected {expected}; got {actual}")


def docker(*args, capture=False):
    return subprocess.run(["docker", "compose", *args], check=True, text=True, capture_output=capture)


def sql(database, statement):
    return docker("exec", "-T", f"{database}-db", "psql", "-U", "lab", "-d", f"{database}db",
                  "-v", "ON_ERROR_STOP=1", "-Atc", statement, capture=True).stdout.strip()


def recovery_test():
    token = wait_for_token()
    key = f"recovery-{uuid.uuid4().hex}"
    docker("stop", "kafka")
    try:
        order_id = order(token, key, False)
        if call(f"/api/orders/{order_id}", token=token)["status"] != "PENDING":
            raise RuntimeError("Order must be pending during Kafka outage")
    finally:
        docker("start", "kafka")
    wait_status(token, order_id, "CONFIRMED")
    stock = call("/api/products/2/stock", token=token)["stock"]

    # Disposable test database only: simulate loss of order-side progress, not a second payment.
    order_id = str(uuid.UUID(order_id))
    sql("order", f"update orders set status='PENDING', status_updated_at=now()-interval '10 minutes' "
                 f"where id='{order_id}'; update order_view set status='PENDING' where id='{order_id}'")
    wait_status(token, order_id, "CONFIRMED")
    if call("/api/products/2/stock", token=token)["stock"] != stock:
        raise RuntimeError("Saga recovery reserved stock twice")
    if sql("payment", f"select count(*) from payments where order_id='{order_id}'") != "1":
        raise RuntimeError("Saga recovery duplicated payment")
    print("Recovery OK: Kafka outage and stalled saga replay")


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
    username = f"owner-{uuid.uuid4().hex[:20]}"
    registered = call("/api/users/register", "POST", {
        "username": username,
        "email": f"{username}@example.invalid",
        "firstName": "Ownership",
        "lastName": "Smoke",
        "password": "OwnershipTest123!",
    }, expected=201)
    other = registered["access_token"]
    try:
        call(f"/api/orders/{order_id}", token=other, expected=404)
        call(f"/api/payments/{order_id}", token=other, expected=404)
        call(f"/api/payments/{order_id}", token=token)
        call(f"/api/orders/{order_id}", expected=401)
        another = order(other, key, False)
        if another == order_id:
            raise RuntimeError("Idempotency key leaked across owners")
        wait_status(other, another, "CONFIRMED")
        call(f"/api/orders/{another}", token=token, expected=404)
        call(f"/api/payments/{another}", token=token, expected=404)
        call("/api/orders", "POST", {
            "productId": 2, "quantity": 2, "simulateDecline": False,
        }, token=other, key=key, expected=409)
    finally:
        call("/api/users/me", "DELETE", token=other, expected=204)
    print("Smoke OK: success, idempotency, compensation and cross-user ownership")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--recovery", action="store_true", help="Fault injection on disposable CI database only")
    args = parser.parse_args()
    if args.recovery:
        recovery_test()
    else:
        main()
