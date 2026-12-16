package com.example.hr.common;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that the production Logback configuration uses Spring Boot 3.5 structured JSON
 * logging and emits strictly valid JSON even when messages contain quotes, backslashes,
 * newlines, MDC values, and multi-line exception stack traces.
 */
class ProductionLoggingConfigTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void structuredLogEncoderProducesValidJsonWithEscapedNewlinesQuotesAndStackTraces() throws Exception {
        LoggerContext context = new LoggerContext();
        context.putObject(Environment.class.getName(),
                new MockEnvironment().withProperty("spring.application.name", "hr-management-system"));
        Logger logger = context.getLogger("com.example.hr.test.JsonLog");

        StructuredLogEncoder encoder = new StructuredLogEncoder();
        encoder.setContext(context);
        encoder.setFormat("ecs");
        encoder.setCharset(StandardCharsets.UTF_8);
        encoder.start();

        try {
            RuntimeException root = new IllegalStateException("root \"quoted\" \\ failure\nline two");
            RuntimeException outer = new RuntimeException("outer\nerror\twith \"quotes\"", root);
            LoggingEvent event = new LoggingEvent(
                    Logger.FQCN,
                    logger,
                    Level.ERROR,
                    "Line 1 \"quoted\" \\ path\nLine 2",
                    outer,
                    null);
            event.setMDCPropertyMap(Map.of(RequestCorrelationFilter.MDC_KEY, "req-test-123"));
            event.prepareForDeferredProcessing();

            String line = new String(encoder.encode(event), StandardCharsets.UTF_8);
            assertThat(line).endsWith("\n");
            // Single NDJSON line (only the trailing newline).
            assertThat(line.trim()).doesNotContain("\n");

            JsonNode parsed = json.readTree(line);
            assertThat(parsed.path("log").path("level").asText()).isEqualTo("ERROR");
            assertThat(parsed.path("message").asText()).contains("Line 1 \"quoted\" \\ path\nLine 2");
            assertThat(parsed.path("requestId").asText()).isEqualTo("req-test-123");
            assertThat(parsed.path("error").path("stack_trace").asText())
                    .contains("IllegalStateException")
                    .contains("root \"quoted\" \\ failure");
        } finally {
            encoder.stop();
            context.stop();
        }
    }

    @Test
    void logbackSpringXmlConfiguresStructuredLogEncoderForProdProfile() throws Exception {
        String xml = new ClassPathResource("logback-spring.xml").getContentAsString(StandardCharsets.UTF_8);
        assertThat(xml).contains("<springProfile name=\"prod\">");
        assertThat(xml).contains("org.springframework.boot.logging.logback.StructuredLogEncoder");
        assertThat(xml).doesNotContain("PatternLayoutEncoder");
    }
}
