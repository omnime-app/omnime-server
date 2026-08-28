#!/bin/sh
# Claude Code adapter: PostToolUse(Write|Edit) -> scripts/check-architecture.sh
# The rule itself lives in the shared script so CI and other agents run the same check.
# See AGENTS.md "Module dependency rule".
root=${CLAUDE_PROJECT_DIR:-.}
f=$(jq -r '.tool_input.file_path // .tool_response.filePath // empty')
[ -n "$f" ] || exit 0

case "$f" in
  */domain/*/src/*.java | domain/*/src/*.java) ;;
  *) exit 0 ;;
esac
[ -f "$f" ] || exit 0

out=$(sh "$root/scripts/check-architecture.sh" "$f") && exit 0

jq -n --arg out "$out" '{
  decision: "block",
  reason: ("Architecture violation (AGENTS.md: Module dependency rule).\n\n" + $out)
}'
exit 0
