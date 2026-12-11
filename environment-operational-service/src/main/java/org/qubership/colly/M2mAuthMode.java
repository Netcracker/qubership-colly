package org.qubership.colly;

/**
 * Service-to-service authentication mode, set with {@code M2M_AUTH_MODE}.
 */
public enum M2mAuthMode {
    /** Keycloak client credentials only. */
    LEGACY,
    /** Projected ServiceAccount token; after a 401 to it, the Keycloak token until restart. */
    HYBRID,
    /** Projected ServiceAccount token only. */
    K8S
}
