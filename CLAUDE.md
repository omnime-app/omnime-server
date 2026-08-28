# CLAUDE.md

The instructions for this repository live in [`AGENTS.md`](AGENTS.md), which is shared by every AI
coding agent. **Read `AGENTS.md` before making any change.**

Do not add repository guidance here — it belongs in `AGENTS.md` so other agents see it too. This file
exists only because Claude Code looks for it by name.

Claude Code specifics:

- `.claude/settings.json` — hooks (Claude Code format)
- `.claude/hooks/` — thin adapters that call `scripts/check-architecture.sh`
- `.claude/skills/` — skills such as `/verify`

The rules those adapters enforce are documented in `AGENTS.md`, and the checks themselves are in
`scripts/`, so they work outside Claude Code too.
