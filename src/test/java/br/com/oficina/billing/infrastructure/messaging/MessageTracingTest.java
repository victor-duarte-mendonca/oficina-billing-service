package br.com.oficina.billing.infrastructure.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class MessageTracingTest {

    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String PARENT_ID = "00f067aa0ba902b7";

    private final InMemorySpanExporter exporter = InMemorySpanExporter.create();
    private final SdkTracerProvider provider = SdkTracerProvider.builder()
        .addSpanProcessor(SimpleSpanProcessor.create(exporter))
        .build();
    private final MessageTracing tracing = new MessageTracing(provider.get("test"), new ObjectMapper());

    @AfterEach
    void close() {
        provider.close();
    }

    @Test
    void continuesTheProducerTraceAndKeepsItCurrent() {
        String body = "{\"traceparent\":\"00-" + TRACE_ID + "-" + PARENT_ID + "-01\",\"sagaId\":\"s-1\",\"workOrderId\":7}";

        String current = tracing.process("queue", body, () -> Span.current().getSpanContext().getTraceId());

        assertEquals(TRACE_ID, current);
        SpanData span = exporter.getFinishedSpanItems().get(0);
        assertEquals(PARENT_ID, span.getParentSpanId());
        assertEquals("queue process", span.getName());
        assertEquals("s-1", span.getAttributes().asMap().entrySet().stream()
            .filter(entry -> entry.getKey().getKey().equals("saga.id"))
            .map(entry -> entry.getValue().toString()).findFirst().orElseThrow());
    }

    @Test
    void startsANewTraceWhenTheBodyHasNoContextAndRecordsFailures() {
        assertThrows(IllegalStateException.class, () -> tracing.process("queue", "not json", () -> {
            throw new IllegalStateException("boom");
        }));

        SpanData span = exporter.getFinishedSpanItems().get(0);
        assertEquals("0000000000000000", span.getParentSpanId());
        assertEquals(StatusCode.ERROR, span.getStatus().getStatusCode());
    }
}
