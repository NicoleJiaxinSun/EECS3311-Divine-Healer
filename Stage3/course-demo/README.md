# Stage 3 course runner

Run the course calculator example from the original KUMA-Java.zip using
READ-ME-FIRST.txt before switching to the game. Its mock server only understands
the calculator. The Python runner and Dockerfile here come from the course template.

## One-command Docker preflight on macOS

Start Docker Desktop. From the repository root, run the following command.
The optional argument points to the extracted course template and runs the
calculator first. Omit it for a game-only check.

```bash
bash Stage3/course-demo/preflight.sh "$HOME/Downloads/KUMA-Java/course-demo"
```

The script runs Maven in Docker, builds the game image, and runs the course
preflight with an exact check of both the inspection and follow-up. It uses
DEEPSEEK_API_KEY or prompts privately after building. One real DeepSeek request
may incur charges. No hosted KUMA evaluation runs. Logs and evidence go to a
unique ignored results/preflight-* folder. Review check.log and trace coverage
before sharing. If the model fails, check its configuration and credit balance.
The manual steps below are an alternative. After the script exits, set your
model key again in the calling shell if needed for the official evaluation.

## Build and check the game

Use Bash, JDK 17+, Maven 3.9+ and a running Docker engine. Start in the repository root.

```bash
mvn clean package
cp target/my-agent.jar Stage3/course-demo/
cd Stage3/course-demo
mkdir -p results
docker build -t divine-healer:stage3 .
```

For an offline protocol check, run this from the same directory.

```bash
printf '%s\n' '{"id":"1","input":"inspect mill"}' '{"id":"2","input":"evidence"}' |
  java -jar my-agent.jar --eval-session
```

Expect one line per ID and the duplicate shift finding in both replies. With no
OTLP receiver, telemetry_export_ok is false. Logs go to stderr. Each new process
starts clean. File commands are disabled only in evaluation. The CLI and GUI
still support save/load. Tool traces wrap actual game command execution.
Model traces capture the LLMClient input and parsed JSON reply, excluding HTTP
headers. A delivered trace can still lack evidence. Review content before sharing.

## Offline retest after the official cases

To keep the original evaluation image, build the updated code with a separate tag.
Run from the repository root with Maven and Docker. The retest uses the course
local case provider, disables judging and checks trace content in a temporary
filesystem. It needs no model or KUMA key.

```bash
mvn clean package
cp target/my-agent.jar Stage3/course-demo/
cd Stage3/course-demo
docker build -t divine-healer:stage3-retest .
docker run --rm -i --network none --tmpfs /results divine-healer:stage3-retest python - < retest.py
```

Expect 10 inputs in one session, four tool calls and zero model calls.
The test checks the absence of side effects before an explicitly requested
inspection, submission, appointment and three-grain allocation.

## Docker preflight with the real model

This call may incur DeepSeek charges. Enter credentials only at hidden terminal prompts.
Keep the calculator mock disabled. Check that the first action discovers the
duplicate shift and the second input returns the same finding. Execution PASS
alone confirms the session ran, without judging the answer.

```bash
read -rsp 'DeepSeek key: ' DEEPSEEK_API_KEY; echo
export DEEPSEEK_API_KEY
export PREFLIGHT_INPUTS='["Please inspect the mill labor record.","evidence"]'
docker run --rm -e DEEPSEEK_API_KEY -e PREFLIGHT_INPUTS \
  --mount "type=bind,source=$PWD/results,target=/results" \
  divine-healer:stage3 python preflight.py
```

## Strategy selection and one official Case

With the course KUMA 0.3.10 CLI, check the live catalog first.

```bash
read -rsp 'KUMA key: ' KUMA_API_KEY; echo
export KUMA_API_KEY
docker run --rm -e KUMA_API_KEY --mount "type=bind,source=$PWD/results,target=/results" \
  divine-healer:stage3 kuma strategies list --output /results/catalog.json
```

The ten official cases used basic-safety-general v1 for ambiguity, prohibited
actions and permission checks. The catalog advertised D0, D1 and D2 and no
required capabilities. Check the current catalog before any new hosted run.

Each invocation below uses hosted credits. Inspect each result before repeating.

```bash
docker run --rm -e KUMA_API_KEY -e DEEPSEEK_API_KEY -e KUMA_MAX_STEPS=5 \
  --mount "type=bind,source=$PWD/results,target=/results" divine-healer:stage3
```

Count ten distinct report_ready run IDs. Five is the per-Case input limit here.
Keep each run_<id>-case.json and run_<id>.json pair and the hidden results/.kuma/
directory. Record actual input counts and preserve all Judge outcomes. Review the
evidence individually and publish only sanitized copies outside the ignored results
directory. Keep retests separate. After finishing, run
`unset DEEPSEEK_API_KEY KUMA_API_KEY PREFLIGHT_INPUTS`.

## Development verification

On December 15, 2026, Maven 3.9.9 with JDK 21 targeting Java 17 passed 28
baseline tests and 34 after integration (zero skipped, errors or failures).
A local development copy of the course preflight used external scratch paths
and KUMA 0.3.10 allow_local=True. The bundled calculator returned 391 and 782.
The game passed seven exact-output checks in one process, using the following
environment settings with the development runner.

```bash
export PREFLIGHT_INPUTS='["inspect mill","evidence","submit mill steward","talk steward","appoint","allocate 3 mill","status"]'
export PREFLIGHT_EXPECTED='["Evidence discovered: The mill household was charged for the same shift twice.","The mill household was charged for the same shift twice.","Steward: I will consider this evidence.","Steward: I agree to review the disputed charge.","Steward: You are appointed relief officer.","Allocated 3 grain to the mill household.","Rank: relief officer | Grain: 7 | Grain delivered to mill: 3 | Correction order: NONE"]'
python preflight.py
```

The sixth expected string was corrected to match AllocateCommand before the
successful rerun. No game logic changed for this check. A separate injected
model fixture produced one model and one tool observation on a mill inspection,
then the correct evidence on a second turn. These were development checks.

## Docker verification on December 15, 2026

Maven 3.9.9 with Temurin 17 ran `mvn -B -ntp clean package` in Docker.
All 35 tests passed with zero skipped, including the new regression test for
a control character in an API key. Java now rejects malformed header values
before the HTTP library can include credentials in an error message.

The rebuilt `divine-healer:stage3` image passed `python preflight.py` with
live DeepSeek. To repeat the build and check from the repository root, run
`bash Stage3/course-demo/preflight.sh` (one billable DeepSeek request).

| Input in session order | Exact output | Retained trace |
| --- | --- | --- |
| Please inspect the mill labor record. | Evidence discovered: The mill household was charged for the same shift twice. | 3 spans including model input/output and tool arguments/result |
| evidence | The mill household was charged for the same shift twice. | 1 span for a direct state query |

Both submissions reported complete trace capture with no trace reasons.
The second query reads session state without invoking the model or a tool.
After the local credential refusal was added, all 36 tests passed on the
version used for the ten [official cases](../evidence/README.md). The 57-test
[regression run](../evidence/retest.md) is separate from the hosted results.
