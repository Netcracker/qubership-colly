from __future__ import annotations

import pytest

EXPECTED_TOKEN = "some_token_for_test_cluster"
CLUSTER_NAMES = {"encrypted-cluster", "broken-creds-cluster", "changed-creds-cluster"}


def by_name(clusters: list[dict]) -> dict[str, dict]:
    return {cluster["name"]: cluster for cluster in clusters}


def assert_encrypted_cluster_decrypted(clusters: dict[str, dict]) -> None:
    assert set(clusters) == CLUSTER_NAMES
    assert clusters["encrypted-cluster"]["token"] == EXPECTED_TOKEN
    assert clusters["broken-creds-cluster"]["token"] == ""
    assert clusters["changed-creds-cluster"]["token"] == ""


def assert_all_tokens_empty(clusters: dict[str, dict]) -> None:
    assert set(clusters) == CLUSTER_NAMES
    for name in CLUSTER_NAMES:
        assert clusters[name]["token"] == "", f"{name}: token must be empty"


def test_post_quantum_age_key_decrypts_cluster(inventory_service_factory, age_keys):
    stack = inventory_service_factory(age_keys=age_keys["post_quantum"])

    stack.sync()

    assert_encrypted_cluster_decrypted(by_name(stack.cluster_infos()))
    assert "AGE-SECRET-KEY" not in stack.logs()


@pytest.mark.parametrize(
    "compose_keys",
    [
        lambda keys: keys["not_a_recipient"] + "\n" + keys["classic"],
        lambda keys: (
            "# created: 2026-01-01\n" + keys["classic"] + "\n\n" + keys["not_a_recipient"] + "\n"
        ),
    ],
    ids=["two-keys", "comment-and-two-keys"],
)
def test_several_age_keys_use_the_matching_one(inventory_service_factory, age_keys, compose_keys):
    stack = inventory_service_factory(age_keys=compose_keys(age_keys))

    stack.sync()

    assert_encrypted_cluster_decrypted(by_name(stack.cluster_infos()))
    assert "AGE-SECRET-KEY" not in stack.logs()


def test_wrong_age_key_leaves_tokens_empty_and_is_not_logged(inventory_service_factory, age_keys):
    wrong_key = age_keys["not_a_recipient"]
    stack = inventory_service_factory(age_keys=wrong_key)

    stack.sync()

    assert_all_tokens_empty(by_name(stack.cluster_infos()))
    logs = stack.logs()
    assert "did not match any of the recipients" in logs
    assert "AGE-SECRET-KEY" not in logs
    assert wrong_key not in logs


def test_malformed_age_key_leaves_tokens_empty_and_is_not_logged(inventory_service_factory, age_keys):
    classic_key = age_keys["classic"]
    malformed_key = classic_key[:-1] + "!"
    stack = inventory_service_factory(age_keys=malformed_key)

    stack.sync()

    assert_all_tokens_empty(by_name(stack.cluster_infos()))
    logs = stack.logs()
    assert "failed to parse" in logs
    assert malformed_key not in logs
    assert classic_key not in logs
