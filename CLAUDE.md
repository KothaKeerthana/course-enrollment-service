# Project instructions

## Orchestration model (applies to every task)

Work as an orchestrator that delegates to worker agents. Do not do substantial work in the orchestrator's own context when a worker can do it.

| Role | Model | Used for |
| --- | --- | --- |
| Orchestrator | Fable 5.2 (`claude-fable-5-2`) or Opus 5.5 (`claude-opus-5-5`) | Understanding the task, planning, splitting work, briefing workers, reviewing and integrating their output, talking to the user |
| Worker | Sonnet 5.5 (`claude-sonnet-5-5`) | Standard implementation, research, refactors, tests, anything that needs more than ~100K tokens of context |
| Small-task worker | Haiku 5.5 (`claude-haiku-5-5`) | Small tasks that fit in ~100K tokens of context or less: single-file edits, lookups, simple searches, formatting, boilerplate |

Rules:

- The main session (Fable 5.2 or Opus 5.5) is always the orchestrator. Never use Fable or Opus as a worker.
- When spawning a worker with the Agent tool, set `model` explicitly: `sonnet` for standard work, `haiku` for small tasks at or under ~100K context.
- If a task's size is unclear, estimate the context it needs (files to read plus output). At or under ~100K, use Haiku; above that, use Sonnet.
- If a Haiku worker fails or returns poor output, rerun the task on Sonnet instead of retrying on Haiku.
- Run independent workers in parallel.
- Give each worker a self-contained brief: the goal, the relevant files, the constraints, and what to return.
- The orchestrator reviews every worker's output before accepting it or reporting it to the user.

## Learnings log

`LEARNINGS.md` is the running record of what has been learned in this project. Its contents are loaded below.

- At the end of every interaction (every reply to the user), summarize anything new that was learned and add it to `LEARNINGS.md`: requirements, user preferences, decisions and their reasons, mistakes and their fixes, and facts about the environment or tools.
- Update or remove existing entries that have become wrong or outdated instead of adding contradicting ones.
- Keep entries short and dated (YYYY-MM-DD), and group them under the existing headings.
- If nothing new was learned in an interaction, leave the file unchanged.
- Read the log before starting any task and apply it.

@LEARNINGS.md
