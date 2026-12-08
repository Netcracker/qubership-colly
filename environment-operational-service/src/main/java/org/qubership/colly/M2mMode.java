package org.qubership.colly;

import com.netcracker.cloud.security.core.utils.k8s.M2MAuthMode;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Resolves {@code M2M_AUTH_MODE}.
 * <p>
 * The value comes from the environment only, parsed by the platform
 * {@link M2MAuthMode#readFromEnv()}: a missing or blank value means
 * {@link M2MAuthMode#LEGACY}, any other value than legacy, hybrid or k8s fails
 * loudly. The mode is also resolved once at startup, so a misconfigured pod
 * stops there instead of failing on the first outgoing M2M call.
 * <p>
 * {@link #override(M2MAuthMode)} exists only for tests: the environment cannot
 * be set from Java, and every test class that drives the mode through it would
 * otherwise have to skip itself.
 */
final class M2mMode {

    private static final AtomicReference<M2MAuthMode> OVERRIDE = new AtomicReference<>();

    private M2mMode() {
    }

    /** Resolves the mode; throws {@link IllegalArgumentException} for an unsupported value. */
    static M2MAuthMode current() {
        M2MAuthMode overridden = OVERRIDE.get();
        return overridden != null ? overridden : M2MAuthMode.readFromEnv();
    }

    /** Startup check: resolves the mode once so a bad value stops the service. */
    static void verify() {
        current();
    }

    /** Test seam: pins the mode regardless of the environment. */
    static void override(M2MAuthMode mode) {
        OVERRIDE.set(mode);
    }

    /** Test seam: drops the pinned mode. */
    static void clearOverride() {
        OVERRIDE.set(null);
    }
}
