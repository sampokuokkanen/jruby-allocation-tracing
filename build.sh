#!/bin/sh
# Usage: build.sh path/to/jruby.jar
set -e
[ -f "$1" ] || { echo "usage: $0 path/to/jruby.jar" >&2; exit 1; }
jruby_jar=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
cd "$(dirname "$0")"
bin="${JAVA_HOME:+$JAVA_HOME/bin/}"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
"${bin}javac" -proc:none --release 21 -d "$out/agent" ext/agent/allocation_tracing/*.java
printf 'Premain-Class: allocation_tracing.Hook\nAgent-Class: allocation_tracing.Hook\nBoot-Class-Path: agent.jar\nCan-Retransform-Classes: true\n' > "$out/manifest"
"${bin}jar" cfm lib/jruby/allocation_tracing/agent.jar "$out/manifest" -C "$out/agent" .
"${bin}javac" -proc:none --release 21 -cp "$jruby_jar:$out/agent" -d "$out/tracer" ext/jruby/allocation_tracing/*.java
"${bin}jar" cf lib/jruby/allocation_tracing/tracer.jar -C "$out/tracer" .
