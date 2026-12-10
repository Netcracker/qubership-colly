package org.qubership.colly;

/**
 * Service-to-service authentication mode, set with {@code M2M_AUTH_MODE}.
 */
public enum M2mAuthMode {
    /** Keycloak client credentials only. */
    LEGACY,
    /** Projected ServiceAccount token, retried once with the Keycloak token on 401. */
    HYBRID,
    /** Projected ServiceAccount token only. */
    K8S
}
