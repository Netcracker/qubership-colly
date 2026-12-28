from __future__ import annotations

import json

from harness import RunningContainer


class InventoryService:
    """HTTP client for the envgene-inventory-service container."""

    def __init__(self, container: RunningContainer):
        self.container = container

    def logs(self) -> str:
        return self.container.logs()

    def request(self, path: str, *, method: str = "GET") -> tuple[int, str]:
        return self.container.request(path, method=method)

    def stop(self) -> None:
        self.container.stop()

    def sync(self) -> None:
        status, body = self.request("/colly/v2/inventory-service/manual-sync", method="POST")
        assert status == 204, f"manual-sync failed: HTTP {status}\n{body}\nLogs:\n{self.logs()}"

    def cluster_infos(self) -> list[dict]:
        status, body = self.request("/colly/v2/inventory-service/internal/cluster-infos")
        assert status == 200, f"cluster-infos failed: HTTP {status}\n{body}\nLogs:\n{self.logs()}"
        return json.loads(body)
