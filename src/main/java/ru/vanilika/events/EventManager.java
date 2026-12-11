package ru.vanilika.events;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Планировщик: выбирает и запускает события по расписанию. */
final class EventManager {
    private final VanilikaEvents plugin;
    private final Random random = new Random();
    final Map<String, GameEvent> events = new LinkedHashMap<>();
    private final MeteorEvent meteor;
    private final BossEvent boss;
    private GameEvent current;
    private long nextAt;
    private boolean warned;

    EventManager(VanilikaEvents plugin) {
        this.plugin = plugin;
        this.meteor = new MeteorEvent(plugin, this);
        this.boss = new BossEvent(plugin, this);
        for (GameEvent event : List.of(new GoldRush(plugin, this), meteor, boss)) events.put(event.id(), event);
        schedule();
    }

    MeteorEvent meteor() {
        return meteor;
    }

    BossEvent boss() {
        return boss;
    }

    GameEvent current() {
        return current != null && current.active() ? current : null;
    }

    long nextAt() {
        return nextAt;
    }

    void schedule() {
        int min = Math.max(1, plugin.getConfig().getInt("interval-minutes.min", 60));
        int max = Math.max(min, plugin.getConfig().getInt("interval-minutes.max", 120));
        nextAt = System.currentTimeMillis() + (min + random.nextInt(max - min + 1)) * 60_000L;
        warned = false;
    }

    /** Раз в 5 секунд. */
    void tick() {
        if (!plugin.getConfig().getBoolean("enabled", true)) return;
        if (current != null && !current.active()) current = null;
        if (current != null) return;
        long now = System.currentTimeMillis();
        long warnMs = Math.max(0, plugin.getConfig().getLong("warn-minutes", 2)) * 60_000L;
        if (!warned && warnMs > 0 && now >= nextAt - warnMs && now < nextAt && online() >= minPlayers()) {
            warned = true;
            VanilikaEvents.announce("<yellow>Через " + (warnMs / 60_000) + " мин. начнётся мировое событие!</yellow> Будьте готовы.", null, null, Sound.BLOCK_NOTE_BLOCK_BELL);
        }
        if (now < nextAt) return;
        if (online() < minPlayers()) {
            nextAt = now + 5 * 60_000L;
            warned = false;
            return;
        }
        GameEvent chosen = pick();
        if (chosen == null || !startEvent(chosen)) nextAt = now + 10 * 60_000L;
    }

    private int online() {
        return Bukkit.getOnlinePlayers().size();
    }

    private int minPlayers() {
        return Math.max(0, plugin.getConfig().getInt("min-players", 1));
    }

    private GameEvent pick() {
        List<GameEvent> pool = new ArrayList<>();
        int total = 0;
        for (GameEvent event : events.values()) {
            int weight = Math.max(0, plugin.getConfig().getInt("weights." + event.id(), 0));
            if (weight <= 0 || !event.available()) continue;
            pool.add(event);
            total += weight;
        }
        if (pool.isEmpty()) return null;
        int roll = random.nextInt(total);
        for (GameEvent event : pool) {
            roll -= plugin.getConfig().getInt("weights." + event.id(), 0);
            if (roll < 0) return event;
        }
        return pool.get(0);
    }

    /** Запуск вручную или по расписанию. */
    boolean startEvent(GameEvent event) {
        if (current() != null) return false;
        if (!event.available() || !event.start()) return false;
        current = event;
        return true;
    }

    /** Событие само сообщает, что закончилось. */
    void finished(GameEvent event, boolean forced) {
        event.stop(forced);
        if (current == event) current = null;
        schedule();
    }

    void stopCurrent() {
        GameEvent event = current();
        if (event != null) finished(event, true);
    }

    void shutdown() {
        for (GameEvent event : events.values()) if (event.active()) event.stop(true);
        current = null;
    }

    void onJoin(Player player) {
        GameEvent event = current();
        if (event != null) event.onJoin(player);
    }

    Location where() {
        GameEvent event = current();
        return event == null ? null : event.location();
    }
}
