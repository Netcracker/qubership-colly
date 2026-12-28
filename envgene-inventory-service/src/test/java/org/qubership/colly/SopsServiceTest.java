package org.qubership.colly;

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
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit checks that do not run the sops binary. Real decryption, wrong or malformed keys
 * and changed files are covered by the integration tests in {@code tests/integration/}.
 */
class SopsServiceTest {

    private static final Path ENCRYPTED_CREDS = Path.of("..", "tests", "integration", "fixtures", "inventory-service", "encrypted-instance",
            "environments", "encrypted-cluster", "cloud-passport", "encrypted-cluster-creds.yml");

    private byte[] encrypted;

    @BeforeEach
    void setUp() throws IOException {
        encrypted = Files.readAllBytes(ENCRYPTED_CREDS);
    }

    @Test
    void isEncrypted_byTopLevelSopsKey() throws Exception {
        SopsService service = service(null, processBuilder -> mockProcess(0, new byte[0], new byte[0]));

        assertTrue(service.isEncrypted(encrypted));
        assertFalse(service.isEncrypted("token:\n  data:\n    sops: value\n".getBytes(StandardCharsets.UTF_8)));
        assertFalse(service.isEncrypted(new byte[0]));
    }

    @Test
    void decrypt_withoutKey_namesTheProperty() {
        for (String keys : new String[]{null, "", " \n"}) {
            SopsService service = service(keys, processBuilder -> mockProcess(0, new byte[0], new byte[0]));
            SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(encrypted));
            assertThat(e.getMessage(), containsString("colly.eis.sops.age-keys"));
        }
    }

    @Test
    void decrypt_writesInputPassesKeyInEnvironmentAndReturnsOutput() throws Exception {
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
    void decrypt_nonZeroExitCode_reportsCollapsedStderr() throws Exception {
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
    void decrypt_timeout_reportsTimeoutAndDestroysProcess() throws Exception {
        Process process = mockProcess(0, new byte[0], new byte[0]);
        when(process.waitFor(anyLong(), any(TimeUnit.class))).thenReturn(false);
        SopsService service = service("key", processBuilder -> process);

        SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(new byte[]{1}));

        assertThat(e.getMessage(), containsString("sops timed out after 30 seconds"));
        verify(process).destroyForcibly();
    }

    @Test
    void decrypt_ignoresInputWriteFailureAndUsesProcessResult() throws Exception {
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
    void decrypt_interrupted_restoresFlagAndWrapsException() throws Exception {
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

    private static Process mockProcess(int exitCode, byte[] stdout, byte[] stderr) throws IOException {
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
