package ru.vanilika.events;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;
import java.util.Random;

public final class VanilikaEvents extends JavaPlugin {
    static final String BRAND = "<gradient:#fb923c:#f43f5e><bold>События</bold></gradient>";
    static final String ADMIN = "vanilikaevents.admin";
    private static final Random RANDOM = new Random();

    private EventManager manager;
    private Economy economy;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        manager = new EventManager(this);
        getServer().getPluginManager().registerEvents(new EventsListener(this, manager), this);
        EventsCommand command = new EventsCommand(this, manager);
        getCommand("events").setExecutor(command);
        getCommand("events").setTabCompleter(command);
        getServer().getScheduler().runTaskTimer(this, manager::tick, 200L, 100L);
    }

    @Override
    public void onDisable() {
        if (manager != null) manager.shutdown();
    }

    Economy economy() {
        if (economy == null) {
            RegisteredServiceProvider<Economy> provider = getServer().getServicesManager().getRegistration(Economy.class);
            if (provider != null) economy = provider.getProvider();
        }
        return economy;
    }

    World world() {
        return Bukkit.getWorld(getConfig().getString("world", "world"));
    }

    static Component mm(String text) {
        return MiniMessage.miniMessage().deserialize(text);
    }

    static void send(CommandSender to, String text) {
        to.sendMessage(mm(BRAND + " <dark_gray>»</dark_gray> <gray>" + text));
    }

    static String fmt(double value) {
        return String.format(Locale.US, "%,d", Math.round(value)).replace(',', ' ');
    }

    /** Объявление всем: чат, заголовок и звук. */
    static void announce(String chat, String title, String subtitle, Sound sound) {
        Bukkit.broadcast(mm(BRAND + " <dark_gray>»</dark_gray> <gray>" + chat));
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (title != null) player.showTitle(Title.title(mm(title), mm(subtitle == null ? "" : subtitle)));
            if (sound != null) player.playSound(player.getLocation(), sound, 1f, 1f);
        }
    }

    /** Случайная точка на поверхности в кольце вокруг спавна мира; null, если не нашлось. */
    Location randomSurface() {
        World world = world();
        if (world == null) return null;
        Location center = world.getSpawnLocation();
        int min = Math.max(0, getConfig().getInt("location.min-radius", 350));
        int max = Math.max(min + 1, getConfig().getInt("location.max-radius", 1500));
        for (int attempt = 0; attempt < 40; attempt++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2;
            double radius = min + RANDOM.nextDouble() * (max - min);
            int x = (int) Math.round(center.getX() + Math.cos(angle) * radius);
            int z = (int) Math.round(center.getZ() + Math.sin(angle) * radius);
            if (!world.getWorldBorder().isInside(new Location(world, x, 64, z))) continue;
            int y = world.getHighestBlockYAt(x, z);
            Block ground = world.getBlockAt(x, y, z);
            Material type = ground.getType();
            if (ground.isLiquid() || type.name().endsWith("_LEAVES") || type == Material.ICE || type == Material.POWDER_SNOW
                    || type == Material.AIR || !type.isSolid()) continue;
            return new Location(world, x + 0.5, y + 1, z + 0.5);
        }
        return null;
    }

    // ---------- связь с другими плагинами (через рефлексию, они необязательны) ----------

    static void passPoints(Player player, int points, String reason) {
        Plugin pass = Bukkit.getPluginManager().getPlugin("VanilikaPass");
        if (pass == null || !pass.isEnabled() || points <= 0) return;
        try {
            pass.getClass().getMethod("addPoints", Player.class, int.class, String.class).invoke(pass, player, points, reason);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    static void passMission(Player player, String type, int amount) {
        Plugin pass = Bukkit.getPluginManager().getPlugin("VanilikaPass");
        if (pass == null || !pass.isEnabled()) return;
        try {
            pass.getClass().getMethod("missionProgress", Player.class, String.class, int.class).invoke(pass, player, type, amount);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    /** Участие в событии: очки пропуска и задание дня. */
    static void participated(Player player, int points, String reason) {
        passPoints(player, points, reason);
        passMission(player, "EVENT", 1);
    }
}
