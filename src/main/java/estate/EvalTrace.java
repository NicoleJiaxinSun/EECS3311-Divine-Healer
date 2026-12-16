package estate;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import io.opentelemetry.api.trace.*;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.ContextKey;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.trace.*;
import io.opentelemetry.sdk.trace.data.SpanData;
import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** Synchronous game calls share only this input's tracer. Export the completed batch once. */
final class EvalTrace implements AutoCloseable {
    private static final ContextKey<Tracer> ACTIVE = ContextKey.named("estate.eval");
    private static final Gson JSON = new Gson();
    private final List<SpanData> spans = new ArrayList<>();
    private final SdkTracerProvider provider = SdkTracerProvider.builder()
            .addSpanProcessor(new SpanProcessor() {
                public void onStart(Context parent, ReadWriteSpan span) {}
                public boolean isStartRequired() { return false; }
                public void onEnd(ReadableSpan span) { spans.add(span.toSpanData()); }
                public boolean isEndRequired() { return true; }
            }).build();

    String invoke(Supplier<String> action) {
        Tracer tracer = provider.get("estate.eval");
        Span root = tracer.spanBuilder("invoke_agent estate").startSpan();
        root.setAttribute("gen_ai.operation.name", "invoke_agent");
        try (var scope = Context.current().with(ACTIVE, tracer).with(root).makeCurrent()) {
            return action.get();
        } finally {
            root.end();
        }
    }

    static LLMClient observe(LLMClient client) {
        return (instructions, input) -> {
            Tracer tracer = Context.current().get(ACTIVE);
            if (tracer == null) return client.generate(instructions, input);
            Span span = tracer.spanBuilder("chat deepseek-flash").setSpanKind(SpanKind.CLIENT).startSpan();
            span.setAttribute("gen_ai.operation.name", "chat");
            span.setAttribute("gen_ai.request.model", "deepseek-flash");
            span.setAttribute("gen_ai.input.messages", JSON.toJson(List.of(
                    Map.of("role", "system", "content", instructions),
                    Map.of("role", "user", "content", input))));
            try {
                var result = client.generate(instructions, input);
                span.setAttribute("gen_ai.output.messages", JSON.toJson(List.of(
                        Map.of("role", "assistant", "content", result.toString()))));
                return result;
            } catch (IOException e) {
                span.setStatus(StatusCode.ERROR);
                throw e;
            } finally {
                span.end();
            }
        };
    }

    static ActionResult execute(String action, Supplier<ActionResult> command) {
        Tracer tracer = Context.current().get(ACTIVE);
        if (tracer == null) return command.get();
        String name = action.split(" ", 2)[0];
        Span span = tracer.spanBuilder("execute_tool " + name).startSpan();
        span.setAttribute("gen_ai.operation.name", "execute_tool");
        span.setAttribute("gen_ai.tool.name", name);
        span.setAttribute("gen_ai.tool.call.arguments", JSON.toJson(Map.of("command", action)));
        try {
            ActionResult result = command.get();
            span.setAttribute("gen_ai.tool.call.result", JSON.toJson(result));
            return result;
        } finally {
            span.end();
        }
    }

    boolean deliver(JsonElement settings) {
        if (settings == null || !settings.isJsonObject() || spans.isEmpty()) return false;
        try {
            var config = settings.getAsJsonObject();
            String url = config.get("OTEL_EXPORTER_OTLP_TRACES_ENDPOINT").getAsString();
            String protocol = config.get("OTEL_EXPORTER_OTLP_TRACES_PROTOCOL").getAsString();
            String header = config.get("OTEL_EXPORTER_OTLP_TRACES_HEADERS").getAsString();
            if (!url.matches("http://127[.]0[.]0[.]1:[0-9]+/v1/traces")
                    || !"http/protobuf".equals(protocol) || !header.startsWith("Authorization=Bearer ")) {
                return false;
            }
            try (var exporter = OtlpHttpSpanExporter.builder().setEndpoint(url)
                    .addHeader("Authorization", header.substring("Authorization=".length()))
                    .setTimeout(Duration.ofSeconds(3)).build()) {
                return exporter.export(spans).join(4, TimeUnit.SECONDS).isSuccess();
            }
        } catch (RuntimeException error) {
            System.err.println("Trace unavailable. Returning game output.");
            return false;
        }
    }

    public void close() { provider.close(); }
}
