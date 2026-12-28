from __future__ import annotations

EXPECTED_TOKEN = "some_token_for_test_cluster"
CLUSTERS = {
    "encrypted-cluster": ("http://encrypted-cluster-monitoring:8428", "env-good"),
    "broken-creds-cluster": ("http://broken-creds-cluster-monitoring:8428", "env-broken"),
    "changed-creds-cluster": ("http://changed-creds-cluster-monitoring:8428", "env-changed"),
}


def by_name(clusters: list[dict]) -> dict[str, dict]:
    return {cluster["name"]: cluster for cluster in clusters}


def environment_names(cluster: dict) -> list[str]:
    return sorted(environment["name"] for environment in cluster["environments"])


def assert_cluster_properties(cluster: dict, name: str) -> None:
    monitoring_url, environment = CLUSTERS[name]
    assert cluster["monitoringUrl"] == monitoring_url
    assert environment_names(cluster) == [environment]


def test_decrypts_valid_cluster_and_loads_undecryptable_clusters_without_token(inventory_service_factory):
    stack = inventory_service_factory()

    stack.sync()
    clusters = by_name(stack.cluster_infos())

    assert set(clusters) == set(CLUSTERS)

    encrypted = clusters["encrypted-cluster"]
    assert encrypted["token"] == EXPECTED_TOKEN
    assert_cluster_properties(encrypted, "encrypted-cluster")

    for name in ("broken-creds-cluster", "changed-creds-cluster"):
        assert clusters[name]["token"] == "", f"{name}: token must be empty"
        assert_cluster_properties(clusters[name], name)

    logs = stack.logs()
    for name in ("broken-creds-cluster", "changed-creds-cluster"):
        assert f"Failed to decrypt creds of cluster {name}" in logs
    assert "Cannot decrypt MAC" in logs
    assert "MAC mismatch" in logs
    assert "AGE-SECRET-KEY" not in logs


def test_without_age_key_loads_all_clusters_with_empty_tokens(inventory_service_factory):
    stack = inventory_service_factory(age_keys=None)

    stack.sync()
    clusters = by_name(stack.cluster_infos())

    assert set(clusters) == set(CLUSTERS)
    for name in CLUSTERS:
        assert clusters[name]["token"] == "", f"{name}: token must be empty without an age key"
        assert_cluster_properties(clusters[name], name)

    logs = stack.logs()
    for name in CLUSTERS:
        assert f"Failed to decrypt creds of cluster {name}" in logs
    assert "no age private key is configured" in logs


def test_cached_token_is_cleared_when_creds_can_no_longer_be_decrypted(inventory_service_factory):
    with_key = inventory_service_factory()
    before = by_name(with_key.cluster_infos())["encrypted-cluster"]
    assert before["token"] == EXPECTED_TOKEN
    # Its scheduled sync would write the decrypted token back to the shared Redis
    with_key.stop()

    without_key = inventory_service_factory(age_keys=None)
    without_key.sync()
    after = by_name(without_key.cluster_infos())["encrypted-cluster"]

    assert after["token"] == ""
    assert after["id"] == before["id"]
    assert [env["id"] for env in after["environments"]] == [env["id"] for env in before["environments"]]
    assert_cluster_properties(after, "encrypted-cluster")
