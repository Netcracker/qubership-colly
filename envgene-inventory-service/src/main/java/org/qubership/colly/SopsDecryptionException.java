package org.qubership.colly;

/**
 * A SOPS-encrypted file cannot be decrypted: no key, a wrong key, a damaged file or a problem with the sops binary.
 */
public class SopsDecryptionException extends RuntimeException {

    public SopsDecryptionException(String message) {
        super(message);
    }

    public SopsDecryptionException(String message, Throwable cause) {
        super(message, cause);
    }
}
