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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Sends separate welcome messages for Login-Hall's lobby and game entry points.
 * The extension has no dependency on Login-Hall itself; ports are configurable.
 */
public final class LoginExtension implements NekoGateExtension {
    private static final String PREFIX = "[Login] ";
    private NekoGateAPI api;
    private NekoGateAPI.Subscription joinSubscription;
    private Properties config;
    private final AtomicBoolean active = new AtomicBoolean();

    @Override
    public void onEnable(NekoGateAPI api) throws IOException {
        verifyApiVersion();
        this.api = api;
        Path file = api.dataDirectory().resolve("login.properties");
        Files.createDirectories(file.getParent());
        this.config = loadConfig(file);
        this.active.set(true);
        this.joinSubscription = api.events().subscribe(
                NekoGateEvents.PlayerJoin.class, this::onPlayerJoin);
        System.out.println(PREFIX + "Enabled. Configuration: " + file.toAbsolutePath());
    }

    private static void verifyApiVersion() {
        try {
            int major = NekoGateAPI.class.getField("API_VERSION").getInt(null);
            int minor = NekoGateAPI.class.getField("API_MINOR_VERSION").getInt(null);
            NekoGateApiCompatibility.requireVersion(major, minor);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not read the runtime NekoGate API version", error);
        }
    }

    @Override
    public void onDisable() {
        this.active.set(false);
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
        String route = event.route();
        String section;

        // Login-Hall's route metadata is authoritative when available. This
        // distinguishes lobby/game sessions even when both share one TCP port.
        if ("lobby".equalsIgnoreCase(route) || "game".equalsIgnoreCase(route)) {
            section = route.toLowerCase(java.util.Locale.ROOT);
        // Backward-compatible fallback for proxies without route metadata.
        } else if (gamePort > 0 && port == gamePort) {
            section = "game";
        } else if (lobbyPort > 0 && port == lobbyPort) {
            section = "lobby";
        } else if (booleanProperty("lobby.enabled", true)) {
            section = "lobby";
        } else if (booleanProperty("game.enabled", true)) {
            section = "game";
        } else {
            System.out.println(PREFIX + "Join ignored: player=" + event.player().name()
                    + " entryPort=" + port + " route=" + route
                    + " reason=no_enabled_welcome_section");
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

        int fadeIn = intProperty("title.fade-in", 10);
        int stay = intProperty("title.stay", 70);
        int fadeOut = intProperty("title.fade-out", 20);
        boolean titleRequested = !title.isBlank() || !subtitle.isBlank();
        boolean messageRequested = !message.isBlank();
        // PlayerJoin is published from inside the backend packet handler. Do not
        // inject packets re-entrantly while ViaVersion is still translating that
        // packet; defer the first welcome send until the current packet has left
        // the pipeline.
        scheduleInitialSend(playerName, port, section, title, subtitle, message,
                fadeIn, stay, fadeOut, titleRequested, messageRequested);
    }

    private void scheduleInitialSend(String playerName, int port, String section,
                                     String title, String subtitle, String message,
                                     int fadeIn, int stay, int fadeOut,
                                     boolean titleRequested, boolean messageRequested) {
        NekoGateAPI targetApi = this.api;
        CompletableFuture.delayedExecutor(150, TimeUnit.MILLISECONDS).execute(() -> {
            if (!this.active.get() || this.api != targetApi) return;
            if (targetApi.players().find(playerName).isEmpty()) {
                System.out.println(PREFIX + "Join welcome skipped: player=" + playerName
                        + " reason=player_not_online");
                return;
            }

            boolean titleSent = !titleRequested || targetApi.players().sendTitle(
                    playerName, title, subtitle, fadeIn, stay, fadeOut);
            boolean messageSent = !messageRequested || targetApi.players().sendMessage(playerName, message);

            System.out.println(PREFIX + "Join welcome: player=" + playerName
                    + " entryPort=" + port + " section=" + section
                    + " titleSent=" + (titleRequested && titleSent)
                    + " messageSent=" + (messageRequested && messageSent));

            if ((titleRequested && !titleSent) || (messageRequested && !messageSent)) {
                scheduleRetry(playerName, title, subtitle, message, fadeIn, stay, fadeOut,
                        titleRequested && !titleSent, messageRequested && !messageSent);
            }
        });
    }

    private void scheduleRetry(String playerName, String title, String subtitle, String message,
                               int fadeIn, int stay, int fadeOut,
                               boolean retryTitle, boolean retryMessage) {
        NekoGateAPI targetApi = this.api;
        CompletableFuture.delayedExecutor(150, TimeUnit.MILLISECONDS).execute(() -> {
            if (!this.active.get() || this.api != targetApi) return;
            if (targetApi.players().find(playerName).isEmpty()) {
                System.out.println(PREFIX + "Join welcome retry skipped: player=" + playerName
                        + " reason=player_not_online");
                return;
            }

            boolean titleSent = !retryTitle || targetApi.players().sendTitle(
                    playerName, title, subtitle, fadeIn, stay, fadeOut);
            boolean messageSent = !retryMessage || targetApi.players().sendMessage(playerName, message);
            System.out.println(PREFIX + "Join welcome retry: player=" + playerName
                    + " titleRetried=" + retryTitle + " titleSent=" + (retryTitle && titleSent)
                    + " messageRetried=" + retryMessage + " messageSent=" + (retryMessage && messageSent));
        });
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
