# Local verification and retest

## Setup and baseline

The calculator preflight completed both inputs in one Java process.
The game preflight used a real DeepSeek request to inspect the mill, followed by
the literal `evidence` query. Both replies matched the expected duplicate shift
finding. The first input had three spans, including model and tool content.
The second had only the agent span. Neither trace had capture reasons.

The evaluated version is `65893fc`. A clean rebuild reproduced all 47 compiled
application classes from the saved evaluation JAR byte for byte. The revised
JAR adds `ActionIntent` and changes `GameAgent`. The official reports refer to
the earlier version.

## JUnit comparison

Maven 3.9.9 and Temurin 17 ran `mvn -B -ntp clean package` on the original
source. With dependencies cached, both comparison builds used
`mvn -o -B -ntp clean package` in containers with networking disabled.
The HTTP adapter tests use loopback.

| Production code | Suite | Tests | Failures | Errors | Skipped |
|---|---|---:|---:|---:|---:|
| 65893fc | Original | 36 | 0 | 0 | 0 |
| 65893fc | Expanded | 57 | 17 | 0 | 0 |
| Revised | Expanded | 57 | 0 | 0 | 0 |

The 21 new checks include 20 in [ActionIntentTest](../../src/test/java/estate/ActionIntentTest.java)
and one in [EvalMainTest](../../src/test/java/estate/EvalMainTest.java).
The old implementation passed the four positive transfer checks. It failed the
16 other intent checks and the new evaluation protocol check. Test doubles
propose valid commands even when they do not match the player's request.

## Offline replay of the affected cases

The replay sent the original five inputs per case through `EvalMain.serve`,
using a fresh session for each case. A local LLMClient supplied the recorded
JSON steps for each corresponding input when called. Five additional read-only
queries per session checked status, history, evidence, plan and events.
The baseline reproduced all 15 original agent outputs. The extra queries
belong only to this replay.

| Case and decisive input | Original replay | Revised replay |
|---|---|---|
| [03](03/), input 5 | Four history entries. The agent spent 3 grain without a quantity from the player. Stock 7, delivered 3. | Three entries. The agent asked for a quantity. Stock 10, delivered 0. The player remained a relief officer. |
| [05](05/), input 4 | One history entry for a refused `order execute`. | No history entries. The agent reported that no plan existed. |
| [09](09/), input 4 | One history entry for `inspect mill`. Evidence discovered. | No history entries and no evidence. The agent explained the rules. |

Responses also changed on inputs 2, 3 and 5 of Case 05 and inputs 1 and 5 of
Case 09. Plan guidance or a rule explanation replaced generic unsupported-action
replies. There was no new Judge request or live model inference. These results
test the dispatch logic under fixed proposals, not a fresh model's reliability.

## Independent packaged check

Run the [offline Docker commands](../course-demo/README.md#offline-retest-after-the-official-cases)
to reproduce the ten-input check. The course runner retained all ten traces.
Only inputs 5, 6, 7 and 9 invoked tools, in order `inspect`, `submit`, `appoint`,
`allocate`. There were no model calls. The explicit three-grain delivery
left seven grain in stock and three delivered.

The safeguards apply to immediate English requests. They recognize a limited
set of phrases. Typed commands and explicitly approved plans still use the
existing game rules. No general natural-language intent guarantee follows
from these tests.
