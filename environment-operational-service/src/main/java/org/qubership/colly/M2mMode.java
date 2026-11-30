package org.qubership.colly;

import com.netcracker.cloud.security.core.utils.k8s.M2MAuthMode;

import java.util.Locale;

/**
 * Resolves {@code M2M_AUTH_MODE} (PDPLDEVOPS-25309).
 * <p>
 * The value is read from the system property first and from the environment
 * second: production sets it as a container environment variable, while tests
 * (and a local run) can drive the mode through {@code -DM2M_AUTH_MODE=...}.
 * A missing or blank value means {@link M2MAuthMode#LEGACY}; any other value
 * stops the service, as the platform's 26.4 release notes require
 * (qubership-core-infra, doc/lts/26.4/m2m-auth-mode-release-notes.md).
 * <p>
 * The mode type is the platform's {@link M2MAuthMode} from k8s-utils. Only the
 * lookup differs from {@link M2MAuthMode#readFromEnv()}: that one reads the
 * environment only, and the tests need the system-property seam.
 */
final class M2mMode {

    private static final String M2M_AUTH_MODE = "M2M_AUTH_MODE";

    private M2mMode() {
    }

    static M2MAuthMode current() {
        String value = System.getProperty(M2M_AUTH_MODE);
        if (value == null || value.isBlank()) {
            value = System.getenv(M2M_AUTH_MODE);
        }
        if (value == null || value.isBlank()) {
            return M2MAuthMode.LEGACY;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "legacy" -> M2MAuthMode.LEGACY;
            case "hybrid" -> M2MAuthMode.HYBRID;
            case "k8s" -> M2MAuthMode.K8S;
            default -> throw new IllegalArgumentException(
                    M2M_AUTH_MODE + " has unsupported value \"" + value + "\": set it to legacy, hybrid, or k8s");
        };
    }
}
