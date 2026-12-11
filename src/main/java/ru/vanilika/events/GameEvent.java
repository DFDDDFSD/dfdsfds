package ru.vanilika.events;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Одно мировое событие. */
abstract class GameEvent {
    protected final VanilikaEvents plugin;
    protected final EventManager manager;
    private BossBar bar;

    GameEvent(VanilikaEvents plugin, EventManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    abstract String id();

    abstract String title();

    /** Можно ли запустить сейчас (например, есть ли нужный плагин). */
    abstract boolean available();

    /** Запускает событие; false, если не получилось. */
    abstract boolean start();

    /** Завершает событие и убирает всё, что оно создало. forced - остановлено админом или выключением. */
    abstract void stop(boolean forced);

    abstract boolean active();

    /** Где происходит событие, или null. */
    Location location() {
        return null;
    }

    void onJoin(Player player) {
        if (bar != null) player.showBossBar(bar);
    }

    protected void showBar(BossBar value) {
        hideBar();
        bar = value;
        for (Player player : Bukkit.getOnlinePlayers()) player.showBossBar(value);
    }

    protected BossBar bar() {
        return bar;
    }

    protected void hideBar() {
        if (bar == null) return;
        for (Player player : Bukkit.getOnlinePlayers()) player.hideBossBar(bar);
        bar = null;
    }

    protected static String clock(long millis) {
        long seconds = Math.max(0, millis / 1000);
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }
}
