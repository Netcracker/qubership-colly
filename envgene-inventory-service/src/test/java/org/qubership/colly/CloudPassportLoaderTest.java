package org.qubership.colly;

import io.quarkus.test.InjectMock;
import io.quarkus.test.component.QuarkusComponentTest;
import io.quarkus.test.component.TestConfigProperty;
import jakarta.inject.Inject;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.qubership.colly.cloudpassport.*;
import org.qubership.colly.cloudpassport.envgen.CloudData;
import org.qubership.colly.cloudpassport.envgen.CloudPassportData;
import org.qubership.colly.db.data.*;
import org.qubership.colly.projectrepo.EnvgeneArtifact;
import org.qubership.colly.projectrepo.EnvgeneTemplateRepository;
import org.qubership.colly.projectrepo.InstanceRepository;
import org.qubership.colly.projectrepo.Project;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static java.util.stream.Collectors.toSet;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@QuarkusComponentTest(GitRepositoryLocks.class)
class CloudPassportLoaderTest {

    private static final CloudPassport TEST_CLUSTER = new CloudPassport("test-cluster",
            "some_token_for_test_cluster",
            "https://1E4A399FCB54F505BBA05320EADF0DB3.gr7.eu-west-1.eks.amazonaws.com:443",
            "gr7.eu-west-1.eks.amazonaws.com",
            Set.of(new CloudPassportEnvironment(
                            "env-test",
                            "some env for tests",
                            List.of(new CloudPassportNamespace("demo-k8s", "bss")),
                            List.of("test-owner"),
                            List.of(),
                            List.of(),
                            EnvironmentStatus.FREE,
                            null,
                            EnvironmentType.ENVIRONMENT,
                            null,
                            List.of(),
                            List.of(),
                            List.of(
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.NAMESPACE, "bss", null, Map.of("CORE_DEPLOY_PARAMETER", "some value"), "bss-deploy-ui-override"),
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.APPLICATION, "bss", "my-app", Map.of("BSS_MY_APP_CLUSTER_PARAM", "cluster level value"), "bss-my-app-deploy-ui-override"),
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.ENVIRONMENT, "cloud", null, Map.of("ENV_GLOBAL_PARAM", "global level value"), "deploy-ui-override")),
                            false,
                            CmApproach.NO_CMDB,
                            List.of(),
                            "target/test-cloud-passport-folder/project-1-316e864164e1/environments/test-cluster/env-test/effective-set",
                            "gitrepo_with_cloudpassports/commits/main/environments/test-cluster/env-test/effective-set", null),
                    new CloudPassportEnvironment(
                            "env-metadata-test",
                            "description from metadata",
                            List.of(new CloudPassportNamespace("test-bss", "bss"),
                                    new CloudPassportNamespace("test-ns", "core")),
                            List.of("owner from metadata"),
                            List.of("label1", "label2"), List.of("team-from-metadata"),
                            EnvironmentStatus.IN_USE,
                            LocalDate.of(2025, 12, 31),
                            EnvironmentType.DESIGN_TIME,
                            "QA",
                            List.of("group1", "group2"),
                            List.of("group1", "group2", "group3"),
                            List.of(
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.NAMESPACE, "core", null, Map.of("CORE_DEPLOY_PARAMETER", "some value", "CORE_DEPLOY_PARAMETER_2", Map.of("SECOND_LEVEL_KEY", "some value")), "core-deploy-ui-override"),
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.APPLICATION, "core", "my-app", Map.of("MY_APP_DEPLOY_PARAMETER", "foo"), "core-my-app-deploy-ui-override"),
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.NAMESPACE, "core", null, Map.of("GENERIC_NAMESPACE_PARAM", "namespace value"), "core-mixed-paramset"),
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.APPLICATION, "core", "my-app", Map.of("GENERIC_APP_PARAM", "app value"), "core-mixed-paramset"),
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.NAMESPACE, "core", null, Map.of("PARAM", "namespace value"), "mixed-paramset-same-parameter"),
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.APPLICATION, "core", "my-app", Map.of("PARAM", "app value"), "mixed-paramset-same-parameter"),
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.NAMESPACE, "core", null, Map.of("DUPLICATE_PARAM", "first value"), "core-first-param"),
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.NAMESPACE, "core", null, Map.of("DUPLICATE_PARAM", "second value"), "core-second-param"),
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.APPLICATION, "core", "my-app", Map.of("CORE_MY_APP_CLUSTER_PARAM", "cluster level value"), "global-my-app-deploy-ui-override"),
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.APPLICATION, "core", "my-second-app", Map.of("MY_APP_DEPLOY_PARAMETER", "bar2"), "core-my-second-app-deploy-ui-override"),
                                    new Paramset(ParamsetContext.DEPLOYMENT, ParamsetLevel.ENVIRONMENT, "cloud", null, Map.of("ENV_DEPLOY_PARAMETER", "some value"), "deploy-ui-override"),
                                    new Paramset(ParamsetContext.RUNTIME, ParamsetLevel.NAMESPACE, "core", null, Map.of("CORE_RUNTIME_PARAMETER", "some value3"), "core-runtime-ui-override"),
                                    new Paramset(ParamsetContext.RUNTIME, ParamsetLevel.APPLICATION, "core", "my-app", Map.of("MY_APP_RUNTIME_PARAMETER", "bar"), "core-my-app-runtime-ui-override"),
                                    new Paramset(ParamsetContext.RUNTIME, ParamsetLevel.APPLICATION, "core", "my-app", Map.of("MY_APP_RUNTIME_PARAMETER", "barManual"), "core-my-app-runtime-manual-params"),
                                    new Paramset(ParamsetContext.RUNTIME, ParamsetLevel.ENVIRONMENT, "cloud", null, Map.of("ENV_RUNTIME_PARAMETER", "some value"), "runtime-ui-override"),
                                    new Paramset(ParamsetContext.PIPELINE, ParamsetLevel.NAMESPACE, "core", null, Map.of("CORE_PIPELINE_PARAMETER", "some value2"), "core-pipeline-ui-override"),
                                    new Paramset(ParamsetContext.PIPELINE, ParamsetLevel.ENVIRONMENT, "cloud", null, Map.of("ENV_PIPELINE_PARAMETER", "some value"), "pipeline-ui-override")
                            ),
                            true,
                            CmApproach.CMDB,
                            List.of(new SdApplication("MONITORING:0.64.1", "core"),
                                    new SdApplication("postgres:1.32.6", "core"),
                                    new SdApplication("postgres-services:1.32.6", "core"),
                                    new SdApplication("postgres:1.32.6", "postgresql-dbaas"),
                                    new SdApplication("my-app:13.21.1", "core")),
                            "target/test-cloud-passport-folder/project-1-316e864164e1/environments/test-cluster/env-metadata-test/effective-set",
                            "gitrepo_with_cloudpassports/commits/main/environments/test-cluster/env-metadata-test/effective-set", null),
                    new CloudPassportEnvironment(
                            "env-no-cmdb-v2-test",
                            "env for testing NO_CMDB_V2",
                            List.of(new CloudPassportNamespace("no-cmdb-v2-core", "core")),
                            List.of(),
                            List.of(),
                            List.of(),
                            EnvironmentStatus.FREE,
                            null,
                            EnvironmentType.ENVIRONMENT,
                            null,
                            List.of(),
                            List.of(),
                            List.of(),
                            false,
                            CmApproach.NO_CMDB_V2,
                            List.of(new SdApplication("my-app:2.0.0-Test", "core"),
                                    new SdApplication("deploy-plan-app:0.0.1-Test", "core"),
                                    new SdApplication("deploy-plan-db:0.0.1-Test", "app-core"),
                                    new SdApplication("deploy-plan-app:0.0.2-Test", "core")),
                            "target/test-cloud-passport-folder/project-1-316e864164e1/environments/test-cluster/env-no-cmdb-v2-test/effective-set",
                            "gitrepo_with_cloudpassports/commits/main/environments/test-cluster/env-no-cmdb-v2-test/effective-set", null),
                    new CloudPassportEnvironment(
                            "env-cmdb-with-v2-override-test",
                            "env with deployer present but noCmdbVersion=v2 overriding to NO_CMDB_V2",
                            List.of(),
                            List.of(),
                            List.of(),
                            List.of(),
                            EnvironmentStatus.FREE,
                            null,
                            EnvironmentType.ENVIRONMENT,
                            null,
                            List.of(),
                            List.of(),
                            List.of(),
                            false,
                            CmApproach.NO_CMDB_V2,
                            List.of(),
                            "target/test-cloud-passport-folder/project-1-316e864164e1/environments/test-cluster/env-cmdb-with-v2-override-test/effective-set",
                            "gitrepo_with_cloudpassports/commits/main/environments/test-cluster/env-cmdb-with-v2-override-test/effective-set", null),
                    new CloudPassportEnvironment(
                            "env-cmdb-with-v1-override-test",
                            "env with deployer present but noCmdbVersion=v1 overriding to NO_CMDB",
                            List.of(),
                            List.of(),
                            List.of(),
                            List.of(),
                            EnvironmentStatus.FREE,
                            null,
                            EnvironmentType.ENVIRONMENT,
                            null,
                            List.of(),
                            List.of(),
                            List.of(),
                            false,
                            CmApproach.NO_CMDB,
                            List.of(),
                            "target/test-cloud-passport-folder/project-1-316e864164e1/environments/test-cluster/env-cmdb-with-v1-override-test/effective-set",
                            "gitrepo_with_cloudpassports/commits/main/environments/test-cluster/env-cmdb-with-v1-override-test/effective-set", null),
                    new CloudPassportEnvironment(
                            "env-no-cmdb-v1-explicit-test",
                            "env with no deployer and noCmdbVersion=v1 explicitly",
                            List.of(),
                            List.of(),
                            List.of(),
                            List.of(),
                            EnvironmentStatus.FREE,
                            null,
                            EnvironmentType.ENVIRONMENT,
                            null,
                            List.of(),
                            List.of(),
                            List.of(),
                            false,
                            CmApproach.NO_CMDB,
                            List.of(),
                            "target/test-cloud-passport-folder/project-1-316e864164e1/environments/test-cluster/env-no-cmdb-v1-explicit-test/effective-set",
                            "gitrepo_with_cloudpassports/commits/main/environments/test-cluster/env-no-cmdb-v1-explicit-test/effective-set", null)),
            "http://localhost:8428",
            new GitInfo(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn"),
                    "target/test-cloud-passport-folder/project-1-316e864164e1", "1", null),
            "https://dashboard.example.com",
            "https://dbaas.example.com",
            "https://deployer.example.com",
            "https://argo.example.com",
            "https://achka.example.com",
            "cm");
    private static final CloudPassport UNREACHABLE_CLUSTER = new CloudPassport("unreachable-cluster",
            "1234567890",
            "https://some.unreachable.url:8443",
            "unreachable.url",
            Set.of(new CloudPassportEnvironment(
                    "env-1",
                    "some env for tests",
                    List.of(new CloudPassportNamespace("namespace-2", "bss"), new CloudPassportNamespace("namespace-1", "core")),
                    List.of(),
                    List.of(),
                    List.of(),
                    EnvironmentStatus.FREE,
                    null,
                    EnvironmentType.ENVIRONMENT,
                    null,
                    List.of(),
                    List.of(),
                    List.of(),
                    false,
                    CmApproach.NO_CMDB,
                    List.of(),
                    "target/test-cloud-passport-folder/project-2-6de5cf162248/environments/unreachable-cluster/env-1/effective-set",
                    "gitrepo_with_unreachable_cluster/commits/main/environments/unreachable-cluster/env-1/effective-set", null)),
            "https://vmsingle-victoria.unreachable.url",
            new GitInfo(new InstanceRepository("gitrepo_with_unreachable_cluster", "main", "43", "mb"), "target/test-cloud-passport-folder/project-2-6de5cf162248", "2", null),
            null,
            null,
            null,
            "https://argo-url-from-argocd.example.com",
            "https://ach-kubernetes-agent-devops-toolkit.unreachable.url",
            null
    );

    @InjectMock
    GitService gitService;

    @InjectMock
    SopsService sopsService;

    @Inject
    CloudPassportLoader loader;

    @Inject
    ParamsetService paramsetService;

    @BeforeEach
    void setUp() {
        doAnswer(invocation -> {
            FileUtils.copyDirectory(new File("src/test/resources/" + invocation.getArgument(0)), invocation.getArgument(3));
                    return null;
                }
        ).when(gitService).cloneRepository(anyString(), any(), any(), any());

    }


    @Test
    void repositoryFolderName_isProjectNamePlusUrlHash() {
        Project project = new Project("1", "my project/1", List.of(), null, List.of(), List.of());

        assertThat(CloudPassportLoader.repositoryFolderName(project, "gitrepo_with_cloudpassports"),
                is("my_project_1-316e864164e1"));
        assertThat(CloudPassportLoader.repositoryFolderName(project, "gitrepo_with_unreachable_cluster"),
                is("my_project_1-6de5cf162248"));
    }

    @Test
    void repositoryFolderName_fallsBackToProjectIdWhenNameIsBlank() {
        Project project = new Project("proj-id", " ", List.of(), null, List.of(), List.of());

        assertThat(CloudPassportLoader.repositoryFolderName(project, "gitrepo_with_cloudpassports"),
                is("proj-id-316e864164e1"));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void folderName_doesNotDependOnProjectOrder() {
        Project project1 = new Project("1", "project-1",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn")),
                new EnvgeneTemplateRepository("gitrepo_template", "main", new EnvgeneArtifact("my-app:1.0", "dev")),
                List.of(), List.of());
        Project project2 = new Project("2", "project-2",
                List.of(new InstanceRepository("gitrepo_with_unreachable_cluster", "main", "43", "mb")),
                new EnvgeneTemplateRepository("gitrepo_template2", "main", new EnvgeneArtifact("my-app:1.0", "qa")),
                List.of(), List.of());

        Map<String, String> folderByCluster = loader.loadCloudPassports(List.of(project2, project1)).cloudPassports().stream()
                .collect(java.util.stream.Collectors.toMap(CloudPassport::name, cp -> cp.gitInfo().folderName()));

        assertThat(folderByCluster, is(Map.of(
                "test-cluster", "target/test-cloud-passport-folder/project-1-316e864164e1",
                "unreachable-cluster", "target/test-cloud-passport-folder/project-2-6de5cf162248")));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void existingCopy_isUpdatedInPlace_withoutReclone() {
        Project project = new Project("1", "project-1",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn")),
                new EnvgeneTemplateRepository("gitrepo_template", "main", new EnvgeneArtifact("my-app:1.0", "dev")),
                List.of(), List.of());
        loader.loadCloudPassports(List.of(project));
        verify(gitService, times(1)).cloneRepository(eq("gitrepo_with_cloudpassports"), any(), any(), any());

        File stableFolder = new File("target/test-cloud-passport-folder/project-1-316e864164e1");
        when(gitService.tryUpdateExistingRepository(eq(stableFolder), eq("gitrepo_with_cloudpassports"), eq("main"), any()))
                .thenReturn(true);

        List<CloudPassport> result = loader.loadCloudPassports(List.of(project)).cloudPassports();

        assertThat(result, contains(TEST_CLUSTER));
        verify(gitService, times(1)).cloneRepository(eq("gitrepo_with_cloudpassports"), any(), any(), any());
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void existingCopy_notReusable_isRecloned() {
        Project project = new Project("1", "project-1",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn")),
                new EnvgeneTemplateRepository("gitrepo_template", "main", new EnvgeneArtifact("my-app:1.0", "dev")),
                List.of(), List.of());
        loader.loadCloudPassports(List.of(project));

        List<CloudPassport> result = loader.loadCloudPassports(List.of(project)).cloudPassports();

        assertThat(result, contains(TEST_CLUSTER));
        verify(gitService, times(2)).tryUpdateExistingRepository(any(), eq("gitrepo_with_cloudpassports"), any(), any());
        verify(gitService, times(2)).cloneRepository(eq("gitrepo_with_cloudpassports"), any(), any(), any());
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void duplicateRepositoryInProject_isClonedOnce() {
        Project project = new Project("1", "project-1",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn"),
                        new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn")),
                new EnvgeneTemplateRepository("gitrepo_template", "main", new EnvgeneArtifact("my-app:1.0", "dev")),
                List.of(), List.of());

        List<CloudPassport> result = loader.loadCloudPassports(List.of(project)).cloudPassports();

        assertThat(result, contains(TEST_CLUSTER));
        verify(gitService, times(1)).cloneRepository(eq("gitrepo_with_cloudpassports"), any(), any(), any());
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void load_cloud_passports_from_test_folder() {
        Project project1 = new Project("1", "project-1",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn")),
                new EnvgeneTemplateRepository("gitrepo_template", "main", new EnvgeneArtifact("my-app:feature-new-ui-123456", "dev")),
                List.of(), List.of());
        Project project2 = new Project("2", "project-2",
                List.of(new InstanceRepository("gitrepo_with_unreachable_cluster", "main", "43", "mb")),
                new EnvgeneTemplateRepository("gitrepo_template2", "main", new EnvgeneArtifact("my-app:feature-new-ui-09876", "qa")),
                List.of(), List.of());
        List<CloudPassport> result = loader.loadCloudPassports(List.of(project1, project2)).cloudPassports();
        assertThat(result, containsInAnyOrder(TEST_CLUSTER, UNREACHABLE_CLUSTER));

    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void load_cloud_passports_from_test_folder_with_empty_folder() {
        Project project1 = new Project("1", "project-1",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports_invalid_cases", "main", "42", "cn")),
                new EnvgeneTemplateRepository("gitrepo_template", "main", new EnvgeneArtifact("my-app:feature-new-ui-123456", "dev")),
                List.of(), List.of());

        List<CloudPassport> result = loader.loadCloudPassports(List.of(project1)).cloudPassports();
        assertThat(result, contains(new CloudPassport("cluster-with-invalid-envs",
                "some_token_for_cluster_with_invalid_envs",
                "https://42.gr7.eu-west-1.eks.amazonaws.com:443",
                "gr7.eu-west-1.eks.amazonaws.com",
                Set.of(new CloudPassportEnvironment("invalid-yaml-namespace", null, List.of(), List.of(), List.of(), List.of(), EnvironmentStatus.FREE, null, EnvironmentType.ENVIRONMENT, null, List.of(), List.of(), List.of(), false, CmApproach.NO_CMDB, List.of(), "target/test-cloud-passport-folder/project-1-9e5418f16155/environments/cluster-with-invalid-envs/invalid-yaml-namespace/effective-set", "gitrepo_with_cloudpassports_invalid_cases/commits/main/environments/cluster-with-invalid-envs/invalid-yaml-namespace/effective-set", null),
                        new CloudPassportEnvironment("env-from-folder-name", "env with name derived from folder", List.of(), List.of(), List.of(), List.of(), EnvironmentStatus.FREE, null, EnvironmentType.ENVIRONMENT, null, List.of(), List.of(), List.of(), false, CmApproach.NO_CMDB, List.of(), "target/test-cloud-passport-folder/project-1-9e5418f16155/environments/cluster-with-invalid-envs/env-from-folder-name/effective-set", "gitrepo_with_cloudpassports_invalid_cases/commits/main/environments/cluster-with-invalid-envs/env-from-folder-name/effective-set", null)),
                "http://localhost:8428",
                new GitInfo(new InstanceRepository("gitrepo_with_cloudpassports_invalid_cases", "main", "42", "cn"),
                        "target/test-cloud-passport-folder/project-1-9e5418f16155", "1", null),
                "https://dashboard.example.com",
                "https://dbaas.example.com",
                "https://deployer.example.com",
                "https://argo-url-from-argocd.example.com",
                "https://achka-url-from-argocd.example.com",
                null
        )));
    }


    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void ssp_standalone_is_read_from_metadata() {
        Project project = new Project("1", "project-1",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn")),
                new EnvgeneTemplateRepository("gitrepo_template", "main", new EnvgeneArtifact("my-app:1.0", "dev")),
                List.of(), List.of());

        List<CloudPassport> result = loader.loadCloudPassports(List.of(project)).cloudPassports();

        Map<String, Boolean> sspByEnv = result.stream()
                .flatMap(cp -> cp.environments().stream())
                .collect(java.util.stream.Collectors.toMap(
                        CloudPassportEnvironment::name,
                        CloudPassportEnvironment::sspStandalone));

        assertTrue(sspByEnv.get("env-metadata-test"), "env-metadata-test should have sspStandalone=true");
        assertFalse(sspByEnv.get("env-test"), "env-test should have sspStandalone=false when absent from metadata");
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void cm_approach_is_cmdb_when_inventory_deployer_is_present() {
        Project project = new Project("1", "project-1",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn")),
                new EnvgeneTemplateRepository("gitrepo_template", "main", new EnvgeneArtifact("my-app:1.0", "dev")),
                List.of(), List.of());

        List<CloudPassport> result = loader.loadCloudPassports(List.of(project)).cloudPassports();

        Map<String, CmApproach> cmApproachByEnv = result.stream()
                .flatMap(cp -> cp.environments().stream())
                .collect(java.util.stream.Collectors.toMap(
                        CloudPassportEnvironment::name,
                        CloudPassportEnvironment::cmApproach));

        assertEquals(CmApproach.CMDB, cmApproachByEnv.get("env-metadata-test"), "env-metadata-test has inventory.deployer so cmApproach should be cmdb");
        assertEquals(CmApproach.NO_CMDB, cmApproachByEnv.get("env-test"), "env-test has no inventory.deployer so cmApproach should be noCmdb");
        assertEquals(CmApproach.NO_CMDB_V2, cmApproachByEnv.get("env-no-cmdb-v2-test"), "env-no-cmdb-v2-test has inventory.noCmdbVersion=v2 and no deployer so cmApproach should be NO_CMDB_V2");
        assertEquals(CmApproach.NO_CMDB_V2, cmApproachByEnv.get("env-cmdb-with-v2-override-test"), "env-cmdb-with-v2-override-test has inventory.deployer set but noCmdbVersion=v2 overrides it to NO_CMDB_V2");
        assertEquals(CmApproach.NO_CMDB, cmApproachByEnv.get("env-cmdb-with-v1-override-test"), "env-cmdb-with-v1-override-test has inventory.deployer set but noCmdbVersion=v1 overrides it to NO_CMDB");
        assertEquals(CmApproach.NO_CMDB, cmApproachByEnv.get("env-no-cmdb-v1-explicit-test"), "env-no-cmdb-v1-explicit-test has no deployer and explicit noCmdbVersion=v1 so cmApproach should be NO_CMDB");
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void envs_outside_environments_folder_are_ignored() {
        Project project = new Project("1", "project-1",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports_invalid_cases", "main", "42", "cn")),
                new EnvgeneTemplateRepository("gitrepo_template", "main", new EnvgeneArtifact("my-app:feature-new-ui-123456", "dev")),
                List.of(), List.of());

        List<CloudPassport> result = loader.loadCloudPassports(List.of(project)).cloudPassports();

        List<String> clusterNames = result.stream().map(CloudPassport::name).toList();
        assertThat(clusterNames, not(hasItem("cluster-outside-environments")));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void no_environments_folder_in_repo() {
        Project project = new Project("1", "project-1",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports_invalid_root_folder", "main", "42", "cn")),
                null,
                List.of(), List.of());

        List<CloudPassport> result = loader.loadCloudPassports(List.of(project)).cloudPassports();

        List<String> clusterNames = result.stream().map(CloudPassport::name).toList();
        assertThat(clusterNames, not(hasItem("cluster-outside-environments")));
    }

    private static final String DCL_URL = "gitrepo_dcl";
    private static final String CLONE_ROOT = "target/test-cloud-passport-folder/";
    private static final String DCL_ENV_RELATIVE_PATH = "/environments/test-cluster/env-no-cmdb-v2-test/effective-set";

    private static Project dclProject(String name, String instanceRegion, InstanceRepository... dclRepositories) {
        return new Project("1", name,
                List.of(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", instanceRegion)),
                null, List.of(), List.of(dclRepositories));
    }

    private static InstanceRepository dcl(String region) {
        return new InstanceRepository(DCL_URL, "main", "dcl-token", region);
    }

    private static String dclFolder(Project project) {
        return CLONE_ROOT + CloudPassportLoader.repositoryFolderName(project, DCL_URL);
    }

    private CloudPassport loadSingle(Project project) {
        List<CloudPassport> result = loader.loadCloudPassports(List.of(project)).cloudPassports();
        assertThat(result, hasSize(1));
        return result.getFirst();
    }

    private static CloudPassportEnvironment environment(CloudPassport passport, String name) {
        return passport.environments().stream().filter(e -> e.name().equals(name)).findFirst().orElseThrow();
    }

    private void assertDclCloned(Project project) {
        CloudPassport passport = loadSingle(project);
        assertThat(passport.gitInfo().dclFolderName(), is(dclFolder(project)));
        assertThat(environment(passport, "env-no-cmdb-v2-test").dclEffectiveSetPath(),
                is(dclFolder(project) + DCL_ENV_RELATIVE_PATH));
    }

    private void assertDclNotCloned(Project project) {
        CloudPassport passport = loadSingle(project);
        assertThat(passport.gitInfo().dclFolderName(), nullValue());
        assertThat(environment(passport, "env-no-cmdb-v2-test").dclEffectiveSetPath(), nullValue());
        verify(gitService, never()).cloneRepository(eq(DCL_URL), any(), any(), any());
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void dcl_sameRegion_isCloned_andUsedOnlyForNoCmdbV2() {
        Project project = dclProject("dcl-same-region", "mb", dcl("mb"));

        assertDclCloned(project);

        CloudPassport passport = loadSingle(project);
        assertThat(environment(passport, "env-test").dclEffectiveSetPath(), nullValue());
        assertThat(environment(passport, "env-no-cmdb-v2-test").effectiveSetPath(),
                is(CLONE_ROOT + CloudPassportLoader.repositoryFolderName(project, "gitrepo_with_cloudpassports")
                        + DCL_ENV_RELATIVE_PATH));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void dcl_differentRegion_isNotCloned() {
        assertDclNotCloned(dclProject("dcl-other-region", "cn", dcl("mb")));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void dcl_regionMissingOnBoth_isCloned() {
        assertDclCloned(dclProject("dcl-no-region", null, dcl(null)));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void dcl_instanceWithoutRegion_matchesDefaultRegion() {
        assertDclCloned(dclProject("dcl-default-instance", null, dcl("cn")));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void dcl_withoutRegion_matchesInstanceInDefaultRegion() {
        assertDclCloned(dclProject("dcl-default-dcl", "cn", dcl(" ")));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void dcl_instanceWithoutRegion_doesNotMatchOtherRegion() {
        assertDclNotCloned(dclProject("dcl-default-mismatch", null, dcl("mb")));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void dcl_withoutRegionAndToken_usesDefaultRegionToken() {
        when(gitService.resolveToken(null, "cn")).thenReturn("cn-token");

        assertDclCloned(dclProject("dcl-default-token", "cn", new InstanceRepository(DCL_URL, "main", null, null)));

        verify(gitService).cloneRepository(eq(DCL_URL), any(), eq("cn-token"), any());
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void dcl_twoForOneRegion_firstWins() {
        Project project = dclProject("dcl-two", "cn", dcl("cn"),
                new InstanceRepository("gitrepo_dcl_second", "main", "dcl-token", "cn"));

        assertDclCloned(project);

        verify(gitService, never()).cloneRepository(eq("gitrepo_dcl_second"), any(), any(), any());
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void dcl_cloneFailure_keepsPreviousCopy() {
        Project project = dclProject("dcl-previous-copy", "cn", dcl("cn"));
        assertDclCloned(project);

        doThrow(new IllegalStateException("clone failed")).when(gitService)
                .cloneRepository(eq(DCL_URL), any(), any(), any());

        assertDclCloned(project);
        assertTrue(Files.isDirectory(Path.of(dclFolder(project) + DCL_ENV_RELATIVE_PATH)));
        assertFalse(Files.exists(Path.of(dclFolder(project) + "-tmp")));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void dcl_cloneFailure_withoutPreviousCopy_doesNotBreakInstanceLoading() throws IOException {
        Project project = dclProject("dcl-no-copy", "cn", dcl("cn"));
        FileUtils.deleteDirectory(new File(dclFolder(project)));
        doThrow(new IllegalStateException("clone failed")).when(gitService)
                .cloneRepository(eq(DCL_URL), any(), any(), any());

        CloudPassport passport = loadSingle(project);

        assertThat(passport.gitInfo().dclFolderName(), nullValue());
        assertThat(environment(passport, "env-no-cmdb-v2-test").dclEffectiveSetPath(), nullValue());
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void instance_cloneFailure_doesNotStopNextProjects() {
        doThrow(new IllegalStateException("clone failed")).when(gitService)
                .cloneRepository(eq("broken_repo"), any(), any(), any());

        assertNextProjectIsSynced(new InstanceRepository("broken_repo", "main", "42", "cn"));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void instance_withoutToken_doesNotStopNextProjects() {
        when(gitService.resolveToken(null, "no-token")).thenThrow(new IllegalStateException("no token"));

        assertNextProjectIsSynced(new InstanceRepository("broken_repo", "main", null, "no-token"));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void instance_withoutUrl_doesNotStopNextProjects() {
        assertNextProjectIsSynced(new InstanceRepository(null, "main", "42", "cn"));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void dcl_withoutUrl_doesNotBreakInstanceLoading() {
        Project project = dclProject("dcl-no-url", "cn", new InstanceRepository(null, "main", "dcl-token", "cn"));

        CloudPassportLoadResult result = loader.loadCloudPassports(List.of(project));

        assertThat(result.cloudPassports(), hasSize(1));
        assertThat(result.failedProjectIds(), empty());
    }

    private void assertNextProjectIsSynced(InstanceRepository brokenRepository) {
        Project broken = new Project("broken", "broken", List.of(brokenRepository), null, List.of(), List.of());
        Project next = dclProject("after-broken", "cn", dcl("cn"));

        CloudPassportLoadResult result = loader.loadCloudPassports(List.of(broken, next));

        assertThat(result.failedProjectIds(), contains("broken"));
        assertThat(result.cloudPassports(), hasSize(1));
        assertThat(result.cloudPassports().getFirst().gitInfo().dclFolderName(), is(dclFolder(next)));
    }

    private static final String CLUSTER_DIR = "environments/test-cluster/";
    private static final String ENV_TEST_DEFINITION = CLUSTER_DIR + "env-test/Inventory/env_definition.yml";
    private static final String ENV_TEST_NAMESPACE = CLUSTER_DIR + "env-test/Namespaces/bss/namespace.yml";
    private static final Set<String> ENVS_EXCEPT_ENV_TEST = Set.of("env-metadata-test", "env-no-cmdb-v2-test",
            "env-cmdb-with-v2-override-test", "env-cmdb-with-v1-override-test", "env-no-cmdb-v1-explicit-test");

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void environment_withInvalidMetadata_isTheOnlyOneNotLoaded() {
        for (String metadata : List.of("status: BROKEN", "status: free", "status: ''", "type: environment",
                "expirationDate: '31.12.2025'", "expirationDate: ''")) {
            assertOnlyEnvTestIsNotLoaded("""
                    inventory:
                      environmentName: env-test
                    metadata:
                      %s
                    """.formatted(metadata));
        }
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void environment_withoutContentOrWithInvalidYaml_isTheOnlyOneNotLoaded() {
        for (String content : List.of("---\n", "", "# only a comment\n", "inventory: [broken")) {
            assertOnlyEnvTestIsNotLoaded(content);
        }
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void environment_withoutInventory_isTheOnlyOneNotLoaded() {
        for (String content : List.of("metadata:\n  status: FREE\n", "inventory:\n")) {
            assertOnlyEnvTestIsNotLoaded(content);
        }
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void namespace_withoutContentOrName_isSkipped() {
        for (String content : List.of("---\n", "kind: namespace\n", "name: ''\n", "name: '  '\n")) {
            LoadWithLog load = loadWithFile(ENV_TEST_NAMESPACE, content);

            assertThat(content, load.passport().environments(), hasSize(6));
            assertThat(content, environment(load.passport(), "env-test").namespaceDtos(), empty());
            assertThat(content, load.errors(), hasItem(containsString(ENV_TEST_NAMESPACE)));
        }
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void paramset_withoutContent_isSkipped() {
        String file = CLUSTER_DIR + "parameters/bss-my-app-deploy-ui-override.yaml";
        LoadWithLog load = loadWithFile(file, "---\n");

        assertThat(load.passport().environments(), hasSize(6));
        assertThat(environment(load.passport(), "env-test").paramsets().stream().map(Paramset::sourceName).toList(),
                containsInAnyOrder("bss-deploy-ui-override", "deploy-ui-override"));
        assertThat(load.errors(), hasItem(containsString(file)));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void globalParamset_withoutContent_doesNotRemoveEnvironments() {
        String file = "environments/parameters/deploy-ui-override.yaml";
        LoadWithLog load = loadWithFile(file, "---\n");

        assertThat(load.passport().environments(), hasSize(6));
        assertThat(environment(load.passport(), "env-test").paramsets().stream().map(Paramset::sourceName).toList(),
                containsInAnyOrder("bss-deploy-ui-override", "bss-my-app-deploy-ui-override"));
        assertThat(load.errors(), hasItem(containsString(file)));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void paramset_emptyApplicationItem_isSkipped() {
        String file = CLUSTER_DIR + "parameters/bss-my-app-deploy-ui-override.yaml";
        LoadWithLog load = loadWithFile(file, """
                applications:
                  -
                  - appName: my-app
                    parameters:
                      KEY: value
                """);

        assertThat(load.passport().environments(), hasSize(6));
        assertThat(environment(load.passport(), "env-test").paramsets(), hasItem(new Paramset(ParamsetContext.DEPLOYMENT,
                ParamsetLevel.APPLICATION, "bss", "my-app", Map.of("KEY", "value"), "bss-my-app-deploy-ui-override")));
        assertThat(load.errors(), hasItem(containsString(file)));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void unreadableFolder_marksProjectAsFailed_andDoesNotStopNextProjects() {
        Project broken = new Project("broken", "unreadable-folder",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn")),
                null, List.of(), List.of());
        Project next = new Project("next", "after-unreadable-folder",
                List.of(new InstanceRepository("gitrepo_with_unreachable_cluster", "main", "43", "cn")),
                null, List.of(), List.of());
        String lockedPath = CLUSTER_DIR + "env-test/locked";
        File lockedInStableFolder = new File(CLONE_ROOT
                + CloudPassportLoader.repositoryFolderName(broken, "gitrepo_with_cloudpassports"), lockedPath);
        changeClone("gitrepo_with_cloudpassports", dest -> {
            File locked = new File(dest, lockedPath);
            FileUtils.forceMkdir(locked);
            locked.setReadable(false);
            // root and file systems without POSIX permissions can read it anyway
            assumeFalse(locked.canRead());
        });
        try {
            CloudPassportLoadResult result = loader.loadCloudPassports(List.of(broken, next));

            assertThat(result.failedProjectIds(), contains("broken"));
            assertThat(result.cloudPassports().stream().map(CloudPassport::name).toList(), contains("unreachable-cluster"));
        } finally {
            lockedInStableFolder.setReadable(true);
        }
    }

    private static final String CLUSTER_CREDS = CLUSTER_DIR + "cloud-passport/test-cluster-creds.yml";

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void encryptedCreds_areDecryptedInMemory() throws IOException {
        useEncryptedCreds();
        when(sopsService.decrypt(any())).thenReturn("""
                cloud-deploy-sa-token:
                  type: secret
                  data:
                    secret: decrypted-token
                """.getBytes(StandardCharsets.UTF_8));
        Project project = new Project("1", "encrypted",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn")),
                null, List.of(), List.of());

        CloudPassportLoadResult result = loader.loadCloudPassports(List.of(project));

        assertThat(result.failedProjectIds(), empty());
        assertThat(result.cloudPassports().stream().map(CloudPassport::token).toList(), contains("decrypted-token"));
        Path clone = Path.of(CLONE_ROOT + CloudPassportLoader.repositoryFolderName(project, "gitrepo_with_cloudpassports"));
        assertThat(Files.readString(clone.resolve(CLUSTER_CREDS)), is(Files.readString(ENCRYPTED_CREDS)));
    }

    @Test
    @TestConfigProperty(key = "colly.eis.cloud.passport.folder", value = "target/test-cloud-passport-folder")
    void encryptedCreds_notDecrypted_leaveTokenEmpty_andLoadTheRest() throws IOException {
        useEncryptedCreds();
        when(sopsService.decrypt(any())).thenThrow(new SopsDecryptionException("wrong key"));
        Project broken = new Project("broken", "encrypted-wrong-key",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn")),
                null, List.of(), List.of());
        Project next = new Project("next", "after-encrypted",
                List.of(new InstanceRepository("gitrepo_with_unreachable_cluster", "main", "43", "cn")),
                null, List.of(), List.of());

        CloudPassportLoadResult result = loader.loadCloudPassports(List.of(broken, next));

        assertThat(result.failedProjectIds(), empty());
        assertThat(result.cloudPassports().stream().map(CloudPassport::name).toList(),
                contains("test-cluster", "unreachable-cluster"));
        CloudPassport withoutToken = result.cloudPassports().getFirst();
        assertThat(withoutToken.token(), is(""));
        assertThat(withoutToken.dashboardUrl(), is("https://dashboard.example.com"));
        assertThat(withoutToken.environments(), not(empty()));
    }

    private static final Path ENCRYPTED_CREDS = Path.of("..", "tests", "integration", "fixtures", "inventory-service", "encrypted-instance",
            "environments", "encrypted-cluster", "cloud-passport", "encrypted-cluster-creds.yml");

    private void useEncryptedCreds() throws IOException {
        byte[] encrypted = Files.readAllBytes(ENCRYPTED_CREDS);
        when(sopsService.isEncrypted(aryEq(encrypted))).thenReturn(true);
        changeClone("gitrepo_with_cloudpassports",
                dest -> FileUtils.copyFile(ENCRYPTED_CREDS.toFile(), new File(dest, CLUSTER_CREDS)));
    }

    @FunctionalInterface
    private interface CloneChange {
        void apply(File dest) throws IOException;
    }

    private record LoadWithLog(CloudPassport passport, List<String> errors) {
    }

    private void changeClone(String url, CloneChange change) {
        doAnswer(invocation -> {
            File dest = invocation.getArgument(3);
            FileUtils.copyDirectory(new File("src/test/resources/" + invocation.getArgument(0)), dest);
            if (url.equals(invocation.getArgument(0))) {
                change.apply(dest);
            }
            return null;
        }).when(gitService).cloneRepository(anyString(), any(), any(), any());
    }

    private LoadWithLog loadWithFile(String path, String content) {
        changeClone("gitrepo_with_cloudpassports",
                dest -> FileUtils.writeStringToFile(new File(dest, path), content, "UTF-8"));
        Project project = new Project("1", "broken-file",
                List.of(new InstanceRepository("gitrepo_with_cloudpassports", "main", "42", "cn")),
                null, List.of(), List.of());
        List<String> errors = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord logRecord) {
                if (logRecord.getLevel().intValue() >= Level.SEVERE.intValue()) {
                    errors.add(logRecord.getMessage() + " " + Arrays.toString(logRecord.getParameters()));
                }
            }

            @Override
            public void flush() {
                // nothing is buffered
            }

            @Override
            public void close() {
                // nothing to release
            }
        };
        Logger logger = Logger.getLogger("org.qubership.colly");
        logger.addHandler(handler);
        try {
            CloudPassportLoadResult result = loader.loadCloudPassports(List.of(project));
            assertThat(result.failedProjectIds(), empty());
            assertThat(result.cloudPassports(), hasSize(1));
            return new LoadWithLog(result.cloudPassports().getFirst(), errors);
        } finally {
            logger.removeHandler(handler);
        }
    }

    private void assertOnlyEnvTestIsNotLoaded(String definition) {
        LoadWithLog load = loadWithFile(ENV_TEST_DEFINITION, definition);

        assertThat(definition, load.passport().environments().stream().map(CloudPassportEnvironment::name).collect(toSet()),
                is(ENVS_EXCEPT_ENV_TEST));
        assertThat(definition, load.errors(), hasItem(containsString(ENV_TEST_DEFINITION)));
    }

    @Test
    void test_read_cloud_passport_data(@TempDir Path tempDir) throws IOException {
        String yaml = """
                cloud:
                  CLOUD_API_HOST: "api.example.com"
                  CLOUD_API_PORT: 443
                  CLOUD_PROTOCOL: "https"
                  CLOUD_DEPLOY_TOKEN: "tokenKey"
                  CLOUD_DASHBOARD_URL: https://dashboard.example.com
                  CMDB_URL: https://deployer.example.com
                cse:
                  MONITORING_NAMESPACE: "monitoring"
                  MONITORING_TYPE: "VictoriaDB"
                  MONITORING_EXT_MONITORING_QUERY_URL: "http://monitoring.example.com"
                dbaas:
                  API_DBAAS_ADDRESS: https://dbaas.example.com
                devops:
                  ARGOCD_URL: https://argo.example.com
                """;
        Path file = tempDir.resolve("data.yml");
        Files.writeString(file, yaml);

        CloudPassportData result = loader.parseCloudPassportDataFile(file);
        assertNotNull(result);
        assertThat(result.cloud().cloudApiHost(), equalTo("api.example.com"));
        assertThat(result.cloud().cloudApiPort(), equalTo("443"));
        assertThat(result.cloud().cloudProtocol(), equalTo("https"));
        assertThat(result.cloud().cloudCmdbUrl(), equalTo("https://deployer.example.com"));

        assertThat(result.cse().monitoringNamespace(), equalTo("monitoring"));
        assertThat(result.cse().monitoringType(), equalTo("VictoriaDB"));
        assertThat(result.cse().monitoringExtMonitoringQueryUrl(), equalTo("http://monitoring.example.com"));

        assertThat(result.dbaas().apiDBaaSAddress(), equalTo("https://dbaas.example.com"));
        assertThat(result.devops().argocdUrl(), equalTo("https://argo.example.com"));
    }

    @Test
    void testParseTokenFromCredsFile_validYaml(@TempDir Path tempDir) throws IOException {
        CloudData cloud = new CloudData(null, null, "tokenKey", null,
                null, null, null, null);

        CloudPassportData passportData = new CloudPassportData(cloud, null, null, null, null);

        String credsYaml = """
                tokenKey:
                  secret: "topsecret"
                """;
        Path credsFile = tempDir.resolve("creds.yml");
        Files.writeString(credsFile, credsYaml);

        String token = loader.parseTokenFromCredsFile(credsFile, passportData);
        assertEquals("topsecret", token);
    }

    @Test
    void testParseTokenFromCredsFile_missingSecretThrows(@TempDir Path tempDir) throws IOException {
        CloudData cloud = new CloudData(null, null, "missingKey", null,
                null, null, null, null);

        CloudPassportData passportData = new CloudPassportData(cloud, null, null, null, null);

        String yaml = """
                anotherKey:
                  secret: "data"
                """;
        Path file = tempDir.resolve("creds.yml");
        Files.writeString(file, yaml);

        assertThrows(RuntimeException.class, () -> loader.parseTokenFromCredsFile(file, passportData));
    }
}
