package br.com.oficina.billing.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanBuilder;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapGetter;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Continua o trace do produtor no consumo (spec 13 §1): o span do tratamento é filho do
 * {@code traceparent} do envelope e fica corrente, então o que for publicado durante o tratamento herda o
 * mesmo trace. Passos que dependem de uma pessoa ou do provedor de pagamento abrem outro trace; a OS
 * inteira é seguida por {@code saga.id}/{@code workorder.id}.
 */
@ApplicationScoped
public class MessageTracing {

    private static final TextMapGetter<Map<String, String>> GETTER = new TextMapGetter<>() {
        @Override
        public Iterable<String> keys(Map<String, String> carrier) {
            return carrier.keySet();
        }

        @Override
        public String get(Map<String, String> carrier, String key) {
            return carrier == null ? null : carrier.get(key);
        }
    };

    private final Tracer tracer;
    private final ObjectMapper mapper;

    public MessageTracing(Tracer tracer, ObjectMapper mapper) {
        this.tracer = tracer;
        this.mapper = mapper;
    }

    public <T> T process(String queue, String body, Supplier<T> handling) {
        JsonNode envelope = envelope(body);
        Span span = span(queue, envelope);
        try (Scope ignored = span.makeCurrent()) {
            return handling.get();
        } catch (RuntimeException e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.end();
        }
    }

    private Span span(String queue, JsonNode envelope) {
        Context parent = W3CTraceContextPropagator.getInstance().extract(Context.root(),
            Map.of("traceparent", envelope.path("traceparent").asText("")), GETTER);
        SpanBuilder builder = tracer.spanBuilder(queue + " process")
            .setParent(parent)
            .setSpanKind(SpanKind.CONSUMER)
            .setAttribute("messaging.system", "aws_sqs")
            .setAttribute("messaging.operation", "process")
            .setAttribute("messaging.destination.name", queue);
        attribute(builder, "messaging.message.id", envelope.path("messageId"));
        attribute(builder, "messaging.message.type", envelope.path("type"));
        attribute(builder, "saga.id", envelope.path("sagaId"));
        attribute(builder, "workorder.id", envelope.path("workOrderId"));
        attribute(builder, "workorder.number", envelope.path("orderNumber"));
        return builder.startSpan();
    }

    private static void attribute(SpanBuilder builder, String key, JsonNode value) {
        if (value.isValueNode() && !value.isNull()) {
            builder.setAttribute(key, value.asText());
        }
    }

    /** Corpo inválido não impede o span: o erro de decodificação acontece (e é registrado) dentro dele. */
    private JsonNode envelope(String body) {
        try {
            return mapper.readTree(body);
        } catch (JsonProcessingException e) {
            return mapper.createObjectNode();
        }
    }
}
