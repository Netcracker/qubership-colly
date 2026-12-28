"""Black-box functional tests for the built envgene-inventory-service image.

The service container runs with its real `sops` and `yq` binaries from the image,
Redis as a separate container, and Git repositories mounted read-only under /git.
The test talks to the container only through Docker and HTTP.
"""

from __future__ import annotations

import json
import os
import shutil
import socket
import stat
import subprocess
import tempfile
import time
import urllib.error
import urllib.request
import uuid
from dataclasses import dataclass, field
from pathlib import Path

import pytest

FIXTURES = Path(__file__).resolve().parent / "fixtures"
DEFAULT_IMAGE = "qubership-colly/envgene-inventory-service:functional"
CLASSIC_AGE_KEY = (
    "AGE-SECRET-KEY-1CLHWD90XWV3L23WDYVJ5TSC3HU3MEAFJ5W75YTEHMHRAEP8LH2VSYZVP3J"  # gitleaks:allow
)
POST_QUANTUM_AGE_KEY = "AGE-SECRET-KEY-PQ-1JAUL2XLZRXFE4WSSNSNSPCQGPHEMFSU2DTGAK6NKN7Q73WFSZX8QCV3JJG"  # gitleaks:allow
NOT_A_RECIPIENT_AGE_KEY = (
    "AGE-SECRET-KEY-1KY72ZVJ4RC0KT3XYQWRLLC0T5F7Z0SMWNNNFVP3AQ8VGW4CSF6KQGV0VUJ"  # gitleaks:allow
)


def run(command: list[str], *, timeout: int = 120) -> subprocess.CompletedProcess:
    result = subprocess.run(command, capture_output=True, text=True, timeout=timeout)
    if result.returncode != 0:
        raise RuntimeError(
            f"Command failed ({result.returncode}): {' '.join(command)}\n"
            f"stdout:\n{result.stdout}\nstderr:\n{result.stderr}"
        )
    return result


def remove_tree(path: Path) -> None:
    def make_writable_and_retry(function, filename, _exc_info):
        try:
            os.chmod(filename, stat.S_IWRITE)
            function(filename)
        except OSError:
            pass

    if path.exists():
        shutil.rmtree(path, onerror=make_writable_and_retry)


def free_port() -> int:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return int(sock.getsockname()[1])


def prepare_bare_repo(source: Path, destination: Path) -> None:
    work = destination.parent / f"{destination.name}-work"
    shutil.copytree(source, work)
    run(["git", "-C", str(work), "init", "-q", "-b", "main"])
    run(["git", "-C", str(work), "add", "-A"])
    run(
        [
            "git",
            "-C",
            str(work),
            "-c",
            "user.name=functional",
            "-c",
            "user.email=functional@example.com",
            "commit",
            "-q",
            "-m",
            "functional test fixture",
        ]
    )
    run(["git", "clone", "-q", "--bare", str(work), str(destination)])
    remove_tree(work)


def http_request(url: str, *, method: str = "GET", timeout: int = 10) -> tuple[int, str]:
    request = urllib.request.Request(url, method=method, data=b"" if method == "POST" else None)
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return response.status, response.read().decode("utf-8")
    except urllib.error.HTTPError as error:
        return error.code, error.read().decode("utf-8")


@dataclass
class RunningStack:
    image: str
    base_url: str
    service_name: str
    redis_name: str
    network: str
    work_dir: Path
    _stopped: bool = field(default=False, init=False)

    def logs(self) -> str:
        result = subprocess.run(
            ["docker", "logs", self.service_name],
            capture_output=True,
            text=True,
            timeout=30,
        )
        return result.stdout + result.stderr

    def request(self, path: str, *, method: str = "GET") -> tuple[int, str]:
        return http_request(self.base_url + path, method=method)

    def wait_ready(self, timeout: int = 120) -> None:
        deadline = time.monotonic() + timeout
        last_error = "no response yet"
        while time.monotonic() < deadline:
            try:
                status, _ = self.request("/q/health/ready")
                if status == 200:
                    return
                last_error = f"HTTP {status}"
            except OSError as error:
                last_error = str(error)
            time.sleep(1)
        raise RuntimeError(f"Service did not become ready ({last_error}). Logs:\n{self.logs()}")

    def sync(self) -> None:
        status, body = self.request("/colly/v2/inventory-service/manual-sync", method="POST")
        assert status == 204, f"manual-sync failed: HTTP {status}\n{body}\nLogs:\n{self.logs()}"

    def cluster_infos(self) -> list[dict]:
        status, body = self.request("/colly/v2/inventory-service/internal/cluster-infos")
        assert status == 200, f"cluster-infos failed: HTTP {status}\n{body}\nLogs:\n{self.logs()}"
        return json.loads(body)

    def stop(self) -> None:
        if self._stopped:
            return
        self._stopped = True
        for name in (self.service_name, self.redis_name):
            subprocess.run(["docker", "rm", "-f", name], capture_output=True, text=True, timeout=60)
        subprocess.run(
            ["docker", "network", "rm", self.network], capture_output=True, text=True, timeout=60
        )
        remove_tree(self.work_dir)


def start_stack(*, age_keys: str | None, image: str) -> RunningStack:
    run(["docker", "image", "inspect", image], timeout=30)
    suffix = uuid.uuid4().hex[:8]
    network = f"colly-functional-{suffix}"
    redis_name = f"colly-functional-redis-{suffix}"
    service_name = f"colly-functional-inventory-{suffix}"
    work_dir = Path(tempfile.mkdtemp(prefix="colly-functional-"))
    git_root = work_dir / "git"
    git_root.mkdir()
    prepare_bare_repo(FIXTURES / "project", git_root / "project.git")
    prepare_bare_repo(FIXTURES / "encrypted-instance", git_root / "encrypted-instance.git")
    if os.name != "nt":
        for path in [git_root, *git_root.rglob("*")]:
            os.chmod(path, 0o755 if path.is_dir() else 0o644)

    run(["docker", "network", "create", network], timeout=60)
    stack = RunningStack(
        image=image,
        base_url="",
        service_name=service_name,
        redis_name=redis_name,
        network=network,
        work_dir=work_dir,
    )
    try:
        run(
            [
                "docker",
                "run",
                "-d",
                "--name",
                redis_name,
                "--network",
                network,
                "--network-alias",
                "redis",
                "redis:7-alpine",
            ],
            timeout=120,
        )
        deadline = time.monotonic() + 60
        while time.monotonic() < deadline:
            ping = subprocess.run(
                ["docker", "exec", redis_name, "redis-cli", "ping"],
                capture_output=True,
                text=True,
                timeout=30,
            )
            if ping.returncode == 0 and "PONG" in ping.stdout:
                break
            time.sleep(1)
        else:
            raise RuntimeError("Redis did not become ready")

        port = free_port()
        env_args = [
            "-e",
            "QUARKUS_HTTP_PORT=8081",
            "-e",
            "QUARKUS_REDIS_HOSTS=redis://redis:6379",
            "-e",
            "QUARKUS_OIDC_TENANT_ENABLED=false",
            "-e",
            "QUARKUS_HTTP_AUTH_PERMISSION_AUTHENTICATED_POLICY=permit",
            "-e",
            "COLLY_EIS_PROJECT_REPO_URL=file:///git/project.git",
        ]
        if age_keys is not None:
            env_args += ["-e", f"COLLY_EIS_SOPS_AGE_KEYS={age_keys}"]
        run(
            [
                "docker",
                "run",
                "-d",
                "--name",
                service_name,
                "--network",
                network,
                "--network-alias",
                "inventory",
                "--read-only",
                "--tmpfs",
                "/tmp:rw,size=256m,mode=1777",
                "-v",
                f"{git_root}:/git:ro",
                "-p",
                f"127.0.0.1:{port}:8081",
                *env_args,
                image,
            ],
            timeout=120,
        )
        stack.base_url = f"http://127.0.0.1:{port}"
        stack.wait_ready()
        return stack
    except BaseException:
        stack.stop()
        raise


@pytest.fixture
def age_keys():
    return {
        "classic": CLASSIC_AGE_KEY,
        "post_quantum": POST_QUANTUM_AGE_KEY,
        "not_a_recipient": NOT_A_RECIPIENT_AGE_KEY,
    }


@pytest.fixture
def stack_factory():
    image = os.environ.get("FUNCTIONAL_IMAGE", DEFAULT_IMAGE)
    started: list[RunningStack] = []

    def factory(*, age_keys: str | None = CLASSIC_AGE_KEY) -> RunningStack:
        stack = start_stack(age_keys=age_keys, image=image)
        started.append(stack)
        return stack

    yield factory
    for stack in started:
        stack.stop()
