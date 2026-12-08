<p align="center">
  <img src="https://myimgs.org/storage/images/100717/uru1.png" width="220">
</p>

**Uru** is a developer tool that makes your Minecraft workflow fully autonomous without having to go through the build process yourself, allowing you to test it directly on your local server.

## What is it made for?

It aims to reduce the wait time developers experience when developing projects for Minecraft, like building by hand, copying jars and restarting the server, so they can focus on the code.

## Requirements
- Paper and Paper-based distributions
- Minecraft version 1.21.11 and later
- Java 21 or newer versions
- A local server
- Gradle or Maven project with `plugin.yml`

> [!WARNING]
> Uru works only on local Minecraft servers

## Installation

1. Put the Uru jar in your server's `plugins` folder.
2. Set `server-ip=127.0.0.1` in `server.properties`.
3. Start the server.

## Getting started

Add your project folder:

```
/uru add /path/to/your-plugin
```

Uru builds it, loads it and keeps watching the folder. Edit your code, save, and the new version is on the server a few seconds later.

If your plugin jar comes from a specific Gradle task, tell Uru which one:

```
/uru task your-plugin :plugin:shadowJar
```

When something breaks:

```
/uru errors
/uru trace 1
```

## Commands

All commands need the `uru.use` permission (op by default).

<details>
<summary>Show all commands</summary>

| Command | What it does |
|---|---|
| `/uru add <path>` | Adds a project and starts watching it |
| `/uru remove <project>` | Unloads the plugin and removes the project |
| `/uru reload <project>` | Builds and reloads right now |
| `/uru task <project> [tasks]` | Sets the build tasks, empty goes back to default |
| `/uru pause <project>` | Stops automatic builds |
| `/uru resume <project>` | Starts them again and builds what changed |
| `/uru status` | Shows what each project is doing |
| `/uru cancel [project]` | Stops the running build |
| `/uru logs <project> [lines]` | Shows the plugin's last log lines |
| `/uru config <project>` | Lists the plugin's data folder |
| `/uru reset <project> confirm` | Deletes the plugin's data and starts it fresh |
| `/uru errors [project]` | Lists open errors |
| `/uru errors clear [project]` | Clears the error list |
| `/uru trace <number> [page]` | Shows the full stack trace of an error |
| `/uru watch-errors` | Shows new errors on your screen |
| `/uru leaks [project]` | Checks what the old version left behind |
| `/uru list` | Lists all projects |

</details>

## Limitations

- Plugins with `paper-plugin.yml` can't be loaded while the server is running.
- Plugins that depend on your plugin are not reloaded with it.

## Contributing

For more detailed information, please read the [contributing guide](CONTRIBUTING.md).
