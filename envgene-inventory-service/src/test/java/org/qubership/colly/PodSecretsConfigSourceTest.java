package org.qubership.colly;

import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PodSecretsConfigSourceTest {

    @Test
    void filesFromBothLocationsBecomeProperties(@TempDir Path tmp) throws Exception {
        Path app = Files.createDirectories(tmp.resolve("app"));
        Path oidc = Files.createDirectories(tmp.resolve("oidc"));
        Files.writeString(app.resolve("quarkus.redis.password"), "redis-secret\n");
        Files.writeString(oidc.resolve("quarkus.oidc.client-id"), "colly-client\r\n");

        PodSecretsConfigSource source = new PodSecretsConfigSource(List.of(app.toString(), oidc.toString()));

        assertEquals("redis-secret", source.getValue("quarkus.redis.password"));
        assertEquals("colly-client", source.getValue("quarkus.oidc.client-id"));
        assertEquals(Set.of("quarkus.redis.password", "quarkus.oidc.client-id"), source.getPropertyNames());
        assertEquals(PodSecretsConfigSource.PRIORITY, source.getOrdinal());
        assertEquals("pod-secrets-config-source", source.getName());
    }

    @Test
    void nestedKubernetesAtomicWriterDirectoryIsIgnored(@TempDir Path tmp) throws Exception {
        Path app = Files.createDirectories(tmp.resolve("app"));
        Path oldRevision = Files.createDirectories(app.resolve("..2026_01_01"));
        Files.writeString(oldRevision.resolve("quarkus.redis.username"), "old-user");
        Files.writeString(app.resolve("quarkus.redis.username"), "current-user");

        PodSecretsConfigSource source = new PodSecretsConfigSource(List.of(app.toString()));

        assertEquals("current-user", source.getValue("quarkus.redis.username"));
        assertEquals(Set.of("quarkus.redis.username"), source.getPropertyNames());
    }

    @Test
    void duplicateAcrossLocationsFirstLocationWins(@TempDir Path tmp) throws Exception {
        Path app = Files.createDirectories(tmp.resolve("app"));
        Path oidc = Files.createDirectories(tmp.resolve("oidc"));
        Files.writeString(app.resolve("test.property"), "first");
        Files.writeString(oidc.resolve("test.property"), "second");

        PodSecretsConfigSource source = new PodSecretsConfigSource(List.of(app.toString(), oidc.toString()));

        assertEquals("first", source.getValue("test.property"));
        assertEquals(Map.of("test.property", "first"), source.getProperties());
    }

    @Test
    void missingLocationsContributeNothing(@TempDir Path tmp) {
        PodSecretsConfigSource source = new PodSecretsConfigSource(
                List.of(tmp.resolve("missing-a").toString(), tmp.resolve("missing-b").toString()));

        assertTrue(source.getPropertyNames().isEmpty());
        assertNull(source.getValue("quarkus.redis.password"));
    }

    @Test
    void gitTokensFromFilesResolveAsConfigMap(@TempDir Path tmp) throws Exception {
        Path app = Files.createDirectories(tmp.resolve("app"));
        Files.writeString(app.resolve("colly.eis.git.tokens.cn"), "cn-token");
        Files.writeString(app.resolve("colly.eis.git.tokens.mb"), "mb-token");

        var config = new SmallRyeConfigBuilder()
                .withSources(new PodSecretsConfigSource(List.of(app.toString())))
                .build();

        Map<String, String> tokens = config.getOptionalValues("colly.eis.git.tokens", String.class, String.class)
                .orElseThrow();
        assertEquals(Map.of("cn", "cn-token", "mb", "mb-token"), tokens);
    }

    @Test
    void registeredViaServiceLoader() {
        boolean found = ServiceLoader.load(org.eclipse.microprofile.config.spi.ConfigSource.class).stream()
                .anyMatch(provider -> provider.type() == PodSecretsConfigSource.class);
        assertTrue(found);
    }
}
