# DART Client

A Minecraft: Java Edition launcher with an in-game client for Windows and Linux.

## Features

- Manage Minecraft versions, instances, accounts, mods, resource packs, shaders, and modpacks.
- Find compatible performance mods for the instance and detected hardware. Tune video settings, memory, and Java options per instance.
- Open the in-game menu with **Right Shift** for HUD tools, modules, custom skies, cosmetics, and friends.
- Share profiles, chat, and use voice calls with other DART Client players.

## Install

**Windows:** Download and run [DART-Client-Setup.exe](https://github.com/retakesrunsyou/DART/releases/latest).

**Linux:** Download and run `DART-Client-Linux-Setup` from the [latest release](https://github.com/retakesrunsyou/DART/releases/latest). For a portable install, use `DART-Client-x86_64.AppImage`.

The launcher checks for updates. Your worlds and settings stay on your computer.

## Your data

| | Linux | Windows |
|---|---|---|
| Worlds and game files | `~/.local/share/dart-client/` | `%LOCALAPPDATA%\DART Client\` |
| Settings and accounts | `~/.config/dart-client/` | `%APPDATA%\DART Client\` |

On first launch, DART Client moves files from its previous storage folders when possible. If a destination already contains a file with the same name, it keeps the existing file and leaves the other copy in the old folder.

## Install from source

Download `dart-client-launcher.zip` from [Releases](https://github.com/retakesrunsyou/DART/releases), extract it, and run `bash install.sh` from the extracted folder. On Ubuntu, Mint, or Debian, install any system packages the script reports, then run it again.

## Help

Report a problem at [GitHub Issues](https://github.com/retakesrunsyou/DART/issues). Include your operating system and the last lines printed by the launcher or installer.

DART Client is not an official Minecraft product and is not associated with Mojang or Microsoft.
