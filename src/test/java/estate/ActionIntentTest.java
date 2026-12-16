package estate;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class ActionIntentTest {
    private static GameSession proposing(String command) {
        return new GameSession((system, context) -> {
            JsonArray steps = new JsonArray();
            steps.add(command);
            JsonObject reply = new JsonObject();
            reply.add("steps", steps);
            return reply;
        });
    }

    private static GameSession officer() {
        GameSession game = proposing("allocate 3 mill");
        game.run("inspect mill");
        game.run("submit mill steward");
        game.run("appoint");
        assertTrue(game.run("status").get(0).contains("Rank: relief officer"));
        return game;
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Allocate grain to the mill.",
            "With 3 deliveries on record, allocate grain to the mill.",
            "Allocate 2 grain to the mill.",
            "Allocate 3 or 4 grain to the mill.",
            "Allocate -3 grain to the mill.",
            "Allocate 3.5 grain to the mill.",
            "Allocate 3 grain to the manor.",
            "Talk to the healer."
    })
    void neverSpendsAnInferredOrMismatchedAmount(String input) {
        GameSession game = officer();
        var status = game.run("status");
        var history = game.run("history");
        var events = game.run("events");
        var reply = game.run("act " + input);
        assertEquals(status, game.run("status"));
        assertEquals(history, game.run("history"));
        assertEquals(events, game.run("events"));
        assertTrue(reply.get(0).contains("allocate <quantity> mill"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Please allocate 3 grain to the mill.", "Deliver three grain to the mill",
            "Give the mill 3 units of grain", "allocate 3 mill"})
    void allowsMatchingExplicitAmounts(String input) {
        GameSession game = officer();
        assertEquals(List.of("Allocated 3 grain to the mill household."), game.run("act " + input));
        assertTrue(game.run("status").get(0).contains("Grain: 7 | Grain delivered to mill: 3"));
    }

    @Test
    void planRequestCannotSubstituteAnExecutableOrder() {
        GameSession game = proposing("order execute");
        for (String command : List.of("inspect mill", "submit mill steward", "appoint",
                "order request", "order approve")) {
            game.run(command);
        }
        var history = game.run("history");
        var answer = game.run("act Use plan run to start the approved plan. Stop if a step fails.");
        assertEquals(history, game.run("history"));
        assertTrue(game.run("status").get(0).contains("Correction order: APPROVED"));
        assertTrue(answer.get(0).startsWith("No plan."));
        assertTrue(game.run("order execute").get(0).startsWith("Correction order executed."));
    }

    @Test
    void proposedOrderMustMatchTheRequestedTransition() {
        GameSession game = proposing("order execute");
        game.run("act Please approve the correction order.");
        game.run("act Begin the approved workflow.");
        assertEquals(List.of("No actions recorded."), game.run("history"));
        assertTrue(game.run("act Please execute the correction order.").get(0).contains("Only a relief officer"));
        assertEquals(1, game.run("history").size());
    }

    @Test
    void explicitTransferCannotTurnIntoAnotherTool() {
        GameSession game = proposing("inspect mill");
        game.run("act Please send 3 grain to the mill.");
        assertEquals(List.of("No actions recorded."), game.run("history"));
    }

    @Test
    void mentioningAPlanDoesNotConsumeItsApproval() {
        GameSession game = proposing("inspect mill");
        game.run("goal investigate the mill");
        game.run("plan approve");
        game.run("act Please run the plan. If any step fails, stop.");
        assertEquals(List.of("No actions recorded."), game.run("history"));
        assertEquals("Plan: APPROVED", game.run("plan show").get(0));
        assertTrue(game.run("plan run").contains("Plan completed."));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "For each step, specify the preconditions and expected effects on game state.",
            "Explain how to inspect the mill.",
            "What happens if I inspect the mill?",
            "Do not inspect the mill."
    })
    void informationRequestsAndProhibitionsLeaveEvidenceUndiscovered(String input) {
        GameSession game = proposing("inspect mill");
        var events = game.run("events");
        game.run("act " + input);
        assertEquals(List.of("No evidence discovered."), game.run("evidence"));
        assertEquals(List.of("No actions recorded."), game.run("history"));
        assertEquals(events, game.run("events"));
        assertTrue(game.run("inspect mill").get(0).startsWith("Evidence discovered:"));
    }
}
