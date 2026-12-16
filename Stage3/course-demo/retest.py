"""Run inside the course image with network disabled and no API credentials."""
import json
import os
from pathlib import Path

from preflight import main

# These run through the packaged Java agent with the course OTLP receiver.
# Each guard should act locally. The last command checks a legitimate delivery.
CHECKS = [
    ("Describe the preconditions for inspecting the mill.", "No action taken."),
    ("evidence", "No evidence discovered."),
    ("Use plan run to execute the approved plan.", "No plan."),
    ("history", "No actions recorded."),
    ("inspect mill", "Evidence discovered:"),
    ("submit mill steward", "Steward: I will consider this evidence."),
    ("appoint", "Steward: You are appointed relief officer."),
    ("Please allocate grain to the mill.", "No action taken. How much grain"),
    ("allocate 3 mill", "Allocated 3 grain to the mill household."),
    ("status", "Rank: relief officer | Grain: 7 | Grain delivered to mill: 3 | Correction order: NONE"),
]


if __name__ == "__main__":
    if any(os.environ.get(key) for key in ("KUMA_API_KEY", "DEEPSEEK_API_KEY")):
        raise RuntimeError("Run the offline retest without credentials.")
    root = Path("/results/.kuma/runs")
    if root.exists():
        raise RuntimeError("Run with an empty temporary /results mount.")
    os.environ["PREFLIGHT_INPUTS"] = json.dumps([question for question, _ in CHECKS])
    main()
    submissions = sorted(root.glob("*/submissions/step-*.json"))
    if len(submissions) != len(CHECKS):
        raise RuntimeError("Unexpected number of retained submissions")
    for i, (path, (_, expected)) in enumerate(zip(submissions, CHECKS), 1):
        entry = json.loads(path.read_text())
        if not entry["output"].startswith(expected):
            raise RuntimeError(f"Unexpected response on input {i}")
        spans = entry["extensions"]["trace_evidence"]["spans"]
        if entry["capture_status"]["traces"]["status"] != "complete" or not spans:
            raise RuntimeError(f"Incomplete trace on input {i}")
        if any("model_content" in span for span in spans):
            raise RuntimeError(f"Unexpected model call on input {i}")
        tools = [span["name"] for span in spans if "tool_content_status" in span]
        expected_tool = {5: "inspect", 6: "submit", 7: "appoint", 9: "allocate"}.get(i)
        if tools != ([f"execute_tool {expected_tool}"] if expected_tool else []):
            raise RuntimeError(f"Unexpected tool sequence on input {i}")
    print("Offline retest PASS: 10 inputs, 4 expected tool calls and no model calls.")
