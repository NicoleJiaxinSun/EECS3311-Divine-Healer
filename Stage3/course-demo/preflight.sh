#!/usr/bin/env bash
# Run with Bash 3.2+ from any directory. Never pass a key as an argument.
set +x
set -euo pipefail
umask 077
caller=$PWD
cd "$(dirname "$0")"
demo=$PWD
root=$(cd ../.. && pwd)
if ! command -v docker >/dev/null; then
    echo "Install Docker Desktop and start it before running preflight." >&2
    exit 1
fi
if ! docker info >/dev/null 2>&1; then
    echo "Start Docker Desktop and wait for its engine to be ready." >&2
    exit 1
fi

mkdir -p results
run=$(mktemp -d "$demo/results/preflight-XXXXXXXX")
work=$(mktemp -d "$demo/results/build-XXXXXXXX")
trap 'rm -rf "$work"' EXIT
echo "Local verification log: $run/check.log"
exec > >(tee "$run/check.log") 2>&1
date -u
git -C "$root" rev-parse HEAD 2>/dev/null || echo "Source snapshot without Git metadata"
docker version --format 'Engine {{.Server.Version}}'

# Mount only a disposable copy of the source. No local config, Git history or key.
build_jar() {
    mkdir -p "$work/$1"
    cp "$2/pom.xml" "$work/$1/"
    cp -R "$2/src" "$work/$1/"
    docker run --rm --mount "type=bind,source=$work/$1,target=/project" \
        -w /project maven:3.9.9-eclipse-temurin-17 mvn -B -ntp clean package
    cp "$work/$1/target/my-agent.jar" "$3/my-agent.jar"
}

# Optional path to the extracted, unmodified course-demo folder.
if [[ $# -gt 0 ]]; then
    sample=$(cd "$caller" && cd "$1" && pwd)
    if [[ ! -f "$sample/java-example/pom.xml" ]]; then
        echo "Choose the original course-demo containing java-example/pom.xml." >&2
        exit 1
    fi
    mkdir "$work/example" "$run/example"
    cp "$sample"/{.dockerignore,Dockerfile,evaluate.py,preflight.py,java_session.py,local_model.py,requirement.md} "$work/example/"
    build_jar calculator "$sample/java-example" "$work/example"
    docker build -t divine-healer:calculator "$work/example"
    docker run --rm -e PREFLIGHT_MOCK_MODEL=1 -e 'PREFLIGHT_EXPECTED=["391","782"]' \
        --mount "type=bind,source=$run/example,target=/results" \
        divine-healer:calculator python preflight.py
fi

build_jar game "$root" "$demo"
docker build -t divine-healer:stage3 "$demo"
docker image inspect --format 'Game image {{.Id}}' divine-healer:stage3
if [[ -z "${DEEPSEEK_API_KEY:-}" ]]; then
    printf 'DeepSeek API key (hidden, one paid model request): ' >/dev/tty
    IFS= read -rs DEEPSEEK_API_KEY </dev/tty
    printf '\n' >/dev/tty
fi
if [[ -z "${DEEPSEEK_API_KEY//[[:space:]]/}" ]]; then
    echo "Missing DeepSeek key. No model request sent." >&2
    exit 1
fi
if [[ "$DEEPSEEK_API_KEY" =~ [^[:graph:]] || "$DEEPSEEK_API_KEY" == sk-*sk-* ]]; then
    echo "Invalid paste. Enter a single key without spaces or control characters." >&2
    exit 1
fi
export DEEPSEEK_API_KEY
export PREFLIGHT_INPUTS='["Please inspect the mill labor record.","evidence"]'
export PREFLIGHT_EXPECTED='["Evidence discovered: The mill household was charged for the same shift twice.","The mill household was charged for the same shift twice."]'
echo "Inputs: $PREFLIGHT_INPUTS"
echo "Expected: $PREFLIGHT_EXPECTED"
mkdir "$run/game"
docker run --rm -e DEEPSEEK_API_KEY -e PREFLIGHT_INPUTS -e PREFLIGHT_EXPECTED \
    --mount "type=bind,source=$run/game,target=/results" \
    divine-healer:stage3 python preflight.py
unset DEEPSEEK_API_KEY
echo "Game preflight PASS: both answers matched in one session."
