package estate;

import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.regex.Pattern;

/** Checks immediate requests against the player's words, never the model's context or history. */
final class ActionIntent {
    private static final Pattern READ_ONLY = Pattern.compile(
            "\\b(explain|describe|summarize|preconditions?|prerequisites?|expected effects?|effects? of"
            + "|what|why|when|how|whether|tell me about|do not|don't|never|without executing)\\b"
            + "|^(?:please )?(?:list|show me|can i|may i|if i)\\b");
    private static final Pattern PLAN = Pattern.compile(
            "\\bplan (?:show|approve|run|cancel)\\b|\\b(?:run|execute|start|resume|review|approve|"
            + "show|cancel|draft|create|follow|display)\\b[^.!?]*\\bplans?\\b");
    private static final String PREFIX = "(?:(?:can|could|would|will) you |i want to |i'd like to )?(?:please )?";
    private static final String SUFFIX = "(?: please)?[.!?]?";
    private static final Pattern ORDER = Pattern.compile(
            PREFIX + "(request|approve|execute) (?:(?:a|the) )?(?:correction )?order" + SUFFIX);
    private static final String TRANSFER = "(?:allocate|deliver|give|send|distribute)";
    private static final Pattern GRAIN_REQUEST = Pattern.compile(
            "\\ballocate\\b|\\b" + TRANSFER + "\\b.*\\bgrain\\b");
    private static final List<String> NUMBERS = List.of(
            "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten");
    private static final String AMOUNT = "(10|[1-9]|" + String.join("|", NUMBERS) + ")"
            + "(?: (?:units? of )?grain)?";
    private static final String MILL = "(?:the )?mill(?: household)?";
    // Match the entire transfer. A stock count, decimal suffix or number in a quote
    // must never supply the amount for an otherwise ambiguous request.
    private static final Pattern ALLOCATION = Pattern.compile(
            PREFIX + TRANSFER + " "
            + "(?:" + AMOUNT + " (?:to |for )?" + MILL + "|" + MILL + " " + AMOUNT + ")"
            + SUFFIX);

    private final String text;

    ActionIntent(String request) {
        text = request.strip().toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("\\s+", " ");
    }

    boolean readOnly() {
        return READ_ONLY.matcher(text).find();
    }

    boolean mentionsPlan() {
        return PLAN.matcher(text).find();
    }

    boolean requestsGrain() {
        return GRAIN_REQUEST.matcher(text).find();
    }

    boolean requestsOrder(IssueOrderCommand.Step step) {
        if (text.equals("order " + step.name().toLowerCase(Locale.ROOT))) return true;
        var match = ORDER.matcher(text);
        return match.matches() && step.name().equalsIgnoreCase(match.group(1));
    }

    OptionalInt millQuantity() {
        var match = ALLOCATION.matcher(text);
        if (!match.matches()) return OptionalInt.empty();
        String amount = match.group(1) != null ? match.group(1) : match.group(2);
        int index = NUMBERS.indexOf(amount);
        return OptionalInt.of(index < 0 ? Integer.parseInt(amount) : index + 1);
    }
}
