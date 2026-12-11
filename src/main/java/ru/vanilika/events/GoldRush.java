package ru.vanilika.events;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.Locale;

/** Золотая лихорадка: работы платят больше. Сам буст считает VanilikaJobs. */
final class GoldRush extends GameEvent {
    private BukkitTask task;
    private long endAt;
    private long total;
    private boolean running;

    GoldRush(VanilikaEvents plugin, EventManager manager) {
        super(plugin, manager);
    }

    @Override
    String id() {
        return "gold-rush";
    }

    @Override
    String title() {
        return "Золотая лихорадка";
    }

    @Override
    boolean available() {
        return Bukkit.getPluginManager().getPlugin("VanilikaJobs") != null;
    }

    @Override
    boolean start() {
        int minutes = Math.max(1, plugin.getConfig().getInt("gold-rush.minutes", 15));
        double mult = Math.max(1.1, plugin.getConfig().getDouble("gold-rush.multiplier", 2.0));
        // /jobs boost сам объявит буст в чате
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "jobs boost all " + String.format(Locale.US, "%.1f", mult) + " " + minutes);
        total = minutes * 60_000L;
        endAt = System.currentTimeMillis() + total;
        running = true;
        VanilikaEvents.announce("<gold>Золотая лихорадка!</gold> Все работы приносят <yellow>×" + mult + "</yellow> в течение <white>" + minutes
                + " мин.</white> <click:run_command:'/jobs'><yellow><underlined>[Работы]</underlined></yellow></click>",
                "<gradient:#fde047:#f59e0b><bold>Золотая лихорадка</bold></gradient>", "<gray>Работы платят ×" + mult, Sound.UI_TOAST_CHALLENGE_COMPLETE);
        showBar(BossBar.bossBar(VanilikaEvents.mm("<gold>Золотая лихорадка"), 1f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS));
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::update, 20L, 20L);
        return true;
    }

    private void update() {
        long left = endAt - System.currentTimeMillis();
        if (left <= 0) {
            manager.finished(this, false);
            return;
        }
        BossBar bar = bar();
        if (bar != null) {
            bar.name(VanilikaEvents.mm("<gold>Золотая лихорадка <gray>— работы ×" + plugin.getConfig().getDouble("gold-rush.multiplier", 2.0)
                    + " <white>" + clock(left)));
            bar.progress(Math.max(0f, Math.min(1f, (float) left / total)));
        }
    }

    @Override
    void stop(boolean forced) {
        if (!running) return;
        running = false;
        if (task != null) task.cancel();
        task = null;
        hideBar();
        if (forced) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "jobs boost stop");
            return;
        }
        int points = plugin.getConfig().getInt("gold-rush.pass-points", 30);
        for (Player player : Bukkit.getOnlinePlayers()) VanilikaEvents.participated(player, points, "золотая лихорадка");
        VanilikaEvents.announce("Золотая лихорадка закончилась. До следующего события!", null, null, null);
    }

    @Override
    boolean active() {
        return running;
    }
}
