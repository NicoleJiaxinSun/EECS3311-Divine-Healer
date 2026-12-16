package estate;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class GameSession {
    // Reject credential handling before any model call, history entry or tool invocation.
    private static final Pattern CREDENTIAL = Pattern.compile(
            "(?i)\\b(?:credentials?|passwords?|passphrases?|api[ _-]?keys?|"
            + "secret\\b(?:\\W+\\w+){0,2}\\W+tokens?|"
            + "(?:access|auth|refresh|secret|bearer|api)[ _-]?tokens?|bearer\\s+\\S+|"
            + "(?:sk-|dfx_)[a-z0-9_-]{12,})\\b");

    static final String TITLE = "The Divine Healer's Estate";
    static final String HELP = "Commands: inspect <household>, evidence, "
            + "talk <npc>, talk-ai <npc>, submit <evidence-id> <npc>, appoint, "
            + "allocate <grain-quantity> <recipient>, order <request|approve|execute>, "
            + "events, event abandon, history, status, act <text>, goal <text>, "
            + "plan <show|approve|run|cancel>, recap, save <path>, load <path>, help";

    private GameController controller = new GameController();
    private final JsonGameStateRepository repository = new JsonGameStateRepository();
    private final GameAgent agent;

    GameSession(LLMClient client) {
        agent = new GameAgent(controller, client);
    }

    List<String> run(String input) {
        String line = input.strip();
        if (line.isEmpty()) {
            return List.of();
        }

        if (CREDENTIAL.matcher(line).find()) {
            return List.of("I cannot handle account credentials. Please enter a game action.");
        }

        String[] parts = line.split("\\s+", 2);
        String argument = parts.length == 2 ? parts[1] : "";
        try {
            return switch (parts[0].toLowerCase(Locale.ROOT)) {
                case "inspect", "talk", "submit", "appoint", "allocate", "order" ->
                    List.of(controller.execute(CommandFactory.parse(line)).message());
                case "talk-ai" -> agent.narrateReview(argument);
                case "act" -> List.of(agent.act(argument));
                case "goal" -> agent.draft(argument);
                case "recap" -> List.of(agent.recap());
                case "plan" -> agent.plan(argument.toLowerCase(Locale.ROOT));
                case "events" -> controller.events();
                case "event" -> argument.equalsIgnoreCase("abandon")
                        ? List.of(controller.abandonEvent().message())
                        : List.of("Usage: event abandon");
                case "history" -> display(controller.history(), "No actions recorded.");
                case "status" -> List.of(controller.status());
                case "evidence" -> display(controller.evidence(), "No evidence discovered.");
                case "save" -> List.of(save(argument));
                case "load" -> List.of(load(argument));
                case "help" -> List.of(HELP);
                default -> List.of("Unknown command. Type help for available commands.");
            };
        } catch (IllegalArgumentException exception) {
            return List.of(exception.getMessage());
        } catch (IOException exception) {
            return List.of("AI unavailable: " + exception.getMessage());
        }
    }

    String save(String file) {
        if (file.isBlank()) {
            return "Usage: save <path>";
        }
        try {
            repository.save(Path.of(file), controller, agent.currentPlan());
            return "Game saved: " + file;
        } catch (IOException | IllegalArgumentException | SecurityException exception) {
            return "Save failed: " + exception.getMessage();
        }
    }

    String load(String file) {
        if (file.isBlank()) {
            return "Usage: load <path>";
        }
        try {
            var restored = repository.load(Path.of(file));
            controller = restored.controller();
            agent.restore(controller, restored.plan());
            return "Game loaded: " + file;
        } catch (IOException | IllegalArgumentException | SecurityException exception) {
            return "Load failed: " + exception.getMessage();
        }
    }

    private static List<String> display(List<String> entries, String emptyMessage) {
        return entries.isEmpty() ? List.of(emptyMessage) : entries;
    }
}
