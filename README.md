# Login

A lightweight NekoGate Java extension that displays configurable welcome titles and chat messages when a player enters a proxy entry point.

It is designed to work with [Login-Hall](https://github.com/XD1137/Login-Hall), but **does not depend on Login-Hall**. It listens to NekoGate's player-join event and identifies the entry point by the local port used by the player.

## Welcome behavior

| Player action | Entry port (default) | Display |
| --- | ---: | --- |
| First time entering the lobby | 25565 | Lobby title, subtitle, and chat welcome |
| `/ng start` enters the game server | 25566 | Game title, subtitle, and chat welcome |
| `/ng exit` returns to the lobby | 25565 | Lobby title, subtitle, and chat welcome |

The extension does not intercept commands or transfer packets. Login-Hall remains responsible for lobby routing and `/ng start` / `/ng exit`.

Without Login-Hall, set `lobby.port=-1` and set `game.port` to the proxy's normal listen port (commonly `25565`).

## Requirements

- NekoGate ViaProxy plugin with the entry-port and title API from [Minecraft-Tunnel-Local PR #76](https://github.com/MITS-CN/Minecraft-Tunnel-Local/pull/76)
- Java 17+
- Gradle

## Build

Build the NekoGate API JAR from the Minecraft-Tunnel-Local checkout:

```powershell
Push-Location ..\Minecraft-Tunnel-Local
gradle -p viaproxy-plugin apiJar
Pop-Location
```

Then build this project, pointing Gradle at the generated API JAR:

```powershell
gradle clean build -PnekogateApiJar=..\Minecraft-Tunnel-Local\viaproxy-plugin\build\libs\nekogate-api-1.1.0.jar
```

The output is `build/libs/login-extension.jar`.

## Install

1. Build `login-extension.jar`.
2. Place it in `plugins/NekoGate/extensions/`.
3. Restart ViaProxy.
4. Edit `plugins/NekoGate/login.properties` generated on first startup.

Do not put this JAR in ViaProxy's top-level `plugins/` directory: it is a NekoGate Java extension, not a standalone ViaProxy plugin.

## Configuration

The extension creates this file on first startup:

```properties
lobby.port=25565
game.port=25566

lobby.enabled=true
lobby.title=&b欢迎来到大厅
lobby.subtitle=&f选择一个游戏开始冒险
lobby.message=&a欢迎来到大厅！

game.enabled=true
game.title=&a欢迎进入服务器
game.subtitle=&f祝你游戏愉快！
game.message=&e欢迎 {player} 加入服务器！

title.fade-in=10
title.stay=70
title.fade-out=20
```

- Ports must match the player's **client-facing proxy entry ports**, not the backend server ports.
- Color and formatting codes using `&` are supported (for example `&a`, `&l`, and `&r`).
- `{player}` is replaced with the player's current name in chat messages.
- Title timings are measured in Minecraft ticks (20 ticks = 1 second).
- Unknown entry ports are ignored. This prevents accidental lobby/game message mix-ups.
- Changes are read when the extension starts; restart ViaProxy after editing the file.

## Compatibility

The extension is deliberately independent of Login-Hall classes and APIs. With Login-Hall installed, the default ports match its lobby and game entry points. If Login-Hall is absent, configure the normal game entry port and disable the lobby entry as described above.
