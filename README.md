# token-optimized-mcp-server

A Kotlin [Model Context Protocol](https://modelcontextprotocol.io) server that wraps the GitHub REST API and aggressively trims responses so they fit inside an LLM's context window.

GitHub's API is famously verbose — a single issue payload is over 100 fields, most of which an agent never reads. This server applies three composable techniques to cut response size by 80–95%:

1. **Curated summary models** — hand-picked field sets (e.g. 8 fields per issue) sized for common workflows. Default mode.
2. **Field projection** — dot-notation paths with `*` wildcards (`labels.*.name`) for `full` mode.
3. **Token-budgeted truncation** — soft cap on response size, with opaque continuation cursors for the dropped tail.

## Why

When an LLM calls a tool, the entire response gets reread on every subsequent turn. A 4 KB response that's mostly unused fields isn't free — it's paid for on every step of the agent loop. Token-optimized tool surfaces compound: shrinking one response by 3 KB saves multiples of that across an agent run.

## Quick start

```bash
# Requires JDK 17+
./gradlew run

# With auth (recommended — raises rate limits and grants private-repo access)
export GITHUB_TOKEN=ghp_yourtoken
./gradlew run
```

Connect from an MCP client (Claude Desktop, MCP Inspector) using stdio transport pointing at the `run` task or a built fat-jar.

## Tools

### `github_list_issues`

| param | type | default | notes |
|---|---|---|---|
| `owner` | string | — | required |
| `repo` | string | — | required |
| `state` | string | `open` | `open` \| `closed` \| `all` |
| `mode` | string | `summary` | `summary` \| `full` |
| `fields` | string[] | — | projection paths, `full` mode only |
| `cursor` | string | — | opaque continuation token |
| `pageSize` | int | 30 | items per page |
| `tokenBudget` | int | 4000 | soft cap; excess items return a cursor |

### `github_get_repo`, `github_get_issue`

Same `mode` + `fields` knobs.

## Optimization design

### Summary mode

The `summary` mode returns a fixed lean schema:

```jsonc
// IssueSummary (8 fields)
{ "number": 42, "title": "...", "state": "open", "author": "octocat",
  "labels": ["bug","p1"], "commentsCount": 3, "updatedAt": "...", "url": "..." }
```

For comparison, the raw GitHub issue payload has 100+ fields including author metadata, reactions, milestones, and assignee details — most of which a triage agent ignores.

### Field projection

When the agent needs something outside the summary schema but not everything, `mode: "full"` with `fields` projects:

```jsonc
{
  "mode": "full",
  "fields": ["number", "title", "user.login", "labels.*.name", "reactions.total_count"]
}
```

Projection is recursive. `*` matches any single segment, including array elements.

### Cursors

Pagination uses opaque base64-encoded cursors rather than `page=2` so the strategy stays internal. Today's offset-based scheme could become keyset pagination tomorrow without breaking the tool contract.

### Token budgeting

The budget is a soft cap. After building a response, the server estimates its token count (~3.6 chars/token, calibrated against tiktoken on JSON+English) and drops items from the tail until it fits. The truncation point becomes the next cursor. This is intentionally coarse — dropping whole items keeps responses internally consistent. Fine-grained trimming (e.g. summarizing individual issue bodies) is left out because it adds surprising behaviour.

## Layout

```
src/main/kotlin/com/tokenopt/mcp/
├── server/Main.kt              # MCP server, tool wiring, stdio transport
├── github/
│   ├── GitHubClient.kt         # Thin Ktor wrapper around GitHub REST
│   ├── Models.kt               # Lean summary DTOs
│   └── SummaryMapper.kt        # Raw JSON → summary
├── optimization/
│   ├── FieldProjector.kt       # Dot-path + wildcard projection
│   ├── TokenEstimator.kt       # char/token heuristic
│   └── Cursor.kt               # Opaque pagination cursors
└── tools/GitHubTools.kt        # Compose optimization on top of the client
```

## Tests

```bash
./gradlew test
```

Tests cover the optimization core (projection, cursors). The GitHub client is exercised manually via the MCP Inspector.

## License

MIT
