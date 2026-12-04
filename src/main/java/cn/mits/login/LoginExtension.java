package cn.mits.login;

import cn.mits.nekogate.api.NekoGateAPI;
import cn.mits.nekogate.api.NekoGateEvents;
import cn.mits.nekogate.api.NekoGateExtension;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Sends separate welcome messages for Login-Hall's lobby and game entry points.
 * The extension has no dependency on Login-Hall itself; ports are configurable.
 */
public final class LoginExtension implements NekoGateExtension {
    private static final String PREFIX = "[Login] ";
    private NekoGateAPI api;
    private NekoGateAPI.Subscription joinSubscription;
    private Properties config;

    @Override
    public void onEnable(NekoGateAPI api) throws IOException {
        this.api = api;
        Path file = api.dataDirectory().resolve("login.properties");
        Files.createDirectories(file.getParent());
        this.config = loadConfig(file);
        this.joinSubscription = api.events().subscribe(
                NekoGateEvents.PlayerJoin.class, this::onPlayerJoin);
        System.out.println(PREFIX + "Enabled. Configuration: " + file.toAbsolutePath());
    }

    @Override
    public void onDisable() {
        if (this.joinSubscription != null) {
            this.joinSubscription.close();
            this.joinSubscription = null;
        }
        this.api = null;
        this.config = null;
    }

    private void onPlayerJoin(NekoGateEvents.PlayerJoin event) {
        if (event == null || event.player() == null || event.player().name() == null) return;

        int port = event.entryPort();
        int lobbyPort = portProperty("lobby.port", 25565);
        int gamePort = portProperty("game.port", 25566);
        String section;

        // Prefer an exact configured match. When ViaProxy cannot recover the
        // original client-facing port (or a tunnel exposes a translated port),
        // still show the basic lobby welcome instead of silently dropping it.
        if (gamePort > 0 && port == gamePort) {
            section = "game";
        } else if (lobbyPort > 0 && port == lobbyPort) {
            section = "lobby";
        } else if (booleanProperty("lobby.enabled", true)) {
            section = "lobby";
        } else if (booleanProperty("game.enabled", true)) {
            section = "game";
        } else {
            System.out.println(PREFIX + "Join ignored: player=" + event.player().name()
                    + " entryPort=" + port + " reason=no_enabled_welcome_section");
            return;
        }

        String playerName = event.player().name();
        if (!booleanProperty(section + ".enabled", true)) {
            System.out.println(PREFIX + "Join ignored: player=" + playerName
                    + " entryPort=" + port + " section=" + section + " reason=disabled");
            return;
        }

        String title = render(property(section + ".title", ""));
        String subtitle = render(property(section + ".subtitle", ""));
        String message = render(property(section + ".message", "")).replace("{player}", playerName);

        boolean titleSent = false;
        boolean messageSent = false;
        if (!title.isBlank() || !subtitle.isBlank()) {
            titleSent = this.api.players().sendTitle(playerName, title, subtitle,
                    intProperty("title.fade-in", 10),
                    intProperty("title.stay", 70),
                    intProperty("title.fade-out", 20));
        }
        if (!message.isBlank()) {
            messageSent = this.api.players().sendMessage(playerName, message);
        }

        System.out.println(PREFIX + "Join welcome: player=" + playerName
                + " entryPort=" + port + " section=" + section
                + " titleSent=" + titleSent + " messageSent=" + messageSent);
    }

    private Properties loadConfig(Path file) throws IOException {
        Properties properties = new Properties();
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
            return properties;
        }

        properties.setProperty("lobby.port", "25565");
        properties.setProperty("game.port", "25566");
        properties.setProperty("lobby.enabled", "true");
        properties.setProperty("lobby.title", "&b欢迎来到大厅");
        properties.setProperty("lobby.subtitle", "&f选择一个游戏开始冒险");
        properties.setProperty("lobby.message", "&a欢迎来到大厅！");
        properties.setProperty("game.enabled", "true");
        properties.setProperty("game.title", "&a欢迎进入服务器");
        properties.setProperty("game.subtitle", "&f祝你游戏愉快！");
        properties.setProperty("game.message", "&e欢迎 {player} 加入服务器！");
        properties.setProperty("title.fade-in", "10");
        properties.setProperty("title.stay", "70");
        properties.setProperty("title.fade-out", "20");
        try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            properties.store(writer, "Login welcome messages (Minecraft formatting codes: &a, &b, etc.)");
        }
        return properties;
    }

    private String property(String key, String fallback) {
        return this.config.getProperty(key, fallback).trim();
    }

    private int intProperty(String key, int fallback) {
        try {
            int value = Integer.parseInt(property(key, Integer.toString(fallback)));
            return Math.max(0, Math.min(value, 12000));
        } catch (NumberFormatException ignored) {
            System.err.println(PREFIX + "Invalid integer for " + key + "; using " + fallback);
            return fallback;
        }
    }

    private int portProperty(String key, int fallback) {
        try {
            int value = Integer.parseInt(property(key, Integer.toString(fallback)));
            return value >= -1 && value <= 65535 ? value : fallback;
        } catch (NumberFormatException ignored) {
            System.err.println(PREFIX + "Invalid port for " + key + "; using " + fallback);
            return fallback;
        }
    }

    private boolean booleanProperty(String key, boolean fallback) {
        String value = property(key, Boolean.toString(fallback));
        return Boolean.parseBoolean(value);
    }

    private static String render(String input) {
        StringBuilder result = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char current = input.charAt(i);
            if (current == '&' && i + 1 < input.length()) {
                char code = Character.toLowerCase(input.charAt(i + 1));
                if ("0123456789abcdefklmnor".indexOf(code) >= 0) {
                    result.append('\u00a7').append(code);
                    i++;
                    continue;
                }
            }
            result.append(current);
        }
        return result.toString();
    }
}
