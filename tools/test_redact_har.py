"""Run with: python3 -m unittest discover tools   (all data here is invented)"""
import base64
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from urllib.parse import quote_plus

SCRIPT = Path(__file__).with_name("redact_har.py")


def jwt(**claims):
    part = lambda d: base64.urlsafe_b64encode(json.dumps(d).encode()).decode().rstrip("=")
    return f"{part({'alg': 'RS256'})}.{part(claims)}.c2lnbmF0dXJlLXZhbHVl"


PASSWORD = 'p&ss "w0rd"/é+'
USERNAME = "pat.example@example.com"
STATE = "hKFo2SBpbnZlbnRlZC1zdGF0ZQ"
CODE = "invented-auth-code-123"
ACCESS = jwt(iat=1000, exp=87400, sub="auth0|invented")
ID_TOKEN = jwt(iat=1000, exp=37000, email=USERNAME, name="Pat Example")
COOKIE = "s%3Ainvented-session-cookie-value"
SECRETS = [PASSWORD, quote_plus(PASSWORD), json.dumps(PASSWORD)[1:-1], USERNAME, quote_plus(USERNAME),
           STATE, CODE, ACCESS, ID_TOKEN, COOKIE, "verifier-abcdefgh", "Guesty", "McGuestface",
           "1990-01-02", "peanut allergy", "555-0100", "880011", "mystery-value", "surprise header", "98765"]


def entry(method, url, status=200, request_headers=(), response_headers=(), post=None, mime="", body=""):
    out = {
        "startedDateTime": "2026-12-27T07:00:00Z", "time": 5, "serverIPAddress": "192.0.2.1",
        "request": {"method": method, "url": url, "httpVersion": "HTTP/2",
                    "headers": [{"name": n, "value": v} for n, v in request_headers],
                    "cookies": [{"name": "auth0", "value": COOKIE}],
                    "queryString": [{"name": "state", "value": STATE}]},
        "response": {"status": status, "statusText": "", "httpVersion": "HTTP/2",
                     "headers": [{"name": n, "value": v} for n, v in response_headers],
                     "cookies": [], "redirectURL": dict(response_headers).get("Location", ""),
                     "content": {"mimeType": mime, "size": len(body), "text": body}},
    }
    if post is not None:
        out["request"]["postData"] = post
    return out


AUTH, API = "https://mtnhub.us.auth0.com", "https://api.mtnhub.io/"
JSON = "application/json"
GRAPHQL = [("Authorization", f"Bearer {ACCESS}"), ("X-Odd", "surprise header")]
LOGIN_PAGE = f"""<form method="POST"><input type="hidden" name="state" value="{STATE}">
<input name="username" value="{USERNAME}"><input type="password" name="password">
<span data-error-code="wrong-email-credentials"></span></form>"""

HAR = {"log": {"pages": [{"title": f"https://x/?code={CODE}"}], "entries": [
    entry("GET", "https://staffportal.mtnhub.io/main.js", mime="text/javascript", body="var a"),
    entry("GET", "https://elsewhere.example/track", mime=JSON, body=json.dumps({"u": USERNAME})),
    entry("POST", f"{AUTH}/u/login?state={STATE}", 400, [("Content-Length", "98765")],
          mime="text/html", body=LOGIN_PAGE,
          post={"mimeType": "application/x-www-form-urlencoded",
                "text": f"state={STATE}&username={quote_plus(USERNAME)}&password={quote_plus(PASSWORD)}"}),
    entry("POST", f"{AUTH}/u/login?state={STATE}", 302, [("Cookie", f"auth0={COOKIE}; short=true")],
          [("Location", f"/authorize/resume?state={STATE}"),
           ("Set-Cookie", f"auth0={COOKIE}; Max-Age=259200; HttpOnly")],
          post={"mimeType": "", "params": [{"name": "state", "value": STATE},
                {"name": "username", "value": USERNAME}, {"name": "password", "value": PASSWORD}]}),
    entry("GET", f"{AUTH}/authorize/resume?state={STATE}", 302, response_headers=[
        ("Location", f"https://staffportal.mtnhub.io?code={CODE}&state=abc")]),
    entry("POST", f"{AUTH}/oauth/token", mime=JSON,
          post={"mimeType": JSON, "text": json.dumps({"grant_type": "authorization_code", "code": CODE,
                                                       "code_verifier": "verifier-abcdefgh"})},
          body=json.dumps({"access_token": ACCESS, "id_token": ID_TOKEN, "expires_in": 86400,
                           "token_type": "Bearer", "odd": "mystery-value"})),
    entry("POST", API, 200, GRAPHQL, mime=JSON,
          post={"mimeType": JSON, "text": json.dumps({"operationName": "EmployeesFromUser"})},
          body=json.dumps({"data": {"employeesFromUser": [{"id": "880011"}]}})),
    entry("POST", API, 200, GRAPHQL, mime=JSON,
          post={"mimeType": JSON, "text": json.dumps({"operationName": "AvailabilitiesAndShifts",
                "variables": {"shiftInput": {"employeeId": "880011", "from": "2026-12-27T08:00:00Z"}}})},
          body=json.dumps({"data": {"shiftsOfEmployee": [{
              "id": "1001", "start": "2026-12-27T15:30:00Z", "label": "Stand-by Pay", "note": "555-0100",
              "activitysession": {
                  "participants": [{"person": {
                      "firstname": "Guesty", "lastname": "McGuestface", "birthday": "1990-01-02",
                      "activityprofiles": [{"fieldValues": [
                          {"fieldName": "Ski", "listValue": "1 - Never Ever"},
                          {"fieldName": "Notes", "stringValue": "peanut allergy"}]}]}}],
                  "group": {"id": "2001", "variant": {"name": "Adult Group Ski"},
                            "commissions": [{"id": "5", "instructor": {"id": "880011"}}]}}}]}})),
]}}


def run(har):
    with tempfile.TemporaryDirectory() as folder:
        source = Path(folder, "capture.har")
        source.write_text(json.dumps(har), encoding="utf-8")
        done = subprocess.run([sys.executable, str(SCRIPT), str(source)], capture_output=True, text=True)
        target = Path(folder, "capture.redacted.har")
        text = target.read_text(encoding="utf-8") if target.exists() else ""
        return done, text


class RedactHar(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.done, cls.text = run(HAR)
        assert cls.done.returncode == 0, cls.done.stderr
        cls.entries = json.loads(cls.text)["log"]["entries"]

    def test_no_secret_in_file_or_terminal(self):
        # Compare decoded strings as well, so JSON escaping can't hide a leak.
        decoded = "\n".join(strings(json.loads(self.text)))
        for secret in SECRETS:
            for place in (self.text, decoded, self.done.stdout):
                self.assertNotIn(secret, place)

    def test_drops_scripts_and_other_sites(self):
        self.assertEqual(len(self.entries), 6)

    def test_keeps_what_the_design_needs(self):
        for needed in ("expires_in\\\": 86400", "lasts 86400s", "Max-Age=259200", "wrong-email-credentials",
                       "password (password)", "Stand-by Pay", "Adult Group Ski", "1 - Never Ever",
                       "2026-12-27T15:30:00Z", "authorization_code"):
            self.assertIn(needed, self.text)

    def test_same_value_keeps_its_label(self):
        login, resume = self.entries[1], self.entries[2]
        label = login["request"]["url"].split("state=")[1]
        self.assertTrue(label.startswith("[REDACTED-state-"))
        self.assertIn(label, login["response"]["redirectURL"])
        self.assertIn(label, resume["request"]["url"])

    def test_checklist(self):
        for name in ("Token response", "Successful login", "Employee ID", "Calendar request and response"):
            self.assertIn(f"yes  {name}", self.done.stdout)
        self.assertIn("NO   A day with no work", self.done.stdout)

    def test_not_a_har(self):
        done, text = run({"hello": 1})
        self.assertNotEqual(done.returncode, 0)
        self.assertEqual(text, "")


def strings(data):
    if isinstance(data, dict):
        data = list(data.values())
    if isinstance(data, list):
        return [s for item in data for s in strings(item)]
    return [data] if isinstance(data, str) else []


if __name__ == "__main__":
    unittest.main()
