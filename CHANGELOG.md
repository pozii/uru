# Changelog

## Unreleased

## 26.12.09.1

First release of Uru for Paper servers.

- Add your plugin project with `/uru add` and Uru watches it. When you save, it builds and loads the new version on your local server without a restart.
- Works with Gradle and Maven projects. You can set a custom build task with `/uru task`.
- Logs and errors of your plugin show up in the game, with the file and line where the error happened.
- `/uru errors` lists open errors. They clear themselves when you fix them.
- Uru warns you when the old version of your plugin leaves something running after a reload. You can check it with `/uru leaks`.
- Pause, resume and cancel builds, see recent logs, list and reset plugin data.
- Uru works only on local servers. It turns itself off on live servers.
