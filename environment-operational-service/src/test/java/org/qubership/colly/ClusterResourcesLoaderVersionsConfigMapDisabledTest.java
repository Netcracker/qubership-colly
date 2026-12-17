package org.qubership.colly;

import com.github.tomakehurst.wiremock.client.WireMock;
import io.kubernetes.client.openapi.ApiException;
import io.kubernetes.client.openapi.apis.CoreV1Api;
import io.kubernetes.client.openapi.models.V1Namespace;
import io.kubernetes.client.openapi.models.V1NamespaceList;
import io.kubernetes.client.openapi.models.V1Node;
import io.kubernetes.client.openapi.models.V1NodeList;
import io.kubernetes.client.openapi.models.V1ObjectMeta;
import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkiverse.wiremock.devservice.WireMockConfigKey;
import io.quarkus.redis.datasource.RedisDataSource;
import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.qubership.colly.achka.AchKubernetesAgentClient;
import org.qubership.colly.achka.AchKubernetesAgentClientFactory;
import org.qubership.colly.achka.ApplicationsVersion;
import org.qubership.colly.cloudpassport.CloudPassportEnvironment;
import org.qubership.colly.cloudpassport.CloudPassportNamespace;
import org.qubership.colly.cloudpassport.ClusterInfo;
import org.qubership.colly.db.data.DeploymentItem;
import org.qubership.colly.db.data.DeploymentItemType;
import org.qubership.colly.db.data.DeploymentOperation;
import org.qubership.colly.db.data.DeploymentStatus;
import org.qubership.colly.db.data.Environment;
import org.qubership.colly.db.data.Namespace;
import org.qubership.colly.db.repository.EnvironmentRepository;
import org.qubership.colly.db.repository.NamespaceRepository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@QuarkusTest
@ConnectWireMock
@TestProfile(ClusterResourcesLoaderVersionsConfigMapDisabledTest.VersionsConfigMapDisabledProfile.class)
class ClusterResourcesLoaderVersionsConfigMapDisabledTest {

    private static final String CLUSTER_ID = "1";
    private static final String CLUSTER_NAME = "cluster";
    private static final String NAMESPACE_NAME = "namespace1";
    private static final String ENV_FRESH = "env-fresh";
    private static final String ENV_WITH_DATE = "env-with-date";
    private static final Instant EXISTING_CLEAN_INSTALLATION_DATE = Instant.parse("2020-01-02T03:04:05Z");
    private static final String ACHKA_URL = "https://achka.cloud.example.com";

    public static class VersionsConfigMapDisabledProfile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("colly.environment-operational-service.config-map.versions.enabled", "false");
        }
    }

    @Inject
    ClusterResourcesLoader clusterResourcesLoader;

    @Inject
    EnvironmentRepository environmentRepository;

    @Inject
    NamespaceRepository namespaceRepository;

    @Inject
    RedisDataSource redisDataSource;

    @InjectMock
    AchKubernetesAgentClientFactory clientFactory;

    @ConfigProperty(name = WireMockConfigKey.PORT)
    Integer port;

    WireMock wiremock;

    CoreV1Api coreV1Api;

    @BeforeEach
    void setUp() throws ApiException {
        coreV1Api = mock(CoreV1Api.class);
        redisDataSource.flushall();
        mockNamespaceLoading(List.of(NAMESPACE_NAME));
        mockNodesLoading(new V1Node(), new V1Node());
        wiremock.register(WireMock.get(WireMock.urlPathMatching("/api/v1/query"))
                .willReturn(WireMock.aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"status\":\"success\",\"data\":{\"resultType\":\"vector\",\"result\":[{\"metric\":{},\"value\":[1747924558,\"1\"]}]},\"stats\":{\"seriesFetched\": \"1\",\"executionTimeMsec\":4}}")));
    }

    @Test
    void versions_config_map_is_not_loaded_and_environment_is_saved_when_disabled() throws ApiException {
        AchKubernetesAgentClient.AchkaResponse achkaResponse = new AchKubernetesAgentClient.AchkaResponse(Map.of(
                "session:1", List.of(new ApplicationsVersion("sd-product:1", "SUCCESS", "1000000", "t1"))
        ));
        mockAchkaClient(achkaResponse);

        ClusterInfo clusterInfo = buildClusterInfo(Map.of(
                ENV_FRESH, List.of(new CloudPassportNamespace(NAMESPACE_NAME, NAMESPACE_NAME))));

        clusterResourcesLoader.loadClusterResources(coreV1Api, clusterInfo);

        verify(coreV1Api, never()).listNamespacedConfigMap(any());
        verify(clientFactory).create(eq(ACHKA_URL));

        Environment environment = environmentRepository.findByName(ENV_FRESH).stream()
                .filter(e -> CLUSTER_ID.equals(e.getClusterId()))
                .findFirst().orElseThrow();
        assertThat(environment.getCleanInstallationDate(), nullValue());
        assertThat(environment.getMonitoringData(), equalTo(Map.of("Failed Deployments", "1", "Running Pods", "1")));
        assertThat(environment.getDeploymentOperations(), contains(
                new DeploymentOperation(Instant.ofEpochMilli(1000000L),
                        List.of(new DeploymentItem("sd-product:1", DeploymentStatus.SUCCESS, DeploymentItemType.PRODUCT)))));

        List<Namespace> namespaces = namespaceRepository.findByEnvironmentId(environment.getId());
        assertThat(namespaces, hasSize(1));
        assertThat(namespaces.getFirst().getName(), equalTo(NAMESPACE_NAME));
        assertThat(namespaces.getFirst().getExistsInK8s(), equalTo(true));
    }

    @Test
    void existing_clean_installation_date_is_preserved_when_versions_config_map_is_disabled() throws ApiException {
        mockAchkaClient(new AchKubernetesAgentClient.AchkaResponse(Map.of()));

        ClusterInfo clusterInfo = buildClusterInfo(Map.of(
                ENV_WITH_DATE, List.of(new CloudPassportNamespace(NAMESPACE_NAME, NAMESPACE_NAME))));

        Environment existing = new Environment(ENV_WITH_DATE, ENV_WITH_DATE);
        existing.setClusterId(CLUSTER_ID);
        existing.setCleanInstallationDate(EXISTING_CLEAN_INSTALLATION_DATE);
        environmentRepository.save(existing);

        clusterResourcesLoader.loadClusterResources(coreV1Api, clusterInfo);

        verify(coreV1Api, never()).listNamespacedConfigMap(any());
        verify(clientFactory).create(eq(ACHKA_URL));

        Environment environment = environmentRepository.findByName(ENV_WITH_DATE).stream()
                .filter(e -> CLUSTER_ID.equals(e.getClusterId()))
                .findFirst().orElseThrow();
        assertThat(environment.getCleanInstallationDate(), equalTo(EXISTING_CLEAN_INSTALLATION_DATE));
    }

    private ClusterInfo buildClusterInfo(Map<String, List<CloudPassportNamespace>> envToNamespaces) {
        Set<CloudPassportEnvironment> environments = envToNamespaces.entrySet().stream()
                .map(entry -> new CloudPassportEnvironment(entry.getKey(), entry.getKey(), "some env for tests", entry.getValue()))
                .collect(Collectors.toSet());
        return new ClusterInfo(CLUSTER_ID, CLUSTER_NAME, "42", "https://api.example.com",
                "example.com", environments, "http://localhost:" + port, ACHKA_URL);
    }

    private void mockAchkaClient(AchKubernetesAgentClient.AchkaResponse response) {
        AchKubernetesAgentClient client = mock(AchKubernetesAgentClient.class);
        when(clientFactory.create(anyString())).thenReturn(client);
        when(client.versions(anyList(), anyString())).thenReturn(response);
    }

    private void mockNamespaceLoading(List<String> namespaceNames) throws ApiException {
        List<V1Namespace> v1Namespaces = namespaceNames.stream()
                .map(namespaceName -> new V1Namespace().metadata(new V1ObjectMeta()
                        .name(namespaceName)
                        .uid(namespaceName + CLUSTER_NAME)))
                .toList();
        V1NamespaceList nsList = new V1NamespaceList().items(v1Namespaces);

        CoreV1Api.APIlistNamespaceRequest nsRequest = mock(CoreV1Api.APIlistNamespaceRequest.class);
        when(coreV1Api.listNamespace()).thenReturn(nsRequest);
        when(nsRequest.execute()).thenReturn(nsList);
    }

    private void mockNodesLoading(V1Node... nodes) throws ApiException {
        V1NodeList items = new V1NodeList().items(List.of(nodes));
        CoreV1Api.APIlistNodeRequest nodeRequest = mock(CoreV1Api.APIlistNodeRequest.class);
        when(coreV1Api.listNode()).thenReturn(nodeRequest);
        when(nodeRequest.execute()).thenReturn(items);
    }
}
