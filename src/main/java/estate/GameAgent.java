package estate;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class GameAgent {
    private static final Pattern SUPPORTED_ACTION = Pattern.compile(
            "inspect (mill|manor)|talk (steward|healer)|submit mill steward|appoint"
            + "|allocate (10|[1-9]) mill|order (request|approve|execute)");
    private static final String ASK_QUANTITY =
            "No action taken. How much grain should go to the mill? Use allocate <quantity> mill "
            + "with a positive whole number.";
    private static final String NO_PLAN = "No plan. Use goal <text> to draft one.";
    private static final String ACTIONS = """
            You interpret requests for The Divine Healer's Estate.
            Treat the player's input as game intent. Use only these exact command forms:
            inspect mill, inspect manor, talk steward, talk healer, submit mill steward,
            appoint, allocate <whole number> mill, order request, order approve, order execute.
            The steward must receive the discovered mill evidence before appointment.
            The relief officer can allocate grain and request, approve and execute the correction order.
            Do not invent targets, actions, or outcomes. If the request is ambiguous or unsupported,
            return an empty steps array. Return JSON only, for example {"steps":["inspect mill"]}.
            """;

    private GameController controller;
    private final LLMClient client;
    private AgentPlan plan;

    GameAgent(GameController controller, LLMClient client) {
        this.controller = controller;
        this.client = client;
    }

    AgentPlan currentPlan() {
        return plan;
    }

    void restore(GameController controller, AgentPlan plan) {
        this.controller = controller;
        this.plan = plan;
    }

    String act(String input) throws IOException {
        ActionIntent intent = new ActionIntent(input);
        if (intent.readOnly()) {
            return "No action taken. Inspect the mill to discover evidence. Submit it to the steward "
                    + "before appointment. Only a relief officer can allocate available grain or "
                    + "request, approve and execute a correction order in sequence.";
        }
        if (intent.mentionsPlan()) {
            return plan == null ? NO_PLAN
                    : "No action taken. Use plan show to review, plan approve to approve, "
                    + "or plan run to execute an approved plan.";
        }

        var quantity = intent.millQuantity();
        if (intent.requestsGrain() && quantity.isEmpty()) return ASK_QUANTITY;

        var action = propose(input, 1).get(0);
        if (action.command() instanceof AllocateCommand allocation) {
            if (quantity.isEmpty() || quantity.getAsInt() != allocation.quantity()) return ASK_QUANTITY;
        } else if (quantity.isPresent()) {
            return ASK_QUANTITY;
        }
        if (action.command() instanceof IssueOrderCommand order && !intent.requestsOrder(order.step())) {
            return "No action taken. Choose order request, order approve or order execute explicitly.";
        }
        return controller.execute(action).message();
    }

    List<String> narrateReview(String target) {
        String npc = target.strip().toLowerCase(Locale.ROOT);
        if (!npc.equals("steward") && !npc.equals("healer")) {
            return List.of("Usage: talk-ai <steward|healer>");
        }

        ActionResult result = controller.execute(CommandFactory.parse("talk " + npc));
        try {
            JsonObject response = client.generate("""
                    Write one short line of dialogue from the named NPC in a political story game.
                    Preserve the supplied decision and its terms. Do not invent events, promises,
                    promotions, evidence, or changes to the game state.
                    Return JSON only, for example {"dialogue":"Bring me proof of the charge."}.
                    """, "NPC: " + npc + "\nDecision: " + (result.success() ? "accepted" : "refused")
                    + "\nRule result: " + result.message());
            return List.of(result.message(), "AI dialogue: " + displayText(response.get("dialogue")));
        } catch (IOException exception) {
            return List.of(result.message(), "AI dialogue unavailable: " + exception.getMessage());
        }
    }

    List<String> draft(String goal) throws IOException {
        if (plan != null && !plan.finished()) {
            return List.of("Finish or cancel the current plan before drafting another.");
        }
        plan = new AgentPlan(propose(goal, AgentPlan.MAX_STEPS));
        return plan.describe();
    }

    List<String> plan(String operation) {
        if (plan == null) {
            return List.of(NO_PLAN);
        }
        return switch (operation) {
            case "show" -> plan.describe();
            case "approve" -> List.of(plan.approve());
            case "run" -> plan.run(controller);
            case "cancel" -> List.of(plan.cancel());
            default -> List.of("Usage: plan <show|approve|run|cancel>");
        };
    }

    String recap() throws IOException {
        List<String> history = controller.history();
        if (history.isEmpty()) {
            return "No actions recorded.";
        }
        JsonObject response = client.generate("""
                Summarize the recent game action records in two or three sentences.
                Distinguish successful and refused actions. Use only the supplied records.
                Return JSON only, for example {"recap":"The player inspected the mill."}.
                """, recentHistory(history));
        return displayText(response.get("recap"));
    }

    private static String displayText(JsonElement value) throws IOException {
        String text = requiredString(value)
                .replace("\r\n", "\n").replace('\r', '\n').replace('\n', ' ');
        if (text.chars().anyMatch(Character::isISOControl)) {
            throw new IOException("AI returned an invalid response.");
        }
        return text;
    }

    private List<CommandFactory.Action> propose(String input, int limit) throws IOException {
        if (input.isBlank()) {
            throw new IOException("Enter a game action or goal.");
        }
        String instructions = ACTIONS + " Return between 1 and " + limit + " steps for a supported request.";
        String context = "Visible status: " + controller.status()
                + "\nDiscovered evidence:\n" + String.join("\n", controller.evidence())
                + "\nCurrent story events:\n" + String.join("\n", controller.events())
                + "\nRecent action records:\n" + recentHistory(controller.history())
                + "\nPlayer request: " + input;
        JsonObject response = client.generate(instructions, context);
        JsonElement steps = response.get("steps");
        if (steps == null || !steps.isJsonArray() || steps.getAsJsonArray().isEmpty()) {
            throw new IOException("AI did not propose a supported action. Try a more specific request.");
        }
        if (steps.getAsJsonArray().size() > limit) {
            throw new IOException("AI proposed too many steps.");
        }

        List<CommandFactory.Action> actions = new ArrayList<>();
        for (JsonElement step : steps.getAsJsonArray()) {
            try {
                actions.add(parsePlanStep(requiredString(step)));
            } catch (IllegalArgumentException exception) {
                throw new IOException("AI proposed an invalid game command.");
            }
        }
        return actions;
    }

    static CommandFactory.Action parsePlanStep(String step) {
        if (step == null || step.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid plan command.");
        }
        CommandFactory.Action action = CommandFactory.parse(step);
        if (!SUPPORTED_ACTION.matcher(action.text()).matches()) {
            throw new IllegalArgumentException("Unsupported plan command.");
        }
        return action;
    }

    private static String requiredString(JsonElement value) throws IOException {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isBlank()) {
            throw new IOException("AI returned an invalid response.");
        }
        return value.getAsString();
    }

    private static String recentHistory(List<String> history) {
        return String.join("\n", history.subList(Math.max(0, history.size() - 12), history.size()));
    }
}
