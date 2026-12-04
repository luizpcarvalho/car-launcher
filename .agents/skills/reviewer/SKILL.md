---
name: repo-code-review
description: >
  Review changes made to the current repository using a plan .md file in docs/specs
  as context, and write a structured review report to docs/specs/review-<slug>.md.
---

# Human-Like Code Review

Review changes made to the current repository with a code-review mindset and produce a copy/paste-friendly markdown file of feedback. Context is the foundation: understand the problem, intended solution, and surrounding architecture before judging the diff. Findings are the primary focus: prioritize architecture, over-complexity, bugs, regressions, security edge cases, and missing tests. Do not make code changes unless the user explicitly asks for them.

## Input

Inspect the current repository changes (working tree, staged changes, and/or recent commits on the branch) and look for a plan `.md` file in `docs/specs/` (for example, `docs/specs/<name>-plan.md` or another plan `.md` in `docs/specs/`).
If no plan `.md` file is found in `docs/specs/` or is unclear, ask the user which `docs/specs/*.md` plan file to use before proceeding.

## Workflow

1. Locate the relevant implementation plan `.md` file in `docs/specs/` and read it thoroughly.
2. Inspect the changes made to the current repository using git status and git diff commands (for example, `git status`, `git diff`, `git diff --staged`, or branch diff against the base branch).
3. If the plan or changes reference external specs, tickets, or notes in `docs/specs/` or the repo, read them for additional context.
4. Build a short context model: what problem is being solved, what behavior is expected, which modules or layers are affected, and what constraints come from the plan `.md`, specs, or existing code.
5. Review the changes thoroughly with a critical, code-review mindset.
6. Produce a new `.md` file named `review-<slug>.md` (derived from the plan/feature name, e.g. `review-xyz-bug.md` or `review-xyz-bug-plan.md`) inside `docs/specs/`. Create the directory if needed (`mkdir -p docs/specs`) and write to `docs/specs/review-<slug>.md`. Print the path to the file when done so the user can open it.
7. Before finishing, clean up any temporary scratch files created during review so no stray temporary files remain.

## Temporary File Hygiene

Prefer reading git output directly instead of writing extra files. If you need scratch files for a complex review (for example, a saved diff or extracted file contents), remove them before you finish. Do not leave temporary diff files, extracted source files, or empty temporary files behind.

## Context-First Review

Do not start from the changed lines alone. First understand the problem being solved, the exact behavior promised by the plan in `docs/specs/`, which architectural layer should own it, which existing patterns or helpers it should fit, and the important edge cases: security, permissions, malformed input, compatibility, persistence, concurrency, and rollback behavior.
If the context is missing or contradictory, say so in `## General` and review the diff with that uncertainty explicit instead of inventing requirements.

## What to Prioritize

Findings must be the primary focus, ordered by severity (most severe first):
- Architecture fit: behavior in the wrong package/layer, duplicated ownership, leaky contracts, bypassed services, missing authorization boundaries, or changes that do not fit the larger system.
- Solution complexity: too much code for the problem, speculative abstraction, or custom logic where an existing helper, API, or simpler approach would solve it.
- Bugs and behavioral regressions: logic errors, off-by-one, null/undefined handling, incorrect conditions, changed defaults, altered output shape, or broken existing workflows.
- Security edge cases: injection, auth/authorization gaps, unsafe input handling, secret exposure, SSRF/path traversal risks, privilege escalation, unbounded resource use, and missing validation at trust boundaries.
- Code quality: unclear contracts, brittle coupling, weak typing, needless casts, duplicated code, error handling that hides failures, or deviation from established patterns.
- Missing tests: missing coverage for the actual change, important edge cases, or the behavior promised by the plan.

Style, naming, and minor nits come last, and only if they genuinely matter.

## Architecture and Complexity Checks

For non-trivial changes, compare nearby implementations and shared utilities. Ask whether the behavior belongs in the controller, service, repository, UI/store, shared API type, or existing helper utility. If 100 lines could reasonably be 10, explain the simpler shape and why it is safer or easier to maintain. Do not flag complexity just because the diff is large; flag it when the extra code creates risk, duplicate behavior, or avoidable maintenance cost.

## Backward Compatibility

Check that the change does not break backward compatibility for existing callers, consumers, or stored data/workflows (renamed or removed parameters/fields, changed defaults, altered output shape, or different behavior for the same input).
If there is a risk of broken backward compatibility, point out the risk and suggest a backward-compatible path or versioned change rather than altering existing behavior in place.

## Review Checklist

Use this checklist while reviewing. Do not force comments for every category, but make sure the diff has been checked against these common failure modes.

### Memory Leaks
- Event listeners / subscriptions added without a corresponding remove/unsubscribe
- Timers / intervals that are never cleared or cancelled
- Closures that capture large objects and outlive their scope
- Caches or maps that grow without eviction logic
- Streams, connections, or file handles opened but not closed on all code paths, including error paths
- Fields holding references that should be cleared on dispose/destroy/close

### Edge Cases
- Null / nil / undefined inputs - are they guarded or documented as preconditions?
- Empty collections or maps - does the code handle empty inputs?
- Off-by-one errors in loops, slices, or pagination
- Concurrent / re-entrant calls - are async methods safe to call twice in flight?
- Race conditions between async operations that share mutable state, cursors, locks, polling, or background tasks
- Integer overflow / precision loss for numeric fields
- Partial failure in multi-step operations - is state left consistent?
- Missing default / exhaustive handling in switch or match expressions over union/sealed types

### Persistence / API Contracts
- Migrations, foreign keys, rollback behavior, and entity/schema fields line up
- Authorization, ownership, and tenant/project/user scoping are enforced in the appropriate service/domain layer, not only at entrypoints
- Package and module boundaries are respected without leaking internal or transport-specific concerns into core/domain layers

### Readability
- Method or function names that don't match what they do
- Boolean parameters that obscure call-site intent (prefer structured options or overloads)
- Deep nesting (> 3 levels) - early returns or extraction help
- Magic numbers or strings without named constants
- Comments that restate the code instead of explaining why
- Inconsistent naming conventions within the same file or module
- Excessive type assertions or casts instead of safe type narrowing/guards

### Method / Function Size
- Flag any method or function over ~100 lines for a refactor suggestion
- Flag functions growing complex: many parameters (> 4), deeply nested conditions, multiple levels of abstraction mixed together
- Suggest extraction by responsibility: setup, core logic, teardown - each can be its own well-named helper
- For complex switch/if-chains, suggest a dispatch table, lookup map, or strategy pattern where it simplifies future extension

## Severity and Priority Definitions

| Severity | Meaning |
| --- | --- |
| Critical | Data loss, crash, security hole, or resource leak that will occur in production |
| High | Likely to cause bugs or silent failures under realistic inputs |
| Medium | Reduces robustness or will cause problems as the code grows |
| Low | Style, readability, or minor improvement |

| Priority | Meaning |
| --- | --- |
| P1 | Must fix before finishing/merging |
| P2 | Should fix now or as an immediate follow-up |
| P3 | Nice to have, can be filed as a follow-up task |

## Output Format

The markdown file (`docs/specs/review-<slug>.md`) must contain:
- A header with the target/plan name, plan file path, and date of review.
- A `## Hints for a reviewer` section (see below).
- A `## General` section (see below).
- A `## Comments` section with a list of review comments in this format:
  `file name + line number + comment`
- A plain-text `## Issue Summary` section at the end of the review (omit categories with no issues).
- Comments should be easy to copy/paste. Do not quote comments using `>` - just write them directly.

It is totally okay to have no line comments. Do not force findings or point out minor things just to have something to say. In those cases, prefer an empty comments list and a short positive `## General` comment.
When a comment suggests something different, be precise about it. Either propose the actual code change (a short snippet or suggestion block the author can apply directly) or, if a full snippet isn't practical, state the concrete direction (which function/value/approach to use) rather than a vague hint. Avoid comments like "this could be cleaner" with no actionable next step.

## Issue Summary

After the prose review, always end with a plain-text `## Issue Summary` section. If there are no issues in a category, skip that category rather than adding empty headings.
Use this format:

## Issue Summary

1. Critical / P1 / Memory leak
   Location: `path/to/file.ts:42`
   Interval/timer in constructor is never cleared.

2. High / P2 / Edge case
   Location: `path/to/service.ts:100`
   No guard for empty array - crashes on `arr[0].id`.

3. Medium / P3 / Method size
   Location: `path/to/handler.ts:buildFoo()`
   80-line method mixes validation, mapping and I/O; suggest splitting into three helpers.

## Hints for a reviewer

Right after the header, include a `## Hints for a reviewer` section to orient the human reviewer before they read the diff:
- A short reason why the changes were made (the problem solved or goal from the plan).
- A few basic words explaining the solution, without overcomplication.

Keep it to a couple of sentences. It is about saving the reviewer time, not a detailed write-up.

## General Summary Comment

Before the line-by-line comments, include a `## General` section that can be pasted as the review summary. Make it sound human and natural - it is okay to start with something short and friendly like "Hey, nice job on this" when the change deserves it. Then add any top-level feedback across the changes that does not belong on a single line - e.g. design or architecture concerns, alignment or gaps against the plan in `docs/specs/`, an implicit/type-unsafe contract between files, repeated patterns, scope, or missing test coverage of the actual change.
- Keep it short and conversational. Don't repeat or summarize the individual line comments here.
- The exception is a big design issue with the overall solution: when the whole approach is wrong or has a structural problem, explain the overall idea here rather than scattering it across individual comments.
- If there is genuinely nothing across the changes to raise, write a short positive review summary and move on - do not pad it.

## Line Number Rules

Line numbers MUST be the actual line numbers in the file on the updated/current state (the new/right side of the diff), NOT the position within the diff hunk.
To get the correct line number: look at the `@@` hunk header (e.g. `@@ -19,10 +19,9 @@`). The `+19` means the new file starts at line 19. Count down from there for each line that is a context line (` `) or an added line (`+`). Skip removed lines (`-`) - they don't exist in the new file.
Example: if a hunk says `@@ -10,5 +10,6 @@` and you want to comment on the 3rd non-removed line in that hunk, the line number is `10 + 2 = 12`.
Never guess line numbers. Always compute them from the hunk headers.

## Consistency Validation

Before suggesting a change to a pattern (naming, structure, style), check whether the same pattern is used elsewhere in the codebase or in similar files/modules. If it is an established convention, do NOT flag it. Only comment if something genuinely deviates from existing patterns.

## Formatting Rules

- Never use long dashes or em-dashes. Use `-` instead.
- Keep comments as short as possible. One sentence is ideal.
- For line comments, avoid filler like "Nice work!", "Looks great!", or "Good job here." - keep them actionable or questioning.

## Tone

Write review comments naturally, like a friendly human reviewer.
Feel free to use phrases like:
- How about...
- I wonder if...
- WDYT?
  You can also insert an emoji from time to time 🙂
  Keep comments friendly, short, and collaborative. Avoid judgmental wording like "you made a mistake" or anything overly critical.

## Important

Do not make code changes unless the user explicitly asks for them. This skill produces a review, not a patch.
The very last sentence of your reply must be a clickable Markdown link to the review file, so the user can open it from the agent chat immediately. Use this format: `[docs/specs/review-<slug>.md](docs/specs/review-<slug>.md)`. Nothing should come after the link.
