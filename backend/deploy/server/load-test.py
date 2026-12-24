#!/usr/bin/env python3
"""Small read-only load test (standard library only).

  python3 load-test.py https://HOST/api/social/posts/feed --users 50 --seconds 30

Set TOKEN in the environment to send "Authorization: Bearer ...". Only GET requests are made. Run it at a quiet
time, raise --users in steps (20, 50, 100, 200) and stop when errors appear or p95 passes about 1 second.
The server is shared, so watch its CPU and memory while this runs.
"""
import argparse, collections, os, threading, time, urllib.error, urllib.request

p = argparse.ArgumentParser()
p.add_argument("url")
p.add_argument("--users", type=int, default=20)
p.add_argument("--seconds", type=int, default=30)
a = p.parse_args()

headers = {"Authorization": "Bearer " + os.environ["TOKEN"]} if os.environ.get("TOKEN") else {}
times, results, lock = [], collections.Counter(), threading.Lock()
end = time.monotonic() + a.seconds


def user():
    while time.monotonic() < end:
        t = time.monotonic()
        try:
            with urllib.request.urlopen(urllib.request.Request(a.url, headers=headers), timeout=30) as r:
                r.read()
                status = r.status
        except urllib.error.HTTPError as e:
            status = e.code
        except Exception as e:
            status = type(e).__name__
        with lock:
            times.append(time.monotonic() - t)
            results[status] += 1


threads = [threading.Thread(target=user) for _ in range(a.users)]
[t.start() for t in threads]
[t.join() for t in threads]
times.sort()
pct = lambda q: times[min(len(times) - 1, int(len(times) * q))] * 1000
print(f"{a.users} users, {a.seconds}s: {len(times)} requests, {len(times) / a.seconds:.0f}/s")
print(f"p50 {pct(.5):.0f} ms   p95 {pct(.95):.0f} ms   p99 {pct(.99):.0f} ms   max {times[-1] * 1000:.0f} ms")
print("results:", dict(results))
