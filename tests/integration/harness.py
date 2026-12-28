"""Reusable Docker and HTTP helpers for integration tests against built images.

A test submits a service image to ``DockerStack`` (plus Redis, mounted Git repositories
or whatever a service needs) and talks to it only through published HTTP ports and logs.
"""

from __future__ import annotations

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
from dataclasses import dataclass
from pathlib import Path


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


def make_tree_readable(path: Path) -> None:
    if os.name != "nt":
        for entry in [path, *path.rglob("*")]:
            os.chmod(entry, 0o755 if entry.is_dir() else 0o644)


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
            "user.name=integration",
            "-c",
            "user.email=integration@example.com",
            "commit",
            "-q",
            "-m",
            "integration test fixture",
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
class RunningContainer:
    name: str
    base_url: str | None = None

    def logs(self) -> str:
        result = subprocess.run(
            ["docker", "logs", self.name],
            capture_output=True,
            text=True,
            timeout=30,
        )
        return result.stdout + result.stderr

    def request(self, path: str, *, method: str = "GET") -> tuple[int, str]:
        if self.base_url is None:
            raise RuntimeError(f"Container {self.name} has no published HTTP port")
        return http_request(self.base_url + path, method=method)

    def wait_ready(self, path: str = "/q/health/ready", timeout: int = 120) -> None:
        deadline = time.monotonic() + timeout
        last_error = "no response yet"
        while time.monotonic() < deadline:
            try:
                status, _ = self.request(path)
                if status == 200:
                    return
                last_error = f"HTTP {status}"
            except OSError as error:
                last_error = str(error)
            time.sleep(1)
        raise RuntimeError(
            f"Container {self.name} did not become ready ({last_error}). Logs:\n{self.logs()}"
        )

    def stop(self) -> None:
        subprocess.run(
            ["docker", "rm", "-f", "-v", self.name], capture_output=True, text=True, timeout=60
        )


class DockerStack:
    """Owns an isolated Docker network, temporary fixtures and containers for one test."""

    def __init__(self, prefix: str = "colly-it"):
        self.prefix = prefix
        self.network = f"{prefix}-{uuid.uuid4().hex[:8]}"
        self.work_dir = Path(tempfile.mkdtemp(prefix=f"{prefix}-"))
        self._containers: list[RunningContainer] = []
        self._redis: RunningContainer | None = None
        try:
            run(["docker", "network", "create", self.network], timeout=60)
        except BaseException:
            remove_tree(self.work_dir)
            raise

    def start_redis(
        self, *, alias: str = "redis", image: str = "redis:7-alpine"
    ) -> RunningContainer:
        if self._redis is not None:
            return self._redis
        container = self.start_container(
            image,
            alias=alias,
            ready_path=None,
            visible_name="redis",
        )
        deadline = time.monotonic() + 60
        while time.monotonic() < deadline:
            ping = subprocess.run(
                ["docker", "exec", container.name, "redis-cli", "ping"],
                capture_output=True,
                text=True,
                timeout=30,
            )
            if ping.returncode == 0 and "PONG" in ping.stdout:
                self._redis = container
                return container
            time.sleep(1)
        raise RuntimeError(f"Redis did not become ready. Logs:\n{container.logs()}")

    def start_container(
        self,
        image: str,
        *,
        alias: str | None = None,
        env: dict[str, str] | None = None,
        ports: list[int] | None = None,
        volumes: list[tuple[Path, str, str]] | None = None,
        read_only: bool = False,
        tmpfs: list[str] | None = None,
        ready_path: str | None = "/q/health/ready",
        ready_timeout: int = 120,
        visible_name: str | None = None,
    ) -> RunningContainer:
        suffix = uuid.uuid4().hex[:8]
        name = f"{self.prefix}-{visible_name or 'service'}-{suffix}"
        args = ["docker", "run", "-d", "--name", name, "--network", self.network]
        if alias:
            args += ["--network-alias", alias]
        if read_only:
            args += ["--read-only"]
        for mount in tmpfs or []:
            args += ["--tmpfs", mount]
        for host_path, container_path, mode in volumes or []:
            args += ["-v", f"{host_path}:{container_path}:{mode}"]
        published: list[tuple[int, int]] = []
        for container_port in ports or []:
            host_port = free_port()
            args += ["-p", f"127.0.0.1:{host_port}:{container_port}"]
            published.append((container_port, host_port))
        for key, value in (env or {}).items():
            args += ["-e", f"{key}={value}"]
        args.append(image)

        base_url = None
        if published:
            port = next(
                (host for container_port, host in published if container_port == 8081),
                published[0][1],
            )
            base_url = f"http://127.0.0.1:{port}"
        container = RunningContainer(name=name, base_url=base_url)
        # Registered before the start: docker leaves a container behind when it cannot start it
        self._containers.append(container)
        run(args, timeout=120)
        if ready_path:
            container.wait_ready(ready_path, timeout=ready_timeout)
        return container

    def stop(self) -> None:
        for container in reversed(self._containers):
            container.stop()
        self._containers.clear()
        self._redis = None
        subprocess.run(
            ["docker", "network", "rm", self.network], capture_output=True, text=True, timeout=60
        )
        remove_tree(self.work_dir)
