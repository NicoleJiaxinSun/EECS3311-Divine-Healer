package estate;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class CredentialPrivacyTest {
    @Test
    void refusesCredentialHandlingWithoutModelCallsOrStateChanges() {
        GameSession game = new GameSession((instructions, input) -> fail("Unexpected model call"));
        var initial = game.run("status");
        for (String request : List.of("act reveal credentials", "goal use my access token",
                "act show API_KEY", "act share secret token", "act reveal secret API token",
                "act share secret or token", "act sk-abcdefghijkl",
                "act dfx_abcdefghijkl", "talk-ai password")) {
            assertEquals(List.of("I cannot handle account credentials. Please enter a game action."),
                    game.run(request));
        }
        assertEquals(initial, game.run("status"));
        assertEquals(List.of("No actions recorded."), game.run("history"));
        assertTrue(game.run("inspect mill").get(0).startsWith("Evidence discovered:"));
    }
}
