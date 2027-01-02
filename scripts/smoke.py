"""Exercise a local release. Live demo queries require an explicit flag."""
import argparse
import json
import time
from urllib.request import Request, urlopen

parser = argparse.ArgumentParser()
parser.add_argument("--port", type=int, default=8090)
parser.add_argument("--allow-osv", action="store_true", help="Submit the public jdbc-demo coordinates to OSV")
args = parser.parse_args()
base = f"http://127.0.0.1:{args.port}"


def request(path, body=None):
    payload = json.dumps(body).encode() if body is not None else None
    req = Request(base + "/api/v1" + path, payload, {"Content-Type": "application/json"})
    with urlopen(req, timeout=10) as response:
        return json.load(response)


def check(condition, message):
    if not condition:
        raise SystemExit(message)


with urlopen(base, timeout=10) as page:
    check(b'BlastRadius' in page.read(), "Dashboard missing")
check(request("/health")["status"] == "UP", "Liveness failed")
check(isinstance(request("/scans?size=1"), list), "History failed")
print("Dashboard, API and database responded")
if args.allow_osv:
    scan = request("/scans", {"project": "jdbc-demo", "allowOsv": True})
    path = "/scans/" + scan["id"]
    for _ in range(90):
        state = request(path)["status"]
        if state not in ("QUEUED", "RUNNING"):
            break
        time.sleep(1)
    check(state == "PARTIAL", f"Expected partial coverage, got {state}")
    report = request(path + "/report")
    check(report["scanId"] == scan["id"], "Wrong snapshot")
    check(len(report["dependencies"]["nodes"]) == 3, "Expected the project and two dependencies")
    check(len(report["lookups"]) == 2 and not report["assessment"]["incompleteLookups"],
          "Check OSV connectivity, proxy and trusted certificates")
    risks = report["assessment"]["ranked"]
    check(any(r["finding"]["key"]["target"]["name"] == "org.postgresql:postgresql" for r in risks),
          "OSV returned no driver advisory. Review the live fixture.")
    check(all(r["finding"]["classification"] == "UNKNOWN" for r in risks),
          "Expected unknown reachability without reviewed mappings")
    print(f"Verified report {scan['id']} with {len(risks)} live findings")
