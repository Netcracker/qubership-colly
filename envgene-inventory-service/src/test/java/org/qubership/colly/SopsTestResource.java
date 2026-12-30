package org.qubership.colly;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import org.apache.commons.lang3.SystemUtils;

import java.io.File;
import java.util.Map;

/**
 * Makes the service under test use the sops binary that Maven downloads in generate-resources.
 */
public class SopsTestResource implements QuarkusTestResourceLifecycleManager {

    @Override
    public Map<String, String> start() {
        return Map.of("colly.eis.sops.binary", sopsBinary());
    }

    @Override
    public void stop() {
        // Nothing to stop
    }

    static String sopsBinary() {
        File binary = new File("target/tools/" + (SystemUtils.IS_OS_WINDOWS ? "windows-amd64" : "linux-amd64") + "/sops");
        if (!binary.isFile() || !binary.setExecutable(true)) {
            throw new IllegalStateException("Cannot use " + binary.getAbsolutePath() + ", run mvn generate-resources");
        }
        return binary.getAbsolutePath();
    }
}
