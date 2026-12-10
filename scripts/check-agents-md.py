#!/usr/bin/env python3
"""Check that AGENTS.md, and the docs it sends agents to, still match the repository.

Static checks (the default, a few seconds):
  - every relative Markdown link in AGENTS.md, README.md, runbooks/*.md and
    .factory/skills/*/SKILL.md points at an existing file or directory;
  - every repo path in those files' code spans and code blocks exists. <service> is expanded to each
    service; build output (target/), absolute paths and patterns such as NN-name are not checked;
  - every `make` command in AGENTS.md's sh blocks names a real target (checked with make -n).

--run also executes every command in AGENTS.md's sh blocks for one service (default loan-service,
which needs no secrets): placeholders become that service, make commands without SERVICE= get it
added, and `make run` is started, polled on /actuator/health until it reports UP, then stopped.

Usage: scripts/check-agents-md.py [--run] [--service <service>]
"""
import argparse
import json
import os
import re
import signal
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
AGENTS = ROOT / "AGENTS.md"
SERVICES = sorted(p.parent.name for p in ROOT.glob("*-service/pom.xml"))
PLACEHOLDERS = ("<service>", "<name>")
# Make targets that accept SERVICE=; --run scopes them to one service to keep CI fast.
SCOPED_TARGETS = {"build", "test", "all", "format", "lint"}
# Build output, shell expansions, globs and filename patterns are not repo paths to check.
NOT_PATHS = ("target/", "$", "*", "NN-")
FENCE = re.compile(r"^```(\w*)\n(.*?)^```", re.M | re.S)
INLINE = re.compile(r"`([^`\n]+)`")
LINK = re.compile(r"\[[^\]]*\]\(([^)\s]+)\)")
TOKEN = re.compile(r"[\w.<>@/-]+")


def doc_files():
    files = [AGENTS, ROOT / "README.md"]
    files += sorted((ROOT / "runbooks").glob("*.md"))
    files += sorted((ROOT / ".factory" / "skills").glob("*/SKILL.md"))
    return [f for f in files if f.exists()]


def rel(path):
    return path.relative_to(ROOT)


def check_links(doc, text):
    errors = []
    for target in LINK.findall(FENCE.sub("", text)):
        if re.match(r"^(https?:|mailto:|#)", target) or "<" in target:
            continue
        path = (doc.parent / target.split("#", 1)[0]).resolve()
        if not path.exists():
            errors.append(f"{rel(doc)}: broken link ({target})")
    return errors


def code_text(text):
    blocks = [body for _, body in FENCE.findall(text)]
    return blocks + INLINE.findall(FENCE.sub("", text))


def check_paths(doc, text):
    top_level = set(os.listdir(ROOT)) | {"<service>"}
    errors = []
    for code in code_text(text):
        for token in TOKEN.findall(code):
            token = token[2:] if token.startswith("./") else token
            if "/" not in token or token.startswith("/") or any(p in token for p in NOT_PATHS):
                continue
            if token.split("/", 1)[0] not in top_level:
                continue
            for path in {token.replace("<service>", svc) for svc in SERVICES}:
                if "<" not in path and not (ROOT / path).exists():
                    errors.append(f"{rel(doc)}: missing path {path}")
    return errors


def documented_commands():
    """Command lines from AGENTS.md's sh blocks, without trailing comments."""
    commands = []
    for lang, body in FENCE.findall(AGENTS.read_text()):
        if lang not in ("sh", "bash", "shell", ""):
            continue
        for line in body.splitlines():
            line = re.sub(r"\s+#.*$", "", line).strip()
            if line and not line.startswith("#") and line not in commands:
                commands.append(line)
    return commands


def for_service(command, service):
    for placeholder in PLACEHOLDERS:
        command = command.replace(placeholder, service)
    return command.replace("<jdk>", java_version(service))


def java_version(service):
    pom = (ROOT / service / "pom.xml").read_text()
    return re.search(r"<java.version>(\d+)</java.version>", pom).group(1)


def check_make_targets(commands, service):
    errors = []
    for command in commands:
        if not command.startswith("make "):
            continue
        cmd = for_service(command, service)
        result = subprocess.run(
            cmd.replace("make ", "make -n ", 1),
            shell=True,
            cwd=ROOT,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.PIPE,
            universal_newlines=True,
        )
        if result.returncode != 0:
            errors.append(f"AGENTS.md: `{command}` is not a valid make command: {result.stderr.strip()}")
    return errors


def service_port(service):
    yml = (ROOT / service / "src" / "main" / "resources" / "application.yml").read_text()
    return int(re.search(r"^server:\s*\n\s+port:\s*(\d+)", yml, re.M).group(1))


def health_status(port):
    try:
        with urllib.request.urlopen(f"http://127.0.0.1:{port}/actuator/health", timeout=2) as resp:
            return json.load(resp).get("status")
    except (OSError, ValueError):
        return None


def run_service(cmd, service, timeout=600):
    """Start `make run`, wait for /actuator/health to report UP, then stop it."""
    port = service_port(service)
    proc = subprocess.Popen(cmd, shell=True, cwd=ROOT, start_new_session=True)
    try:
        deadline = time.time() + timeout
        while time.time() < deadline:
            if proc.poll() is not None:
                return f"`{cmd}` exited with {proc.returncode} before {service} was healthy"
            if health_status(port) == "UP":
                print(f"==> {service} is UP on :{port}", flush=True)
                return None
            time.sleep(2)
        return f"`{cmd}`: {service} was not healthy on :{port} within {timeout}s"
    finally:
        if proc.poll() is None:
            os.killpg(proc.pid, signal.SIGTERM)
            try:
                proc.wait(timeout=30)
            except subprocess.TimeoutExpired:
                os.killpg(proc.pid, signal.SIGKILL)
                proc.wait()


def run_commands(commands, service):
    errors = []
    for command in commands:
        cmd = for_service(command, service)
        words = cmd.split()
        if words[0] == "make" and "SERVICE=" not in cmd and SCOPED_TARGETS & set(words[1:]):
            cmd += f" SERVICE={service}"
        print(f"==> $ {cmd}", flush=True)
        if words[0] == "make" and "run" in words[1:]:
            error = run_service(cmd, service)
        else:
            code = subprocess.run(cmd, shell=True, cwd=ROOT).returncode
            error = f"`{cmd}` exited with {code}" if code else None
        if error:
            errors.append(f"AGENTS.md: {error}")
    return errors


def main():
    parser = argparse.ArgumentParser(description=__doc__.strip().splitlines()[0])
    parser.add_argument("--run", action="store_true", help="also execute the documented commands")
    parser.add_argument("--service", default="loan-service", choices=SERVICES)
    args = parser.parse_args()
    if not AGENTS.exists():
        print("AGENTS.md is missing", file=sys.stderr)
        return 1

    errors = []
    docs = doc_files()
    for doc in docs:
        text = doc.read_text()
        errors += check_links(doc, text) + check_paths(doc, text)
    commands = documented_commands()
    errors += check_make_targets(commands, args.service)
    print(f"checked links and paths in {len(docs)} files and {len(commands)} AGENTS.md commands")
    if args.run and not errors:
        errors += run_commands(commands, args.service)

    for error in errors:
        print(f"FAIL {error}", file=sys.stderr)
    if errors:
        print(f"{len(errors)} problem(s): fix the docs or the code they describe", file=sys.stderr)
        return 1
    print("AGENTS.md checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
