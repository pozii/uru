# Contributing to Uru

Thanks for wanting to help. Before you start, read what Uru is for, because every change is judged by it.

## What Uru is for

Uru takes the waiting out of Minecraft development. You save your code, Uru builds it and loads it on your local server, and you see the result and the errors in game.

A good contribution makes that loop faster, safer or clearer. Some examples:

- support for a new platform (Folia, Velocity, Fabric, NeoForge, Forge)
- clearer error messages, or errors that Uru doesn't catch yet
- fixes for plugins that don't reload cleanly
- less work for the developer between saving and testing

Some things don't fit, even if they're well made:

- features for live servers. Uru is local only and stays that way.
- web panels, dashboards and other extra layers between the developer and the game
- features that have nothing to do with the develop and test loop

If you're not sure, open an issue and ask before you write the code.

## About AI

Keep AI use low. You can use it to look something up or to get unstuck, but the work you send has to be yours:

- You understand every line and can explain why it's there.
- You ran it yourself on a real server.
- You wrote the pull request description and the issue yourself.

Large AI generated changes, made up test results and AI written issues will be closed. We'd rather review a small change you understand than a big one you don't.

## Getting started

You need Java 21 and Git. Gradle comes with the wrapper.

```
git clone https://github.com/pozii/uru.git
cd uru
./gradlew build
```

The plugin jar is in `apps/paper/build/libs`.

To start a test server with Uru already installed:

```
./gradlew :paper:runServer
```

Put any plugins you test with in `examples/`. That folder is ignored by git, so nothing in it ends up in the repo.

## Project layout

- `packages/core` is the part shared by every platform: building, watching files, error parsing.
- `apps/paper` is the Paper plugin.
- `build-logic` holds the shared Gradle setup.

New platforms go under `apps/`. Anything they share goes in `packages/core`.

## Code rules

- No comments in the code. No `//`, no `/** */`, no `#`. If the code needs a comment, rename or split it until it doesn't.
- Keep it short and simple. Don't add a class, a setting or a layer you don't need yet.
- Code, names and docs are in English.
- Don't add dependencies without asking first.
- Test on a real server before you open a pull request. Say which Minecraft version you tested on.

## Commits

Write commit messages so that someone who doesn't code can understand them.

```
Show compile errors with file and line in chat
```

not

```
fix: refactor Diagnostics regex handling
```

Don't add co-author lines or tool signatures to commits.

## Versions

Uru uses calendar versions: `YY.MM.DD.N`, for example `27.01.05.1`. `N` counts releases on that day. Development builds use the next release with `-dev` at the end. Only maintainers make releases.

## Pull requests

- One topic per pull request.
- Say what changed, why, and how you tested it.
- Link the issue if there is one.
- Screenshots or short videos from the game help a lot.

## Issues

When you report a bug, include:

- Uru version
- server software and Minecraft version
- what you did, what you expected, what happened
- the output of `/uru errors` and the server log, if there is an error
