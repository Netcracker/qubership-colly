package org.qubership.colly;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.SystemUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Downloads the sops version of the Dockerfile once per machine and makes the service under test use it.
 */
public class SopsTestResource implements QuarkusTestResourceLifecycleManager {

    // The Dockerfile holds the checksum for linux.amd64. Update these from the sops release page when the version changes.
    private static final Map<String, String> OTHER_CHECKSUMS = Map.of(
            "amd64.exe", "a4a9a398858fe8b2ef72d9686d930bf7c5cece9be74ad83ac3b53cfdd70e6b1c",
            "darwin.amd64", "42162d5cef10b74fcf80a045a70e658d7ce6e63d6ea1be6f347e44015714468d",
            "darwin.arm64", "b97c0d434aab577dc40310e8d22ff9e45eef4c80638ab978daae9b4681c59286",
            "linux.arm64", "53b0abacd38ef1b12a66d6c100956691b9cefce018d91f81e73ddf7438b94d77");
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 60_000;

    @Override
    public Map<String, String> start() {
        try {
            return Map.of("colly.eis.sops.binary", sopsBinary().toString());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot prepare sops for the tests", e);
        }
    }

    @Override
    public void stop() {
        // The binary stays in the cache for the next run
    }

    private static Path sopsBinary() throws IOException {
        String dockerfile = Files.readString(Path.of("Dockerfile"));
        String version = dockerfileArg(dockerfile, "SOPS_VERSION");
        String platform = platform();
        String checksum = platform.equals("linux.amd64") ? dockerfileArg(dockerfile, "SOPS_SHA256") : OTHER_CHECKSUMS.get(platform);
        String fileName = "sops-" + version + "." + platform;
        Path binary = Path.of(System.getProperty("user.home"), ".cache", "colly-tests", fileName);
        if (Files.exists(binary) && sha256(binary).equals(checksum)) {
            return binary;
        }

        Files.createDirectories(binary.getParent());
        // Not directly to the final name: an interrupted download must not look like a ready binary
        Path download = Files.createTempFile(binary.getParent(), "download-", fileName);
        try {
            URL url = URI.create("https://github.com/getsops/sops/releases/download/" + version + "/" + fileName).toURL();
            FileUtils.copyURLToFile(url, download.toFile(), CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS);
            String actual = sha256(download);
            if (!actual.equals(checksum)) {
                throw new IOException("Checksum of " + url + " is " + actual + ", expected " + checksum);
            }
            if (!download.toFile().setExecutable(true)) {
                throw new IOException("Cannot make " + download + " executable");
            }
            return Files.move(download, binary, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(download);
        }
    }

    private static String platform() {
        if (SystemUtils.IS_OS_WINDOWS) {
            return "amd64.exe";
        }
        return (SystemUtils.IS_OS_MAC ? "darwin." : "linux.") + (SystemUtils.OS_ARCH.equals("aarch64") ? "arm64" : "amd64");
    }

    private static String dockerfileArg(String dockerfile, String name) throws IOException {
        Matcher matcher = Pattern.compile("(?m)^ARG " + name + "=(\\S+)").matcher(dockerfile);
        if (!matcher.find()) {
            throw new IOException("No ARG " + name + " in the Dockerfile");
        }
        return matcher.group(1);
    }

    private static String sha256(Path file) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
