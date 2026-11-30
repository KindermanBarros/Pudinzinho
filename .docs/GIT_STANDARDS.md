# GIT_STANDARDS

> **Sealed.** Edit only when the user explicitly asks. Read this file only when the user asks for a git action.

## Rules

Jira prefix: None configured. Without a supplied ID, use only lab branches. Base branch: main.

- Create branches and commits only when the user asks.
- Never commit secrets, signing keys, `local.properties`, build outputs or IDE caches. Check `.gitignore` for them before staging.
- Jira ID format: `Pending-<number>`. Never invent an ID. If the user gave none and the branch type isn't `lab`, ask for it.

## Branches

Template: `<type>/<JIRA-ID>-<short-description-in-kebab-case>`

| Type | Use for |
|---|---|
| `feature` | Tasks, sub-tasks, improvements and stories |
| `bugfix` | Bugs |
| `hotfix` | Fixes that stabilize official releases |
| `lab` | Experiments. `lab/<short-description-in-kebab-case>` without a Jira ID is also allowed |

Branch names start with the Jira ID, then a brief description of about four words in lowercase kebab-case. Keep the Jira ID's capitalization. Example: `feature/Pending-1420-short-description`.

## Commits

Template: `<Category>: <Imperative description>`

| Category | Use for |
|---|---|
| `Feature` | New additions to the app |
| `Bug` | Corrections to existing behavior |
| `Docs` | Documentation changes |
| `Infra` | Only app infrastructure, API infrastructure, settings and library updates |

- Preserve this exact category capitalization. Jira IDs are not required for commits.
- Split changes into coherent commits by purpose. User-facing API features are Feature; API behavior corrections are Bug.
- Use the configured Git identity; do not overwrite another contributor's identity automatically.

- Capitalized imperative verb; subject 72 characters or fewer.
- Sign off with `git commit -s`.
- Subject and `Signed-off-by` trailer only; no body and no other trailers, unless the user asks.

## Remote and pull requests

Push and open pull requests only when the user asks. Always rebase onto the latest base branch before pushing.

```bash
git fetch origin main
git rebase origin/main
git push -u origin <branch-name>
```

Target base branch: `main` (for example `develop`, or `main` if the project has no `develop`).

Open the PR with the CLI for the host in use:

```bash
gh pr create --base main --title "<JIRA-ID>: <imperative description>"
```

Authenticate once against an enterprise host with `gh auth login --hostname github.com`, and verify with `gh auth status`. Leave this section out if the project doesn't use GitHub.

### PR body template

The PR body follows `.github/pull_request_template.md` when that file exists. If it doesn't, use these sections, in this order:

- `# Related Issue/s ID (e.g., Pending-000)`
- `# Task description`
- `# Test Scenario`
- `# Known Issues / Limitations`
- `# Changes`
- `# PR Checklist`
- `# Screenshots/Videos/Documentation (Mandatory for UI tasks)`
