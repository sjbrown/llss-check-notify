#!/usr/bin/env python3
"""Remove secrets and guest details from a HAR capture of the staff portal.

    python3 redact_har.py capture.har

Writes capture.redacted.har next to the input. The input isn't changed and
nothing is sent over the network. Needs Python 3.8 or later, nothing else.

It keeps only what is known to be safe and hides the rest, so a field nobody
expected is hidden too. The same hidden value always gets the same label, such
as [REDACTED-state-1], so a value can still be followed from one request to
the next.
"""
import base64
import html
import json
import re
import sys
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import parse_qsl, quote, quote_plus, urlsplit

API = "api.mtnhub.io"
AUTH = "mtnhub.us.auth0.com"
PORTAL = "staffportal.mtnhub.io"

# Not content-length: on the login request it gives away the password’s length.
SAFE_HEADERS = set("""
accept accept-encoding accept-language age allow alt-svc cache-control
connection content-encoding content-language content-type date
expires host last-modified origin pragma retry-after server strict-transport-security
te transfer-encoding upgrade-insecure-requests user-agent vary via
x-powered-by x-ratelimit-limit x-ratelimit-remaining x-ratelimit-reset
""".split())
SAFE_HEADER_PREFIXES = ("access-control-", "sec-fetch-")
URL_HEADERS = {"location", "referer"}

# URL parameters, login form fields and Auth0 JSON fields that may be shown.
SAFE_AUTH_FIELDS = set("""
action audience client_id code_challenge_method error error_description
expires_in grant_type iss prompt redirect_uri response_mode response_type
scope token_type
""".split())

# Fields in the calendar API's JSON that may be shown.
SAFE_API_FIELDS = set("""
__typename booleanValue code column end fieldName from id integerValue label
line listValue message name operationName path primaryColor query start status
stringValue to
""".split())
# Inside these, names and free text describe a person.
PEOPLE = {"participants", "person", "user", "employee", "instructor", "guest"}
PERSONAL_IN_PEOPLE = {"name", "label", "stringValue", "message"}

JWT = re.compile(r"eyJ[\w-]{5,}\.[\w-]+(?:\.[\w-]*)?")
EMAIL = re.compile(r"[\w.+-]+(?:@|%40)[\w-]+(?:\.[\w-]+)+")
PLACEHOLDER = re.compile(r"\[REDACTED[^\]]*\]")
MIN_SEARCH_LENGTH = 8  # shorter values, such as "true", are hidden only in place


class LoginPage(HTMLParser):
    """Collects the parts of a login page the app has to recognize."""

    def __init__(self):
        super().__init__()
        self.inputs, self.errors, self.captcha, self.forms = [], [], [], 0

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag == "form":
            self.forms += 1
        if tag in ("input", "button") and attrs.get("name"):
            self.inputs.append(f"{attrs['name']} ({attrs.get('type') or 'text'})")
        if attrs.get("data-error-code"):
            self.errors.append(attrs["data-error-code"])
        if "data-captcha-sitekey" in attrs or "data-captcha-provider" in attrs:
            self.captcha.append(attrs.get("data-captcha-provider") or "unknown")


class Redactor:
    def __init__(self):
        self.labels = {}        # hidden value -> its label
        self.counts = {}
        self.search = set()     # hidden values to look for everywhere
        self.employee_ids = set()
        self.kept_text = set()  # free text the user should look over

    def hide(self, value, kind, search=None):
        value = str(value)
        if not value:
            return value
        if value not in self.labels:
            self.counts[kind] = self.counts.get(kind, 0) + 1
            self.labels[value] = f"[REDACTED-{kind}-{self.counts[kind]}{lifetime(value)}]"
        if search or (search is None and len(value) >= MIN_SEARCH_LENGTH):
            self.search.add(value)
        return self.labels[value]

    # URLs, headers and forms

    def pairs(self, pairs):
        out = []
        for name, value in pairs:
            if name in SAFE_AUTH_FIELDS:
                out.append((name, value))
            else:
                always = name in ("password", "username") or None
                out.append((name, self.hide(value, name, always)))
        return out

    def form(self, text):
        pairs = self.pairs(parse_qsl(text, keep_blank_values=True))
        return "&".join(f"{name}={value}" for name, value in pairs)

    def url(self, url):
        parts = urlsplit(url)
        out = f"{parts.scheme}://{parts.netloc.rpartition('@')[2]}" if parts.netloc else ""
        out += parts.path
        if parts.query:
            out += "?" + self.form(parts.query)
        if parts.fragment:
            out += "#" + self.form(parts.fragment)
        return out

    def header(self, name, value):
        key = name.lower()
        if key in URL_HEADERS:
            return self.url(value)
        if key == "authorization":
            scheme, _, token = value.partition(" ")
            return f"{scheme} {self.hide(token, 'token')}" if token else self.hide(value, "token")
        if key == "cookie":
            return "; ".join(self.cookie(part) for part in value.split(";"))
        if key == "set-cookie":
            return "\n".join(self.set_cookie(line) for line in value.split("\n"))
        if key in SAFE_HEADERS or key.startswith(SAFE_HEADER_PREFIXES):
            return value
        return self.hide(value, "header", False)

    def cookie(self, part):
        name, _, value = part.strip().partition("=")
        return f"{name}={self.hide(value, 'cookie')}"

    def set_cookie(self, line):
        first, *attributes = line.split(";")
        return ";".join([self.cookie(first), *attributes])

    def headers(self, headers):
        return [{"name": h["name"], "value": self.header(h["name"], h["value"])} for h in headers]

    # Bodies

    def auth_json(self, data, key=""):
        if isinstance(data, dict):
            return {k: self.auth_json(v, k) for k, v in data.items()}
        if isinstance(data, list):
            return [self.auth_json(v, key) for v in data]
        if data is None or isinstance(data, bool) or key in SAFE_AUTH_FIELDS:
            return data
        return self.hide(data, key or "value")

    def api_json(self, data, key="", in_person=False):
        if isinstance(data, dict):
            return {k: self.api_json(v, k, in_person or k in PEOPLE) for k, v in data.items()}
        if isinstance(data, list):
            return [self.api_json(v, key, in_person) for v in data]
        if data is None or isinstance(data, bool):
            return data
        if str(data) in self.employee_ids:
            return self.hide(data, "employee-id", False)
        if key not in SAFE_API_FIELDS or (in_person and key in PERSONAL_IN_PEOPLE):
            return self.hide(data, key or "value", False)
        if key in ("label", "name", "stringValue", "listValue", "message"):
            self.kept_text.add(str(data))
        return data

    def find_employee_ids(self, data, parent=""):
        if isinstance(data, dict):
            for key, value in data.items():
                if isinstance(value, (str, int)) and not isinstance(value, bool) and (
                    key == "employeeId" or (key == "id" and parent == "employeesFromUser")
                ):
                    self.employee_ids.add(str(value))
                else:
                    self.find_employee_ids(value, key)
        elif isinstance(data, list):
            for value in data:
                self.find_employee_ids(value, parent)

    def body(self, text, mime, host):
        if not text:
            return ""
        data = parse_json(text)
        if data is not None and host in (API, AUTH):
            clean = self.api_json(data) if host == API else self.auth_json(data)
            return json.dumps(clean, ensure_ascii=False)
        if "x-www-form-urlencoded" in mime:
            return self.form(text)
        if "html" in mime and host == AUTH:
            page = LoginPage()
            page.feed(text)
            return (f"[HTML removed. forms: {page.forms}; fields: {page.inputs}; "
                    f"error codes: {page.errors}; captcha: {page.captcha}]")
        return f"[body removed: {len(text)} characters]"

    # The whole capture

    def entry(self, entry):
        request, response = entry["request"], entry["response"]
        host = urlsplit(request["url"]).hostname
        content = response.get("content") or {}
        out = {
            "startedDateTime": entry.get("startedDateTime"),
            "time": entry.get("time"),
            "request": {
                "method": request["method"],
                "url": self.url(request["url"]),
                "httpVersion": request.get("httpVersion"),
                "headers": self.headers(request.get("headers", [])),
            },
            "response": {
                "status": response.get("status"),
                "statusText": response.get("statusText"),
                "httpVersion": response.get("httpVersion"),
                "headers": self.headers(response.get("headers", [])),
                "redirectURL": self.url(response.get("redirectURL") or ""),
                "content": {
                    "mimeType": content.get("mimeType"),
                    "size": content.get("size"),
                    "text": self.body(content_text(content), content.get("mimeType") or "", host),
                },
            },
        }
        post = request.get("postData")
        if post:
            mime = post.get("mimeType") or ""
            text = post_text(post)
            # Firefox can leave the type out, so recognize a form by its shape.
            if not mime and parse_json(text) is None and "=" in text:
                mime = "application/x-www-form-urlencoded"
            out["request"]["postData"] = {"mimeType": mime, "text": self.body(text, mime, host)}
        return out

    def run(self, har):
        entries = [e for e in har["log"]["entries"] if wanted(e)]
        for entry in entries:
            for text in (post_text(entry["request"].get("postData") or {}),
                         content_text(entry["response"].get("content") or {})):
                self.find_employee_ids(parse_json(text))
        clean = [self.entry(e) for e in entries]
        self.build_search()
        clean = walk(clean, self.scrub)
        walk(clean, self.check)
        self.kept_text = {self.scrub(text) for text in self.kept_text}
        return {"log": {"version": "1.2", "creator": {"name": "redact_har.py", "version": "1"},
                        "entries": clean}}

    def build_search(self):
        """Prepare the second pass, which looks for hidden values everywhere."""
        self.forms = {}
        for value in self.search:
            for form in {value, quote(value), quote(value, safe=""), quote_plus(value),
                         html.escape(value), json.dumps(value)[1:-1],
                         base64.b64encode(value.encode()).decode()}:
                self.forms[form] = self.labels[value]
        longest_first = sorted(self.forms, key=len, reverse=True)
        self.pattern = re.compile("|".join(map(re.escape, longest_first))) if longest_first else None

    def scrub(self, text):
        # Labels already in the text are skipped, so they can't be damaged.
        out, last = [], 0
        for label in PLACEHOLDER.finditer(text):
            out += [self.scrub_part(text[last:label.start()]), label.group()]
            last = label.end()
        return "".join(out + [self.scrub_part(text[last:])])

    def scrub_part(self, text):
        if self.pattern:
            text = self.pattern.sub(lambda m: self.forms[m.group()], text)
        text = JWT.sub(lambda m: self.hide(m.group(), "token", False), text)
        return EMAIL.sub("[REDACTED-email]", text)

    def check(self, text):
        rest = PLACEHOLDER.sub("\0", text)
        if (self.pattern and self.pattern.search(rest)) or JWT.search(rest) or EMAIL.search(rest):
            sys.exit("Stopped: a secret was still present after redaction. Nothing was written.")
        return text


def lifetime(value):
    """How long a token lasts, which is safe to show and needed by the design."""
    try:
        payload = value.split(".")[1]
        claims = json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4)))
        return f" lasts {int(claims['exp']) - int(claims['iat'])}s"
    except (IndexError, KeyError, ValueError, TypeError):
        return ""


def parse_json(text):
    try:
        data = json.loads(text)
    except ValueError:
        return None
    return data if isinstance(data, (dict, list)) else None


def content_text(content):
    text = content.get("text") or ""
    if content.get("encoding") == "base64":
        return base64.b64decode(text).decode("utf-8", "replace")
    return text


def post_text(post):
    if post.get("text"):
        return post["text"]
    return "&".join(f"{quote_plus(p['name'])}={quote_plus(p.get('value') or '')}"
                    for p in post.get("params") or [])


def wanted(entry):
    """Keep login, API and page requests. Drop scripts, images and other sites."""
    host = urlsplit(entry["request"]["url"]).hostname
    mime = (entry["response"].get("content") or {}).get("mimeType") or ""
    return host in (API, AUTH) or (host == PORTAL and "html" in mime)


def walk(data, change):
    if isinstance(data, dict):
        return {k: walk(v, change) for k, v in data.items()}
    if isinstance(data, list):
        return [walk(v, change) for v in data]
    return change(data) if isinstance(data, str) else data


def checklist(entries):
    """Which of the captures listed in DESIGN.md are present."""
    def has(host, in_request="", in_response="", path="", status=None):
        for e in entries:
            url = urlsplit(e["request"]["url"])
            if (url.hostname == host and path in url.path
                    and in_request in e["request"].get("postData", {}).get("text", "")
                    and in_response in e["response"]["content"]["text"]
                    and status in (None, e["response"]["status"])):
                return True
        return False
    return [
        ("Token response", has(AUTH, path="/oauth/token", in_response="expires_in")),
        ("Successful login", has(AUTH, path="/u/login", in_request="password=", status=302)),
        ("Employee ID", has(API, "EmployeesFromUser", "employeesFromUser")),
        ("Calendar request and response", has(API, "AvailabilitiesAndShifts", "shiftsOfEmployee")),
        ("A day with no work", has(API, "AvailabilitiesAndShifts", '"shiftsOfEmployee": []')),
    ]


def main():
    if len(sys.argv) != 2:
        sys.exit("Usage: python3 redact_har.py capture.har")
    source = Path(sys.argv[1])
    try:
        har = json.loads(source.read_text(encoding="utf-8-sig"))
        total = len(har["log"]["entries"])
    except (OSError, ValueError, KeyError, TypeError) as error:
        sys.exit(f"Can't read {source} as a HAR file: {error}")

    redactor = Redactor()
    clean = redactor.run(har)
    target = source.with_suffix(".redacted.har")
    target.write_text(json.dumps(clean, indent=1, ensure_ascii=False), encoding="utf-8")

    entries = clean["log"]["entries"]
    print(f"Wrote {target}")
    print(f"Kept {len(entries)} of {total} requests, hid {len(redactor.labels)} different values.\n")
    print("Found in this capture:")
    for name, found in checklist(entries):
        print(f"  {'yes' if found else 'NO '}  {name}")
    if redactor.kept_text:
        print("\nThis text was kept. Check that none of it names a guest:")
        for text in sorted(redactor.kept_text):
            print(f"  {text}")


if __name__ == "__main__":
    main()
