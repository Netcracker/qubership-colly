from __future__ import annotations

import os
from pathlib import Path

import pytest

from harness import make_tree_readable, prepare_bare_repo
from inventory_service.service import InventoryService

FIXTURES = Path(__file__).resolve().parents[1] / "fixtures" / "inventory-service"
DEFAULT_IMAGE = "qubership-colly/envgene-inventory-service:integration"

CLASSIC_AGE_KEY = (
    "AGE-SECRET-KEY-1CLHWD90XWV3L23WDYVJ5TSC3HU3MEAFJ5W75YTEHMHRAEP8LH2VSYZVP3J"  # gitleaks:allow
)
POST_QUANTUM_AGE_KEY = "AGE-SECRET-KEY-PQ-1JAUL2XLZRXFE4WSSNSNSPCQGPHEMFSU2DTGAK6NKN7Q73WFSZX8QCV3JJG"  # gitleaks:allow
NOT_A_RECIPIENT_AGE_KEY = (
    "AGE-SECRET-KEY-1KY72ZVJ4RC0KT3XYQWRLLC0T5F7Z0SMWNNNFVP3AQ8VGW4CSF6KQGV0VUJ"  # gitleaks:allow
)


@pytest.fixture
def age_keys():
    return {
        "classic": CLASSIC_AGE_KEY,
        "post_quantum": POST_QUANTUM_AGE_KEY,
        "not_a_recipient": NOT_A_RECIPIENT_AGE_KEY,
    }


@pytest.fixture
def inventory_service_factory(docker_stack):
    image = os.environ.get("INVENTORY_IMAGE", DEFAULT_IMAGE)

    def start(*, age_keys: str | None = CLASSIC_AGE_KEY) -> InventoryService:
        git_root = docker_stack.work_dir / "git"
        if not git_root.exists():
            git_root.mkdir()
            prepare_bare_repo(FIXTURES / "project", git_root / "project.git")
            prepare_bare_repo(FIXTURES / "encrypted-instance", git_root / "encrypted-instance.git")
            make_tree_readable(git_root)

        docker_stack.start_redis()
        env = {
            "QUARKUS_HTTP_PORT": "8081",
            "QUARKUS_REDIS_HOSTS": "redis://redis:6379",
            "QUARKUS_OIDC_TENANT_ENABLED": "false",
            "QUARKUS_HTTP_AUTH_PERMISSION_AUTHENTICATED_POLICY": "permit",
            "COLLY_EIS_PROJECT_REPO_URL": "file:///git/project.git",
        }
        if age_keys is not None:
            env["COLLY_EIS_SOPS_AGE_KEYS"] = age_keys
        container = docker_stack.start_container(
            image,
            alias="inventory",
            env=env,
            ports=[8081],
            volumes=[(git_root, "/git", "ro")],
            read_only=True,
            tmpfs=["/tmp:rw,size=256m,mode=1777"],
            visible_name="inventory",
        )
        return InventoryService(container)

    return start
