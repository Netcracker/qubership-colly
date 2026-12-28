from __future__ import annotations

EXPECTED_TOKEN = "some_token_for_test_cluster"


def by_name(clusters: list[dict]) -> dict[str, dict]:
    return {cluster["name"]: cluster for cluster in clusters}


def environment_names(cluster: dict) -> list[str]:
    return sorted(environment["name"] for environment in cluster["environments"])


def test_decrypts_valid_cluster_and_loads_broken_cluster_without_token(stack_factory):
    stack = stack_factory(with_age_key=True)

    stack.sync()
    clusters = by_name(stack.cluster_infos())

    assert set(clusters) == {"encrypted-cluster", "broken-creds-cluster"}

    encrypted = clusters["encrypted-cluster"]
    assert encrypted["token"] == EXPECTED_TOKEN
    assert encrypted["monitoringUrl"] == "http://encrypted-cluster-monitoring:8428"
    assert environment_names(encrypted) == ["env-good"]

    broken = clusters["broken-creds-cluster"]
    assert broken["token"] == ""
    assert broken["monitoringUrl"] == "http://broken-creds-cluster-monitoring:8428"
    assert environment_names(broken) == ["env-broken"]

    logs = stack.logs()
    assert "Failed to decrypt creds of cluster broken-creds-cluster" in logs
    assert "Cannot decrypt MAC" in logs
    assert "AGE-SECRET-KEY" not in logs


def test_without_age_key_loads_both_clusters_with_empty_tokens(stack_factory):
    stack = stack_factory(with_age_key=False)

    stack.sync()
    clusters = by_name(stack.cluster_infos())

    assert set(clusters) == {"encrypted-cluster", "broken-creds-cluster"}
    for name, monitoring_url, environment in [
        ("encrypted-cluster", "http://encrypted-cluster-monitoring:8428", "env-good"),
        ("broken-creds-cluster", "http://broken-creds-cluster-monitoring:8428", "env-broken"),
    ]:
        cluster = clusters[name]
        assert cluster["token"] == "", f"{name}: token must be empty without an age key"
        assert cluster["monitoringUrl"] == monitoring_url
        assert environment_names(cluster) == [environment]

    logs = stack.logs()
    assert "Failed to decrypt creds of cluster encrypted-cluster" in logs
    assert "Failed to decrypt creds of cluster broken-creds-cluster" in logs
    assert "no age private key is configured" in logs
