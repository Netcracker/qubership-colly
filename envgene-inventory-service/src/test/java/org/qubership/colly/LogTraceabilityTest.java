package org.qubership.colly;

import io.quarkus.test.junit.QuarkusTest;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jboss.logmanager.ExtLogRecord;
import org.jboss.logmanager.formatters.PatternFormatter;
import org.junit.jupiter.api.Test;

import java.util.logging.Level;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Release log-traceability validation gate, format half.
 *
 * The checker matches each log line with regexes anchored to the start of the line: the line
 * must start with [requestId=...] [tenant_id=...] [thread=...] [class=...] (field values may be
 * empty). This test renders a sample line through the exact console format this service has
 * configured (quarkus.log.console.format, with the same jboss-logmanager PatternFormatter the
 * running console handler uses) and asserts the checker's rules. If the property is removed or the
 * fields are reordered, this fails here instead of at the next release run.
 *
 * <p>The requestId/tenant_id values are filled in by the shared RequestTraceFilter in
 * colly-common; its behavior is covered by RequestTraceFilterTest there. This service only has to
 * keep that jar indexed (quarkus.index-dependency.colly-common.*) and the format below.</p>
 */
@QuarkusTest
@SuppressWarnings("java:S8786") // the regexes below are the release checker's verbatim rules, not our code
class LogTraceabilityTest {

    // The release checker's anchored regexes, verbatim from its report. Do not "simplify" them:
    // their whole purpose is to pin what the release check really accepts.
    private static final Pattern REQUEST_ID = Pattern.compile("^\\s{0,}\\[\\s{0,}(requestId\\s*=\\s*[^\\]]*|x_request_id\\s*=\\s*[^\\]]*|request_id\\s*=\\s*[^\\]]*)\\s{0,}\\][\\s\\S]*$");
    private static final Pattern TENANT_ID = Pattern.compile("^\\s{0,}\\[[^\\]]+\\]\\s{0,}\\[\\s{0,}(tenant_id\\s*=\\s*[^\\]]*)\\s{0,}\\][\\s\\S]*$");
    private static final Pattern THREAD = Pattern.compile("^\\s{0,}\\[[^\\]]+\\]\\s{0,}\\[[^\\]]+\\]\\s{0,}\\[\\s{0,}(thread\\s*=\\s*(.*?))\\s{0,}\\][\\s\\S]*$");
    private static final Pattern CLASS_NAME = Pattern.compile("^\\s{0,}\\[[^\\]]+\\]\\s{0,}\\[[^\\]]+\\]\\s{0,}\\[[^\\]]+\\]\\s{0,}\\[\\s{0,}(class\\s*=\\s*[^\\]]*)\\s{0,}\\][\\s\\S]*$");
    // The timestamp/loglevel checks are not anchored: the time and a level keyword must be present in the line.
    private static final Pattern TIMESTAMP = Pattern.compile("\\d{4}-\\d{2}-\\d{2}[ T]\\d{2}:\\d{2}:\\d{2}[.,]\\d{3}");
    private static final Pattern LEVEL = Pattern.compile("\\b(INFO|ERROR|WARN|warning|DEBUG|FATAL)\\b");

    @Test
    void console_format_carries_the_trace_fields_the_checker_requires() {
        String line = formatLine("sample message for the traceability check");
        assertAll(line,
                () -> assertTrue(REQUEST_ID.matcher(line).matches(), "requestid"),
                () -> assertTrue(TENANT_ID.matcher(line).matches(), "tenantid"),
                () -> assertTrue(THREAD.matcher(line).matches(), "threadid"),
                () -> assertTrue(CLASS_NAME.matcher(line).matches(), "classname"),
                () -> assertTrue(TIMESTAMP.matcher(line).find(), "timestamp"),
                () -> assertTrue(LEVEL.matcher(line).find(), "loglevel"));
    }

    private static String formatLine(String message) {
        String pattern = ConfigProvider.getConfig()
                .getOptionalValue("quarkus.log.console.format", String.class)
                .orElseThrow(() -> new AssertionError(
                        "quarkus.log.console.format is not set; the log-traceability validation would fail"));
        PatternFormatter formatter = new PatternFormatter(pattern);
        ExtLogRecord logRecord = new ExtLogRecord(Level.INFO, message, "org.qubership.colly.LogTraceabilityTest");
        return formatter.format(logRecord).stripTrailing();
    }
}
