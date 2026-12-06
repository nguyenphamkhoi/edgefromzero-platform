# 0020. Giscus discussions are not imported; every old post gets a fresh forum thread

- Status: Accepted
- Date: 2026-12-06
- Feature: MIG-01, CMS-08

## Context

The static blog's comments are GitHub Discussions in the public repository `edgefromzero-comments`, shown by Giscus. The
platform's comments are the forum: each published post has one Discussion thread (CMS-08). Importing the discussions would
mean GitHub's GraphQL API, a mapping of GitHub accounts to platform accounts that do not exist, and copied text whose
authors never agreed to the move.

## Decision

The owner's decision: discussions are **not** imported. The import (MIG-01) publishes every old post, and
`content.post.published` creates its Discussion thread as for a new post, with the post's original publication date shown on
the post. The `edgefromzero-comments` repository is left as it is (it stays readable on GitHub); the platform does not
link to it.

## Consequences

- Old comments stay on GitHub, not on the platform; the cut-over announcement can say so.
- No GitHub API or token is needed for the migration.
