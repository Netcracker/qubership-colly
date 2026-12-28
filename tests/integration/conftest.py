from __future__ import annotations

import pytest

from harness import DockerStack


@pytest.fixture
def docker_stack():
    stack = DockerStack()
    try:
        yield stack
    finally:
        stack.stop()
