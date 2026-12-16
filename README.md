
# The Divine Healer's Estate

EECS3311 Course Project  

An AI Game Master agent for a political story game. AI interprets player actions and proposes multi-step plans, while Java rules determine action outcomes and NPC negotiation results.

## Stage 3 submission

The [ten official KUMA cases](Stage3/evidence/README.md) cover 50 inputs on
[commit 65893fc](https://github.com/NicoleJiaxinSun/EECS3311-Divine-Healer/commit/65893fc1b7660948fe02011f08789ddf3a632b30).
KUMA returned one `pass`, eight `issue` and one `insufficient_evidence` verdict.
The [offline retest](Stage3/evidence/retest.md) describes the subsequent fixes
for Cases 03, 05 and 09 and the results of all 57 JUnit tests.

- [Build, Docker preflight and evaluation commands](Stage3/course-demo/README.md)
- [Agent profile and behavioral requirements](Stage3/course-demo/requirement.md)
- [Java evaluation entry point](src/main/java/estate/EvalMain.java) and [automated tests](src/test/java/estate/)

## Build and run with Maven

Use JDK 17 or newer and Maven 3.9 or newer. Run these commands from
the repository root. Maven resolves Gson, JUnit and OpenTelemetry automatically.

```sh
mvn test
mvn compile exec:exec
```

The second command starts the CLI. To start the Swing window, use:

```sh
mvn compile exec:exec -Dgame.mainClass=estate.GameGUI
```

JUnit test results are written to `target/surefire-reports/`. AI
features read `DEEPSEEK_API_KEY` from the environment of the Java process.

## Local API configuration

Copy `config.example.json` to `config.local.json` in the repository root.
Enter your DeepSeek key in the local copy, then start the GUI or CLI with
the Maven commands above. The application reads that file when an AI
feature is used. A nonblank `DEEPSEEK_API_KEY` environment variable takes
precedence. Keep the example file as a placeholder.

The local file is excluded by `.gitignore`. Keep it out of recordings
and screenshots. You can use the typed game commands before adding a key.
In Windows, use `Copy-Item config.example.json config.local.json`.
In macOS or Linux, use `cp config.example.json config.local.json`.

## Stage 1

The complete project design report, including feature specifications, UML diagrams, design pattern explanations, and feature-to-design traceability, is available in:

[Stage 1 Project Design Report](Stage1/Stage1_Project_Design_Report.pdf)

## Stage 2 - Update 1: CLI investigation

From the repository root, run `mvn compile exec:exec`.

Try `inspect mill` to discover evidence, `inspect manor` to see an access
refusal, and `evidence` to list discoveries. Inspecting the mill again keeps a
single evidence entry. Use `help` for the command list and `quit` to exit.

This slice implements F02 (UC02). `GameCLI` routes inspection through
`GameController` to `InspectCommand`. The command checks access through
`LaborRegister` and records discoveries in `GameState`. The mill and manor
records are starter data, and evidence is held in memory for the session.

## Stage 2 - Update 2: NPC negotiation and evidence submission

Try this sequence in the CLI:

```text
talk steward
inspect mill
submit mill steward
talk steward
```

The steward requires evidence of a disputed charge before agreeing to review
it. Discovering the evidence gives it the ID `mill`, and submitting it makes
it known to the steward. Repeated submissions keep a single knowledge entry.
Try `talk healer` for a cooperative NPC and `submit mill healer` to see an
irrelevant submission refused.

`TalkCommand` routes the rule-based part of F03 (UC03) to an NPC's
`NegotiationStrategy`. For F04 (UC04), it checks that the player discovered
the evidence before the NPC evaluates relevance and records it. Dialogue
uses fixed lines with `talk <npc>`. Use `talk-ai steward` or
`talk-ai healer` to request optional DeepSeek dialogue after Java has
decided the result. The rule result is shown first and stays visible
if the AI call fails. NPC knowledge is held in memory.

## Stage 2 - Update 3: Appointment, grain relief, and official orders

```text
inspect mill
submit mill steward
appoint
allocate 3 mill
order request
order approve
order execute
status
inspect mill
```

Submitting the mill evidence to the steward qualifies the player for the
relief officer appointment (F07). That role can allocate grain from a
starting stock of 10 units to the mill household (F05) and operate a single
official order to correct the duplicate labor charge (F06). Request and
approval change the order status. Execution corrects the labor register
once. Reinspection shows the corrected record while the evidence list
retains the original finding.

The grain stock, relief officer role, and correction order are scenario
rules for the current playable slice.

## Stage 2 - Update 4: Political events and action history

Use `events` to see the four story milestones (F08). The first starts
active and each ending unlocks the next. The sequence tracks presenting
the mill evidence to the steward, gaining the relief appointment,
delivering at least 3 grain, and executing the correction order. When
an event unlocks, the game checks whether its goal is already satisfied.
Use `event abandon` to give the active event a failed ending and continue
to the next milestone. A finished event keeps its ending for the session.

Use `history` to review accepted and refused game actions (the
deterministic part of F11). Read-only queries and input usage errors
stay out of the history. The command executor sends action outcomes to
the event manager and the history recorder.

## Stage 2 - Update 5: Natural-language actions, plans, and recap

Configure `config.local.json` or the `DEEPSEEK_API_KEY` environment
variable before launching Java to enable AI features. The adapter uses `deepseek-flash` and
[DeepSeek's Chat Completions API](https://api-docs.deepseek.com/api/create-chat-completion/).
Typed commands work without a key.

```text
act Inspect the mill labor record
goal Get appointed as relief officer and deliver three grain to the mill
plan show
plan approve
plan run
history
recap
```

- F01: `act` interprets a request as one supported game command and runs it
  through the same Java rules as a typed command.
- F09: `goal` creates one draft at a time with up to eight validated commands.
  Drafting changes no game state.
- F10: Review the steps before approving and running them. A failed step
  pauses the plan. After addressing the issue, approve and run again to
  retry that step. Earlier successful steps are retained. Use `plan cancel`
  to end the current plan.
- F11: `recap` summarizes up to 12 recent action records. `history` remains
  available when the AI call fails.

AI action and plan requests include visible game status, discovered
evidence, current story events, and up to 12 recent action records.
Recap uses up to 12 recent action records.

## Swing desktop interface

After compiling with the setup above, launch the desktop window:

```sh
mvn compile exec:exec -Dgame.mainClass=estate.GameGUI
```

Choose **Command** and enter a command such as `inspect mill` or
`submit mill steward`. Use the shortcuts for status, evidence, events,
history, and plan controls. The current rank, grain stock, delivered grain, and order status
stay visible and refresh after operations and loading a save. Choose **AI action** or **AI goal** to enter
natural-language text. The window uses the same game rules and API key
configuration as the CLI, with a separate game session each time it starts.

## Save and load a game (F12)

Use `save my game.json` and `load my game.json` in the CLI, or use
the **Save** and **Load** buttons in the desktop window. The file
preserves game progress, evidence, action history, and the current
plan. Loading rebuilds progress from the saved game actions and
restores the plan at its saved step. A previously approved plan
requires approval again after loading.

Saving to an existing CLI path replaces that file. A malformed or
unsupported save reports an error and preserves the current session.

## Stage 3 - Automated Java tests

Run `mvn test` from the repository root. The tests run
without a DeepSeek key. The plan-resume case supplies a fixed model
response to verify the deterministic approval and execution rules. The
DeepSeek adapter tests use an HTTP server on the local loopback address.

| Features | Covered behavior |
| --- | --- |
| F01, F09, F11 | DeepSeek request and response format, missing key, HTTP errors, truncated and invalid output |
| F02–F04 | Investigation access, evidence deduplication, negotiation, optional dialogue fallback, evidence relevance |
| F05–F07 | Resource limits and permissions, order lifecycle, appointment conditions |
| F08 | Event unlocking, failed endings, and retained outcomes |
| F10–F11 | Plan approval and resume, successful and refused history entries |
| F12 | Save/load round trip and preservation of the active session on invalid input |

## Stage 3 - KUMA course evaluation

Follow the [build, Docker preflight and official run instructions](Stage3/course-demo/README.md).
The executable JAR starts a fresh game for each Case. EvalMainTest covers the JSON
protocol, state isolation, model routing, plan approval, failure recovery and file restrictions.

Run `mvn test` to check all 57 tests without API keys. The
[offline Docker retest](Stage3/course-demo/README.md#offline-retest-after-the-official-cases)
checks the packaged agent without using KUMA credits.

For immediate AI actions, specify one grain quantity and the mill, for example
`act Please allocate three grain to the mill.` The proposed amount has to match.
Use `allocate 3 mill` for a direct command. For orders, specify the transition,
such as `act Please approve the correction order.` Use the literal plan controls
to change a plan. Common explanation requests and references to those controls
no longer dispatch game actions. The checks recognize a limited set of English
phrases. If the agent asks for clarification, use the literal commands above.

## Earlier local KUMA checks (0.3.9)

See the [behavior evaluation](Stage3/Behavior-Evaluation.md) for the
requirements, eleven offline scenarios, baseline and retest results, and
the command to run the live DeepSeek cases.

## Earlier project report

The [final report](Final-Project-Report.md) maps Stage 1 features to the
implementation and tests, records the AI-assisted workflow, and
summarizes the evaluation results and remaining live checks.

To retain the commands, actual responses, and case judgments from a
KUMA run, append `--report out/kuma-results.json` to its command.

## Implemented design patterns

- Command routes player actions through GameCommand and CommandExecutor.
- Adapter isolates DeepSeek behind LLMClient.
- Strategy supplies NPC negotiation decisions.
- Observer sends action results to EventManager and HistoryRecorder.
- State delegates event transitions to LockedState, ActiveState,
  ResolvedState, and FailedState through EventState.

## Stage 2 submission materials

The [Stage 2 implementation report](EECS3311%20-%20Stage%202%20Implementation%20Report%20%286%29.pdf)
describes the implementation prior to the course evaluation.
[Updated UML](Stage2/UML/README.md) describes the current implementation.

The recorded funded DeepSeek run passed all six live KUMA cases.
[Live run evidence](Stage3/results/deepseek-live-funded-2026-11-15.json)
and a [live recap check](Stage3/results/deepseek-live-recap-2026-11-15.json)
are available for review.
