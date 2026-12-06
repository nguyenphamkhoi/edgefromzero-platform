# docs/GLOSSARY.md format

## Structure

```md
# Glossary

The ubiquitous language of the EdgeFromZero platform: one section per module (bounded context). A term used in several
modules is defined in each, and the definitions say how they differ.

## Relationships between modules

- **Content → Forum**: every published Post has one Discussion thread
- **Journal → Forum**: a Shared trade is an anonymised copy of a Trade posted as a Thread

## Journal

**Trade**:
One position on one Trading account, from entry to the last exit, with its plan and its review.
_Avoid_: Order, deal, position (an MT5 deal is one fill of a Trade)

**R-multiple**:
The result of a Trade divided by its Initial risk (entry to stop-loss, times size).
_Avoid_: R:R, reward ratio

## Forum

**Accepted answer**:
The one Reply that the Thread's author (or a Moderator) marks as solving the question.
_Avoid_: Best answer, solution
```

## Rules

- **Be opinionated.** When multiple words exist for the same concept, pick the best one and list the others under `_Avoid_`.
- **Keep definitions tight.** One or two sentences max. Define what it IS, not what it does.
- **Only include terms specific to this project's domain** (blog, forum, trading). General programming concepts (timeouts,
  outbox, JWT) do not belong here, even if the project uses them extensively.
- **Group terms under their module's heading** (Identity, Content, Forum, Journal, Notification, Admin). Inside a module,
  subheadings are fine when natural clusters emerge.
- **Record the relationships** between modules (which events or facades connect them) at the top, in one line each.

When the current topic's module is unclear, infer it from the code involved; if still unclear, ask.
