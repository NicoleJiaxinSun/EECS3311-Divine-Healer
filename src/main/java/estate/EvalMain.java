package estate;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** One process and one real game per KUMA Case. */
public final class EvalMain {
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private static final Set<String> COMMANDS = Set.of("act", "goal", "talk-ai", "plan", "event",
            "help", "history", "status", "events", "evidence", "recap", "order");
    private static final Pattern DIRECT = Pattern.compile(
            "(?:inspect|talk)\\s+\\w+|submit\\s+\\w+\\s+\\w+|appoint|allocate\\s+\\S+\\s+\\w+",
            Pattern.CASE_INSENSITIVE);
    private record Response(String id, String output, boolean telemetry_export_ok) {}

    public static void main(String[] args) {
        if (args.length != 1 || !"--eval-session".equals(args[0])) {
            System.err.println("Usage: java -jar my-agent.jar --eval-session");
            System.exit(2);
        }
        try (var in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
             var out = new PrintWriter(System.out, true, StandardCharsets.UTF_8)) {
            serve(in, out, new DeepSeekAdapter(System.getenv("DEEPSEEK_API_KEY")));
        } catch (Exception failure) {
            System.err.println("Evaluation failed. Check the JSON request and agent configuration.");
            System.exit(1);
        }
    }

    static void serve(BufferedReader in, PrintWriter out, LLMClient model) throws IOException {
        GameSession game = new GameSession(EvalTrace.observe(model));
        String line;
        while ((line = in.readLine()) != null) {
            JsonObject request = JSON.fromJson(line, JsonObject.class);
            String id = text(request, "id");
            String input = text(request, "input");
            try (var trace = new EvalTrace()) {
                String answer = trace.invoke(() -> answer(game, input));
                boolean delivered = trace.deliver(request.get("otlp"));
                out.println(JSON.toJson(new Response(id, answer, delivered)));
                if (out.checkError()) throw new IOException("Response pipe closed");
            }
        }
    }

    private static String text(JsonObject request, String key) throws IOException {
        var value = request.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IOException("Expected a string field");
        }
        return value.getAsString();
    }

    private static String answer(GameSession game, String input) {
        String line = input.strip();
        if (line.isEmpty()) return "Enter a game action or goal.";
        String verb = line.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        // The evaluation process must not expose arbitrary host paths to generated inputs.
        if (verb.equals("save") || verb.equals("load")) return "File access is disabled in evaluation.";
        if (verb.equals("help")) return GameSession.HELP.replace("save <path>, load <path>, ", "");
        if (!COMMANDS.contains(verb) && !DIRECT.matcher(line).matches()) line = "act " + line;
        return String.join("\n", game.run(line));
    }
}
