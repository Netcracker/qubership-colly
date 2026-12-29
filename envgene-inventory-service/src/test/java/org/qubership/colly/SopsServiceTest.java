package org.qubership.colly;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Runs the real sops binary, see {@link SopsTestResource}. Failures of the process itself are checked with a mock process.
 * The keys were generated for this test only, the file is encrypted for CLASSIC and POST_QUANTUM.
 */
class SopsServiceTest {

    static final String CLASSIC = "AGE-SECRET-KEY-1CLHWD90XWV3L23WDYVJ5TSC3HU3MEAFJ5W75YTEHMHRAEP8LH2VSYZVP3J"; // gitleaks:allow
    private static final String POST_QUANTUM = "AGE-SECRET-KEY-PQ-1JAUL2XLZRXFE4WSSNSNSPCQGPHEMFSU2DTGAK6NKN7Q73WFSZX8QCV3JJG"; // gitleaks:allow
    private static final String NOT_A_RECIPIENT = "AGE-SECRET-KEY-1KY72ZVJ4RC0KT3XYQWRLLC0T5F7Z0SMWNNNFVP3AQ8VGW4CSF6KQGV0VUJ"; // gitleaks:allow
    private static final String TOKEN = "some_token_for_test_cluster";

    private static String sopsBinary;

    private final ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
    private byte[] encrypted;

    @BeforeAll
    static void prepareSops() throws IOException {
        sopsBinary = SopsTestResource.sopsBinary().toString();
    }

    @BeforeEach
    void setUp() throws IOException {
        encrypted = Files.readAllBytes(Path.of("src/test/resources/gitrepo_with_encrypted_cloudpassports/"
                + "environments/encrypted-cluster/cloud-passport/encrypted-cluster-creds.yml"));
    }

    @Test
    void isEncrypted_byTopLevelSopsKey() throws IOException {
        SopsService service = service(null);

        assertTrue(service.isEncrypted(encrypted));
        assertFalse(service.isEncrypted("token:\n  data:\n    sops: value\n".getBytes(StandardCharsets.UTF_8)));
        assertFalse(service.isEncrypted(new byte[0]));
    }

    @Test
    void decrypt_withAnyRecipientKey() throws IOException {
        for (String key : new String[]{CLASSIC, POST_QUANTUM}) {
            assertDecrypted(service(key));
        }
    }

    @Test
    void decrypt_withSeveralKeys_usesTheMatchingOne() throws IOException {
        assertDecrypted(service(NOT_A_RECIPIENT + "\n" + CLASSIC));
        assertDecrypted(service("# created: 2026-01-01\n" + CLASSIC + "\n\n" + NOT_A_RECIPIENT + "\n"));
    }

    @Test
    void decrypt_withoutKey_namesTheProperty() {
        for (String keys : new String[]{null, "", " \n"}) {
            SopsService service = service(keys);
            SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(encrypted));
            assertThat(e.getMessage(), containsString("colly.eis.sops.age-keys"));
        }
    }

    @Test
    void decrypt_withWrongKey_failsWithShortMessageWithoutKey() {
        SopsService service = service(NOT_A_RECIPIENT);

        SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(encrypted));

        assertThat(e.getMessage(), containsString("did not match any of the recipients"));
        assertThat(e.getMessage(), not(containsString("AGE-SECRET-KEY")));
        assertThat(e.getMessage().length(), lessThan(2000));
    }

    @Test
    void decrypt_malformedKey_isNotPrinted() {
        String malformed = CLASSIC.substring(0, CLASSIC.length() - 1) + "!";
        SopsService service = service(malformed);

        SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(encrypted));

        assertThat(e.getMessage(), containsString("failed to parse"));
        assertThat(e.getMessage(), not(containsString(malformed)));
    }

    @Test
    void decrypt_changedFile_fails() {
        byte[] changed = new String(encrypted, StandardCharsets.UTF_8)
                .replaceFirst("type: secret", "type: changed").getBytes(StandardCharsets.UTF_8);
        SopsService service = service(CLASSIC);

        SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(changed));

        assertThat(e.getMessage(), containsString("MAC mismatch"));
    }

    @Test
    void decrypt_writesInputPassesKeyInEnvironmentAndReturnsOutput() {
        ByteArrayOutputStream writtenInput = new ByteArrayOutputStream();
        Process process = mockProcess(0, "decrypted: yaml\n".getBytes(StandardCharsets.UTF_8), new byte[0]);
        when(process.getOutputStream()).thenReturn(writtenInput);
        AtomicReference<ProcessBuilder> capturedBuilder = new AtomicReference<>();
        SopsService service = service("key-one\nkey-two", processBuilder -> {
            capturedBuilder.set(processBuilder);
            return process;
        });

        byte[] decrypted = service.decrypt("encrypted-yaml".getBytes(StandardCharsets.UTF_8));

        assertArrayEquals("decrypted: yaml\n".getBytes(StandardCharsets.UTF_8), decrypted);
        assertThat(writtenInput.toString(StandardCharsets.UTF_8), is("encrypted-yaml"));
        assertThat(capturedBuilder.get().command(),
                contains("/usr/local/bin/sops", "decrypt", "--input-type", "yaml", "--output-type", "yaml"));
        assertThat(capturedBuilder.get().environment().get("SOPS_AGE_KEY"), is("key-one\nkey-two"));
        verify(process).destroyForcibly();
    }

    @Test
    void decrypt_nonZeroExitCode_reportsCollapsedStderr() {
        String longRecipient = "age1" + "abcdefghijkl" + "x".repeat(100);
        String stderr = "  Error for " + longRecipient + "\n second line ";
        Process process = mockProcess(51, new byte[0], stderr.getBytes(StandardCharsets.UTF_8));
        SopsService service = service("key", processBuilder -> process);

        SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(new byte[]{1}));

        assertThat(e.getMessage(), containsString("sops failed with exit code 51:"));
        assertThat(e.getMessage(), containsString("age1abcdefghijkl..."));
        assertThat(e.getMessage(), not(containsString(longRecipient)));
        assertThat(e.getMessage(), not(containsString("\n")));
        verify(process).destroyForcibly();
    }

    @Test
    void decrypt_binaryCannotStart_wrapsIOException() {
        IOException failure = new IOException("No such file");
        SopsService service = service("key", processBuilder -> {
            throw failure;
        });

        SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(new byte[]{1}));

        assertThat(e.getMessage(), containsString("cannot run sops: No such file"));
        assertThat(e.getCause(), sameInstance(failure));
    }

    @Test
    void decrypt_timeout_reportsTimeoutAndDestroysProcess() throws InterruptedException {
        Process process = mockProcess(0, new byte[0], new byte[0]);
        when(process.waitFor(anyLong(), any(TimeUnit.class))).thenReturn(false);
        SopsService service = service("key", processBuilder -> process);

        SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(new byte[]{1}));

        assertThat(e.getMessage(), containsString("sops timed out after 30 seconds"));
        verify(process).destroyForcibly();
    }

    @Test
    void decrypt_ignoresInputWriteFailureAndUsesProcessResult() {
        Process process = mockProcess(0, "result".getBytes(StandardCharsets.UTF_8), new byte[0]);
        when(process.getOutputStream()).thenReturn(new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("closed");
            }
        });
        SopsService service = service("key", processBuilder -> process);

        byte[] decrypted = service.decrypt(new byte[]{1});

        assertArrayEquals("result".getBytes(StandardCharsets.UTF_8), decrypted);
    }

    @Test
    void decrypt_interrupted_restoresFlagAndWrapsException() throws InterruptedException {
        Process process = mockProcess(0, new byte[0], new byte[0]);
        when(process.waitFor(anyLong(), any(TimeUnit.class))).thenThrow(new InterruptedException("stop"));
        SopsService service = service("key", processBuilder -> process);

        try {
            SopsDecryptionException e = assertThrows(SopsDecryptionException.class,
                    () -> service.decrypt(new byte[]{1}));
            assertThat(e.getMessage(), containsString("sops was interrupted"));
            assertThat(e.getCause(), is(instanceOf(InterruptedException.class)));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    private void assertDecrypted(SopsService service) throws IOException {
        byte[] decrypted = service.decrypt(encrypted);

        assertEquals(TOKEN, mapper.readTree(decrypted).at("/cloud-deploy-sa-token/data/secret").asText());
        assertFalse(service.isEncrypted(decrypted));
    }

    private static SopsService service(String keys) {
        SopsService service = new SopsService();
        service.ageKeys = Optional.ofNullable(keys);
        service.sopsBinary = sopsBinary;
        return service;
    }

    private static Process mockProcess(int exitCode, byte[] stdout, byte[] stderr) {
        Process process = mock(Process.class);
        when(process.getOutputStream()).thenReturn(new ByteArrayOutputStream());
        when(process.getInputStream()).thenReturn(new ByteArrayInputStream(stdout));
        when(process.getErrorStream()).thenReturn(new ByteArrayInputStream(stderr));
        try {
            when(process.waitFor(anyLong(), any(TimeUnit.class))).thenReturn(true);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        when(process.exitValue()).thenReturn(exitCode);
        return process;
    }

    private static SopsService service(String keys, ProcessStarter processStarter) {
        SopsService service = new SopsService() {
            @Override
            Process startProcess(ProcessBuilder processBuilder) throws IOException {
                return processStarter.start(processBuilder);
            }
        };
        service.ageKeys = Optional.ofNullable(keys);
        service.sopsBinary = "/usr/local/bin/sops";
        return service;
    }

    @FunctionalInterface
    private interface ProcessStarter {
        Process start(ProcessBuilder processBuilder) throws IOException;
    }
}
