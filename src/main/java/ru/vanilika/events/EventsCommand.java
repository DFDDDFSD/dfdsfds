package ru.vanilika.events;

import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class EventsCommand implements TabExecutor {
    private final VanilikaEvents plugin;
    private final EventManager manager;

    EventsCommand(VanilikaEvents plugin, EventManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
        boolean admin = sender.hasPermission(VanilikaEvents.ADMIN);
        switch (sub) {
            case "where", "где" -> where(sender);
            case "start" -> {
                if (!admin) return deny(sender);
                GameEvent event = args.length > 1 ? manager.events.get(args[1].toLowerCase(Locale.ROOT)) : null;
                if (event == null) {
                    VanilikaEvents.send(sender, "<yellow>/events start <gold-rush|meteor|boss> [id босса]");
                    return true;
                }
                if (event instanceof BossEvent boss && args.length > 2) boss.force(args[2].toLowerCase(Locale.ROOT));
                if (manager.current() != null) VanilikaEvents.send(sender, "<red>Сейчас уже идёт событие: " + manager.current().title() + ". Остановите: /events stop");
                else if (!manager.startEvent(event)) VanilikaEvents.send(sender, "<red>Не удалось запустить (нет Jobs, мира или места).");
            }
            case "stop" -> {
                if (!admin) return deny(sender);
                if (manager.current() == null) VanilikaEvents.send(sender, "Сейчас нет событий.");
                else {
                    manager.stopCurrent();
                    VanilikaEvents.send(sender, "<green>Событие остановлено.");
                }
            }
            case "reload" -> {
                if (!admin) return deny(sender);
                plugin.reloadConfig();
                VanilikaEvents.send(sender, "<green>Настройки перезагружены.");
            }
            default -> status(sender);
        }
        return true;
    }

    private boolean deny(CommandSender sender) {
        VanilikaEvents.send(sender, "<red>Нет прав.");
        return true;
    }

    private void status(CommandSender sender) {
        GameEvent current = manager.current();
        if (current != null) {
            VanilikaEvents.send(sender, "Сейчас идёт: <gold>" + current.title() + "</gold>."
                    + (current.location() != null ? " Путь к нему: <yellow>/events where" : ""));
            return;
        }
        long minutes = Math.max(0, (manager.nextAt() - System.currentTimeMillis()) / 60_000);
        VanilikaEvents.send(sender, "Сейчас событий нет. Следующее примерно через <white>" + minutes + " мин.</white>");
        VanilikaEvents.send(sender, "<gray>Бывают: золотая лихорадка (работы ×2), метеорит с добычей, боссы с наградой по урону.");
    }

    private void where(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            VanilikaEvents.send(sender, "Команда только для игроков.");
            return;
        }
        Location target = manager.where();
        if (target == null) {
            VanilikaEvents.send(player, "Сейчас нет события с местом на карте.");
            return;
        }
        if (!target.getWorld().equals(player.getWorld())) {
            VanilikaEvents.send(player, "Событие в другом мире: <white>" + target.getWorld().getName());
            return;
        }
        player.setCompassTarget(target);
        double distance = player.getLocation().distance(target);
        VanilikaEvents.send(player, "Координаты: <white>X: " + target.getBlockX() + ", Y: " + target.getBlockY() + ", Z: " + target.getBlockZ()
                + "</white>, расстояние <white>" + Math.round(distance) + " м.</white> Стрелка компаса теперь указывает туда.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        List<String> out = new ArrayList<>();
        boolean admin = sender.hasPermission(VanilikaEvents.ADMIN);
        if (args.length == 1) {
            out.add("where");
            if (admin) out.addAll(List.of("start", "stop", "reload"));
        } else if (admin && args.length == 2 && args[0].equalsIgnoreCase("start")) {
            out.addAll(manager.events.keySet());
        } else if (admin && args.length == 3 && args[0].equalsIgnoreCase("start") && args[1].equalsIgnoreCase("boss")) {
            ConfigurationSection types = plugin.getConfig().getConfigurationSection("boss.types");
            if (types != null) out.addAll(types.getKeys(false));
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
