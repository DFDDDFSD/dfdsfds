package ru.vanilika.events;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/** Метеорит: падение, воронка, бочки с добычей и стражи. */
final class MeteorEvent extends GameEvent {
    private static final Material[] CRATER = {Material.BLACKSTONE, Material.COBBLED_DEEPSLATE, Material.TUFF, Material.COAL_BLOCK, Material.BASALT};
    private static final int[][] SPOTS = {{0, 0}, {2, 0}, {-2, 0}, {0, 2}, {0, -2}};

    private record Loot(Material material, int min, int max, int weight) {}

    private final Random random = new Random();
    private final NamespacedKey mobKey;
    private BukkitTask task;
    private Location target;
    private boolean running;
    private boolean landed;
    private long impactAt;
    private long endAt;
    private long countdownTotal;
    private final List<BlockState> restore = new ArrayList<>();
    private final Set<String> barrels = new HashSet<>();
    private final Set<String> opened = new HashSet<>();
    private final Set<UUID> guards = new HashSet<>();
    private int tickCount;

    MeteorEvent(VanilikaEvents plugin, EventManager manager) {
        super(plugin, manager);
        this.mobKey = new NamespacedKey(plugin, "event_mob");
    }

    @Override
    String id() {
        return "meteor";
    }

    @Override
    String title() {
        return "Метеорит";
    }

    @Override
    boolean available() {
        return plugin.world() != null;
    }

    @Override
    Location location() {
        return target == null ? null : target.clone();
    }

    boolean isBarrel(Block block) {
        return running && barrels.contains(key(block));
    }

    private static String key(Block block) {
        return block.getWorld().getUID() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
    }

    boolean isGuard(Entity entity) {
        return guards.contains(entity.getUniqueId());
    }

    @Override
    boolean start() {
        Location spot = plugin.randomSurface();
        if (spot == null) return false;
        target = spot;
        int seconds = Math.max(10, plugin.getConfig().getInt("meteor.countdown-seconds", 90));
        countdownTotal = seconds * 1000L;
        impactAt = System.currentTimeMillis() + countdownTotal;
        landed = false;
        running = true;
        opened.clear();
        barrels.clear();
        VanilikaEvents.announce("<red>Метеорит падает!</red> Через <white>" + seconds + " с.</white> он упадёт в районе <white>X: "
                + target.getBlockX() + ", Z: " + target.getBlockZ() + "</white>. Внутри добыча, но её охраняют. Подскажет путь: <yellow>/events where",
                "<gradient:#f97316:#dc2626><bold>Метеорит падает!</bold></gradient>", "<gray>X: " + target.getBlockX() + "  Z: " + target.getBlockZ(), Sound.ENTITY_WITHER_SPAWN);
        showBar(BossBar.bossBar(VanilikaEvents.mm("<red>Метеорит"), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS));
        tickCount = 0;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 5L, 5L);
        return true;
    }

    private void tick() {
        tickCount++;
        long now = System.currentTimeMillis();
        World world = target.getWorld();
        if (!landed) {
            long left = impactAt - now;
            if (left <= 0) {
                impact();
                return;
            }
            // след метеорита в последние 8 секунд
            if (left <= 8000) {
                double height = 5 + (left / 8000.0) * 90;
                Location trail = target.clone().add(0, height, 0);
                world.spawnParticle(Particle.FLAME, trail, 40, 1.2, 1.2, 1.2, 0.05);
                world.spawnParticle(Particle.LARGE_SMOKE, trail, 25, 1.5, 1.5, 1.5, 0.02);
                world.spawnParticle(Particle.LAVA, trail, 6, 1, 1, 1, 0);
            }
            if (tickCount % 4 == 0 && bar() != null) {
                bar().name(VanilikaEvents.mm("<red>Метеорит упадёт через <white>" + clock(left) + " <gray>X: " + target.getBlockX() + " Z: " + target.getBlockZ()));
                bar().progress(Math.max(0f, Math.min(1f, (float) left / countdownTotal)));
            }
            return;
        }
        long left = endAt - now;
        if (left <= 0) {
            manager.finished(this, false);
            return;
        }
        if (tickCount % 4 == 0) {
            if (bar() != null) {
                bar().name(VanilikaEvents.mm("<light_purple>Метеорит упал <gray>X: " + target.getBlockX() + " Y: " + target.getBlockY() + " Z: " + target.getBlockZ()
                        + " <white>" + clock(left)));
                bar().progress(Math.max(0f, Math.min(1f, (float) left / Math.max(1, endAt - impactAt))));
            }
            for (String spot : barrels) {
                String[] p = spot.split(":");
                Location l = new Location(world, Integer.parseInt(p[1]) + 0.5, Integer.parseInt(p[2]) + 1.3, Integer.parseInt(p[3]) + 0.5);
                if (!opened.contains(spot)) world.spawnParticle(Particle.END_ROD, l, 4, 0.2, 0.3, 0.2, 0.02);
            }
        }
    }

    private void impact() {
        landed = true;
        World world = target.getWorld();
        Location center = target.clone().add(0, -1, 0);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, center, 3, 1.5, 0.5, 1.5, 0);
        world.spawnParticle(Particle.LAVA, center, 80, 3, 1, 3, 0);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 6f, 0.6f);
        // воронка: только верхний слой, потом всё вернётся на место
        int cx = target.getBlockX();
        int cz = target.getBlockZ();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (dx * dx + dz * dz > 10) continue;
                Block top = world.getBlockAt(cx + dx, world.getHighestBlockYAt(cx + dx, cz + dz), cz + dz);
                if (!top.getType().isSolid() || top.getState() instanceof Container) continue;
                restore.add(top.getState());
                top.setType(CRATER[random.nextInt(CRATER.length)], false);
            }
        }
        List<Loot> loot = parseLoot();
        int count = Math.max(1, Math.min(5, plugin.getConfig().getInt("meteor.barrels", 3)));
        int rolls = Math.max(1, plugin.getConfig().getInt("meteor.rolls", 6));
        for (int i = 0; i < count; i++) {
            int x = cx + SPOTS[i][0];
            int z = cz + SPOTS[i][1];
            Block ground = world.getBlockAt(x, world.getHighestBlockYAt(x, z), z);
            Block spot = ground.getRelative(0, 1, 0);
            restore.add(spot.getState());
            spot.setType(Material.BARREL, false);
            if (spot.getState() instanceof Container container) {
                fill(container.getInventory(), loot, rolls);
                barrels.add(key(spot));
            }
        }
        spawnGuards();
        int minutes = Math.max(1, plugin.getConfig().getInt("meteor.lifetime-minutes", 10));
        endAt = System.currentTimeMillis() + minutes * 60_000L;
        if (bar() != null) bar().color(BossBar.Color.PURPLE);
        VanilikaEvents.announce("<light_purple>Метеорит упал!</light_purple> <white>X: " + target.getBlockX() + ", Y: " + target.getBlockY() + ", Z: " + target.getBlockZ()
                + "</white>. Бочки с добычей ждут <white>" + minutes + " мин.</white> Осторожно, стражи!", null, null, Sound.ENTITY_GENERIC_EXPLODE);
    }

    private List<Loot> parseLoot() {
        List<Loot> list = new ArrayList<>();
        for (String line : plugin.getConfig().getStringList("meteor.loot")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length < 3) continue;
            Material material = Material.matchMaterial(parts[0]);
            if (material == null || !material.isItem()) continue;
            try {
                String[] range = parts[1].split("-");
                int min = Math.max(1, Integer.parseInt(range[0]));
                int max = Math.max(min, range.length > 1 ? Integer.parseInt(range[1]) : min);
                list.add(new Loot(material, min, max, Math.max(1, Integer.parseInt(parts[2]))));
            } catch (NumberFormatException ignored) {
            }
        }
        return list;
    }

    private void fill(Inventory inventory, List<Loot> loot, int rolls) {
        if (loot.isEmpty()) return;
        int total = loot.stream().mapToInt(Loot::weight).sum();
        for (int i = 0; i < rolls; i++) {
            int roll = random.nextInt(total);
            Loot chosen = loot.get(0);
            for (Loot l : loot) {
                roll -= l.weight();
                if (roll < 0) {
                    chosen = l;
                    break;
                }
            }
            int amount = Math.min(chosen.material().getMaxStackSize(), chosen.min() + random.nextInt(chosen.max() - chosen.min() + 1));
            int slot = random.nextInt(inventory.getSize());
            for (int tries = 0; tries < inventory.getSize() && inventory.getItem(slot) != null; tries++) slot = (slot + 1) % inventory.getSize();
            if (inventory.getItem(slot) == null) inventory.setItem(slot, new ItemStack(chosen.material(), amount));
        }
    }

    private void spawnGuards() {
        World world = target.getWorld();
        int count = Math.max(0, plugin.getConfig().getInt("meteor.guards", 4));
        for (int i = 0; i < count; i++) {
            double angle = i * (Math.PI * 2 / Math.max(1, count));
            Location at = target.clone().add(Math.cos(angle) * 5, 0, Math.sin(angle) * 5);
            at.setY(world.getHighestBlockYAt(at) + 1);
            Zombie guard = (Zombie) world.spawnEntity(at, EntityType.ZOMBIE);
            guard.customName(VanilikaEvents.mm("<gradient:#f97316:#7f1d1d>Страж метеорита</gradient>"));
            guard.setCustomNameVisible(true);
            guard.setRemoveWhenFarAway(false);
            guard.setCanPickupItems(false);
            guard.setShouldBurnInDay(false);
            if (guard.getAttribute(Attribute.MAX_HEALTH) != null) guard.getAttribute(Attribute.MAX_HEALTH).setBaseValue(40);
            guard.setHealth(40);
            guard.getEquipment().setHelmet(new ItemStack(Material.IRON_HELMET));
            guard.getEquipment().setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
            guard.getEquipment().setItemInMainHand(new ItemStack(Material.IRON_SWORD));
            for (EquipmentSlot slot : EquipmentSlot.values()) guard.getEquipment().setDropChance(slot, 0f);
            guard.getPersistentDataContainer().set(mobKey, PersistentDataType.BYTE, (byte) 1);
            guards.add(guard.getUniqueId());
        }
    }

    /** Игрок открыл бочку: первому на каждой бочке - деньги и очки пропуска. */
    void opened(Player player, Block block) {
        String key = key(block);
        if (!running || !barrels.contains(key) || !opened.add(key)) return;
        int min = plugin.getConfig().getInt("meteor.money-min", 3000);
        int max = Math.max(min, plugin.getConfig().getInt("meteor.money-max", 12000));
        double money = min + random.nextInt(max - min + 1);
        if (plugin.economy() != null) plugin.economy().depositPlayer(player, money);
        VanilikaEvents.send(player, "Вы нашли метеоритные сбережения: <gold>" + VanilikaEvents.fmt(money) + "</gold> монет!");
        VanilikaEvents.participated(player, plugin.getConfig().getInt("meteor.pass-points", 40), "метеорит");
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.5f);
    }

    @Override
    void stop(boolean forced) {
        if (!running) return;
        running = false;
        if (task != null) task.cancel();
        task = null;
        hideBar();
        for (UUID id : guards) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) entity.remove();
        }
        guards.clear();
        // закрываем бочки у игроков и возвращаем местность
        for (String spot : barrels) {
            String[] p = spot.split(":");
            World world = Bukkit.getWorld(UUID.fromString(p[0]));
            if (world == null) continue;
            Block block = world.getBlockAt(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
            if (block.getState() instanceof Container container) {
                for (var viewer : new ArrayList<>(container.getInventory().getViewers())) viewer.closeInventory();
                container.getInventory().clear();
            }
        }
        for (int i = restore.size() - 1; i >= 0; i--) {
            try {
                restore.get(i).update(true, false);
            } catch (RuntimeException ignored) {
            }
        }
        restore.clear();
        barrels.clear();
        if (!forced && landed) VanilikaEvents.announce("Метеоритные бочки исчезли. До следующего события!", null, null, null);
        target = null;
        landed = false;
    }

    @Override
    boolean active() {
        return running;
    }
}
