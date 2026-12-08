# Contributing to Uru

Thanks for your interest in Uru. Please read this before you start.

## Project goal

Uru aims to make Minecraft development faster. You save your code, Uru builds it and loads it on your local server, and you can see the logs and errors directly in the game.

Your contribution should support this goal. For example:

- support for new platforms like Folia, Velocity, Fabric, NeoForge and Forge
- better error messages
- fixes for plugins that don't reload correctly
- anything that makes the time between saving and testing shorter

These are not a good fit for Uru:

- features for live servers, Uru works only on local servers
- web panels or dashboards
- features that are not related to developing and testing

If you are not sure about your idea, open an issue first and ask.

## AI usage

Please try to reduce the use of AI. You can use it for research or when you are stuck, but the work you send must be yours.

- You should understand every line you send.
- You should test it on a real server yourself.
- You should write your issue and pull request description yourself.

Big AI generated changes, fake test results and AI written issues will be closed.

## Getting started

You need Java 21 and Git.

```
git clone https://github.com/pozii/uru.git
cd uru
./gradlew build
```

The jar is in `apps/paper/build/libs`. To start a test server with Uru:

```
./gradlew :paper:runServer
```

You can put the plugins you test with in the `examples/` folder. This folder is ignored by git.

## Project structure

- `packages/core` is the shared part for all platforms
- `apps/paper` is the Paper plugin
- `build-logic` is the shared Gradle setup

New platforms go to `apps/`, shared code goes to `packages/core`.

## Pull requests

- Keep one topic in one pull request.
- Write what you changed, why, and how you tested it.
- Write which Minecraft version you tested on.
- If there is an issue for it, link it.
- Screenshots or videos from the game are very helpful.

## Reporting issues

When you report a bug, please add:

- Uru version
- server software and Minecraft version
- what you did, what you expected and what happened
- the output of `/uru errors` and the server log if there is an error
