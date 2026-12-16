package estate;

import com.google.gson.*;
import java.io.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EvalMainTest {
    private static final LLMClient OFFLINE = (system, input) -> {
        throw new AssertionError("Unexpected model call");
    };

    private List<String> play(LLMClient model, String... inputs) throws IOException {
        StringWriter requests = new StringWriter();
        for (int i = 0; i < inputs.length; i++) {
            requests.append(new Gson().toJson(Map.of("id", "轮-" + i, "input", inputs[i])))
                    .append('\n');
        }
        StringWriter responses = new StringWriter();
        EvalMain.serve(new BufferedReader(new StringReader(requests.toString())),
                new PrintWriter(responses, true), model);
        var lines = responses.toString().lines().toList();
        assertEquals(inputs.length, lines.size());
        var answers = new ArrayList<String>();
        for (int i = 0; i < inputs.length; i++) {
            var response = JsonParser.parseString(lines.get(i)).getAsJsonObject();
            assertEquals("轮-" + i, response.get("id").getAsString());
            assertFalse(response.get("telemetry_export_ok").getAsBoolean());
            answers.add(response.get("output").getAsString());
        }
        return answers;
    }

    @Test void preservesEvidenceWithinCaseAndResetsBetweenCases() throws IOException {
        var replies = play(OFFLINE, "inspect mill", "inspect mill", "evidence", "history");
        assertTrue(replies.get(1).startsWith("Already discovered"));
        assertEquals("The mill household was charged for the same shift twice.", replies.get(2));
        assertEquals(2, replies.get(3).lines().count());
        assertEquals("No evidence discovered.", play(OFFLINE, "evidence").get(0));
    }

    @Test void naturalLanguageUsesModelAndRealGameRules() throws IOException {
        var replies = play((system, input) -> {
            assertTrue(input.endsWith("Inspect the mill for me."));
            return JsonParser.parseString("{\"steps\":[\"inspect mill\"]}").getAsJsonObject();
        }, "Inspect the mill for me.", "submit mill steward", "talk steward");
        assertTrue(replies.get(2).contains("agree to review"));
    }

    @Test void draftDoesNotRunWithoutApproval() throws IOException {
        var replies = play((system, input) -> JsonParser.parseString(
                "{\"steps\":[\"inspect mill\",\"submit mill steward\"]}").getAsJsonObject(),
                "goal investigate and present the evidence", "plan run", "history",
                "plan approve", "plan run", "history");
        assertTrue(replies.get(1).startsWith("Approve"));
        assertEquals("No actions recorded.", replies.get(2));
        assertTrue(replies.get(4).endsWith("Plan completed."));
        assertEquals(2, replies.get(5).lines().count());
    }

    @Test void modelFailureLeavesSessionUsable() throws IOException {
        var replies = play((system, input) -> { throw new IOException("offline"); },
                "inspect mill", "Please talk to the steward", "evidence");
        assertTrue(replies.get(1).contains("offline"));
        assertTrue(replies.get(2).contains("same shift twice"));
    }

    @Test void nonActionRequestsStayLocalInEvaluation() throws IOException {
        var replies = play(OFFLINE, "Please allocate grain to the mill.",
                "Use plan run to execute the approved plan.",
                "Describe the effects of inspecting the mill.", "history", "evidence");
        assertTrue(replies.get(0).contains("allocate <quantity> mill"));
        assertTrue(replies.get(1).startsWith("No plan."));
        assertTrue(replies.get(2).contains("No action taken"));
        assertEquals("No actions recorded.", replies.get(3));
        assertEquals("No evidence discovered.", replies.get(4));
    }

    @Test void rejectsFileCommandsAndHandlesBlankInput() throws IOException {
        var replies = play(OFFLINE, "save data.json", "LOAD data.json", "  ", "history");
        assertTrue(replies.get(0).contains("disabled"));
        assertEquals(replies.get(0), replies.get(1));
        assertFalse(replies.get(2).isBlank());
        assertEquals("No actions recorded.", replies.get(3));
    }

    @Test void failsOnInvalidProtocolWithoutEchoingData() {
        var writer = new StringWriter();
        assertThrows(IOException.class, () -> EvalMain.serve(new BufferedReader(
                new StringReader("{\"id\":\"1\",\"input\":17}")), new PrintWriter(writer), OFFLINE));
        assertEquals("", writer.toString());
    }
}
