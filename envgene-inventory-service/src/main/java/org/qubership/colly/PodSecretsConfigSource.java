package org.qubership.colly;

import io.quarkus.runtime.annotations.StaticInitSafe;
import io.smallrye.config.source.file.FileSystemConfigSource;
import org.eclipse.microprofile.config.spi.ConfigSource;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the files mounted from the Kubernetes Secrets into the pod as configuration
 * properties: the file name is the property name and the file content is the value.
 * The volume is mounted without {@code subPath}, so the kubelet updates the files when a
 * Secret changes; the services read them at startup and apply a rotated value on restart.
 * <p>
 * Registered via {@code META-INF/services/org.eclipse.microprofile.config.spi.ConfigSource}
 * and marked {@link StaticInitSafe}, so OIDC, Redis and the Git client see the values
 * during static initialisation.
 */
@StaticInitSafe
public class PodSecretsConfigSource implements ConfigSource {

    public static final int PRIORITY = 450;

    private static final List<String> DEFAULT_LOCATIONS = List.of(
            "/etc/secrets/pod-secrets/app",
            "/etc/secrets/pod-secrets/oidc");

    private final List<ConfigSource> sources;

    public PodSecretsConfigSource() {
        this(DEFAULT_LOCATIONS);
    }

    PodSecretsConfigSource(List<String> locations) {
        this.sources = locations.stream()
                .map(location -> new FileSystemConfigSource(new File(location), PRIORITY))
                .map(ConfigSource.class::cast)
                .toList();
    }

    @Override
    public String getName() {
        return "pod-secrets-config-source";
    }

    @Override
    public int getOrdinal() {
        return PRIORITY;
    }

    @Override
    public String getValue(String propertyName) {
        for (ConfigSource source : sources) {
            String value = source.getValue(propertyName);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    @Override
    public Map<String, String> getProperties() {
        Map<String, String> properties = new LinkedHashMap<>();
        for (ConfigSource source : sources) {
            source.getProperties().forEach(properties::putIfAbsent);
        }
        return properties;
    }

    @Override
    public Set<String> getPropertyNames() {
        return getProperties().keySet();
    }
}
