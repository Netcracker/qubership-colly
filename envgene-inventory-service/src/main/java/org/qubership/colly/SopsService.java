package org.qubership.colly;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Decrypts SOPS/age-encrypted YAML with the {@code sops} binary.
 * The content goes through stdin/stdout and the keys through the environment of the child process,
 * so neither reaches the disk or the process arguments.
 */
@ApplicationScoped
public class SopsService {

    static final String AGE_KEYS_PROPERTY = "colly.eis.sops.age-keys";
    private static final String SOPS_METADATA_FIELD = "sops";
    private static final ObjectMapper YAML_MAPPER = new ObjectMapper(new YAMLFactory());
    private static final int TIMEOUT_SECONDS = 30;
    // A post-quantum recipient is about 2000 characters long and is repeated in every sops error
    private static final Pattern LONG_RECIPIENT = Pattern.compile("(age1[a-z0-9]{12})[a-z0-9]+");

    @ConfigProperty(name = AGE_KEYS_PROPERTY)
    Optional<String> ageKeys;

    // An absolute path in the image: the private keys must not reach another "sops" found through PATH
    @ConfigProperty(name = "colly.eis.sops.binary")
    String sopsBinary;

    /**
     * @param yaml content of the file
     * @return whether the file has the top-level {@code sops} key
     * @throws IOException if the content is not valid YAML
     */
    public boolean isEncrypted(byte[] yaml) throws IOException {
        return YAML_MAPPER.readTree(yaml).has(SOPS_METADATA_FIELD);
    }

    /**
     * @param encryptedYaml content of the encrypted file
     * @return decrypted YAML
     * @throws SopsDecryptionException if the content cannot be decrypted with any of the configured keys
     */
    public byte[] decrypt(byte[] encryptedYaml) {
        String keys = ageKeys.filter(StringUtils::isNotBlank)
                .orElseThrow(() -> new SopsDecryptionException("no age private key is configured, set " + AGE_KEYS_PROPERTY));
        ProcessBuilder processBuilder = new ProcessBuilder(sopsBinary, "decrypt", "--input-type", "yaml", "--output-type", "yaml");
        Map<String, String> environment = processBuilder.environment();
        // Only the configured keys count, not SOPS_* variables of the service itself
        environment.keySet().removeIf(name -> name.startsWith("SOPS_"));
        environment.put("SOPS_AGE_KEY", keys);

        Process process;
        try {
            process = startProcess(processBuilder);
        } catch (IOException e) {
            throw new SopsDecryptionException("cannot run sops: " + e.getMessage(), e);
        }
        try {
            // Both streams are drained in parallel, otherwise a full pipe buffer blocks sops
            CompletableFuture<byte[]> output = CompletableFuture.supplyAsync(() -> readFully(process.getInputStream()));
            CompletableFuture<byte[]> error = CompletableFuture.supplyAsync(() -> readFully(process.getErrorStream()));
            writeInput(process, encryptedYaml);
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new SopsDecryptionException("sops timed out after " + TIMEOUT_SECONDS + " seconds");
            }
            if (process.exitValue() != 0) {
                throw new SopsDecryptionException("sops failed with exit code " + process.exitValue() + ": "
                        + toLogMessage(error.join()));
            }
            return output.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SopsDecryptionException("sops was interrupted", e);
        } finally {
            process.destroyForcibly();
        }
    }

    Process startProcess(ProcessBuilder processBuilder) throws IOException {
        return processBuilder.start();
    }

    private static void writeInput(Process process, byte[] input) {
        try (OutputStream stdin = process.getOutputStream()) {
            stdin.write(input);
        } catch (IOException e) {
            // sops exited before reading everything: its exit code and stderr tell why
        }
    }

    private static byte[] readFully(InputStream stream) {
        try (stream) {
            return stream.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String toLogMessage(byte[] stderr) {
        String singleLine = new String(stderr, StandardCharsets.UTF_8).replaceAll("[\\s|]+", " ").trim();
        return LONG_RECIPIENT.matcher(singleLine).replaceAll("$1...");
    }
}
