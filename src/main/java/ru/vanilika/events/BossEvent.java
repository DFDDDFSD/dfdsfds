package ru.vanilika.events;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;

/** Босс: усиленный моб с умениями. Награда делится по нанесённому урону. */
final class BossEvent extends GameEvent {
    private final Random random = new Random();
    private final NamespacedKey mobKey;
    private BukkitTask task;
    private LivingEntity boss;
    private String bossName = "Босс";
    private double bossMoney;
    private String minionType = "ZOMBIE";
    private boolean running;
    private boolean enraged;
    private long endAt;
    private int tickCount;
    private Chunk ticketChunk;
    private String forcedType;
    private final Map<UUID, Double> damage = new HashMap<>();
    private final Set<UUID> minions = new HashSet<>();

    BossEvent(VanilikaEvents plugin, EventManager manager) {
        super(plugin, manager);
        this.mobKey = new NamespacedKey(plugin, "event_mob");
    }

    @Override
    String id() {
        return "boss";
    }

    @Override
    String title() {
        return "Босс";
    }

    @Override
    boolean available() {
        ConfigurationSection types = plugin.getConfig().getConfigurationSection("boss.types");
        return plugin.world() != null && types != null && !types.getKeys(false).isEmpty();
    }

    /** Следующий запуск возьмёт этого босса (для команды /events start boss <id>). */
    void force(String type) {
        forcedType = type;
    }

    boolean isBoss(Entity entity) {
        return running && boss != null && boss.getUniqueId().equals(entity.getUniqueId());
    }

    boolean isMinion(Entity entity) {
        return minions.contains(entity.getUniqueId());
    }

    @Override
    Location location() {
        return boss != null && boss.isValid() ? boss.getLocation() : null;
    }

    @Override
    boolean start() {
        ConfigurationSection types = plugin.getConfig().getConfigurationSection("boss.types");
        if (types == null) return false;
        List<String> ids = new ArrayList<>(types.getKeys(false));
        String id = forcedType != null && ids.contains(forcedType) ? forcedType : ids.get(random.nextInt(ids.size()));
        forcedType = null;
        ConfigurationSection s = types.getConfigurationSection(id);
        Location spot = plugin.randomSurface();
        if (s == null || spot == null) return false;
        EntityType type;
        try {
            type = EntityType.valueOf(s.getString("entity", "ZOMBIE").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Неизвестный моб у босса " + id);
            return false;
        }
        spot.getChunk().load(true);
        Entity entity = spot.getWorld().spawnEntity(spot, type);
        if (!(entity instanceof Mob mob)) {
            entity.remove();
            return false;
        }
        boss = mob;
        bossName = s.getString("name", id);
        bossMoney = s.getDouble("money", 50000);
        minionType = s.getString("minion", "ZOMBIE");
        double health = Math.max(20, s.getDouble("health", 1000));
        set(Attribute.MAX_HEALTH, health);
        mob.setHealth(health);
        set(Attribute.ATTACK_DAMAGE, s.getDouble("damage", 10));
        set(Attribute.MOVEMENT_SPEED, s.getDouble("speed", 0.28));
        set(Attribute.SCALE, s.getDouble("scale", 2.0));
        set(Attribute.KNOCKBACK_RESISTANCE, 0.8);
        set(Attribute.FOLLOW_RANGE, 64);
        mob.customName(VanilikaEvents.mm(bossName));
        mob.setCustomNameVisible(true);
        mob.setRemoveWhenFarAway(false);
        mob.setCanPickupItems(false);
        if (mob instanceof org.bukkit.entity.Zombie zombie) zombie.setShouldBurnInDay(false);
        mob.getEquipment().setHelmet(new ItemStack(Material.NETHERITE_HELMET));
        mob.getEquipment().setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
        if (type != EntityType.WITHER_SKELETON && type != EntityType.VINDICATOR) mob.getEquipment().setItemInMainHand(new ItemStack(Material.NETHERITE_SWORD));
        for (EquipmentSlot slot : EquipmentSlot.values()) mob.getEquipment().setDropChance(slot, 0f);
        mob.getPersistentDataContainer().set(mobKey, PersistentDataType.BYTE, (byte) 1);
        damage.clear();
        minions.clear();
        enraged = false;
        running = true;
        int minutes = Math.max(1, plugin.getConfig().getInt("boss.lifetime-minutes", 15));
        endAt = System.currentTimeMillis() + minutes * 60_000L;
        updateTicket();
        VanilikaEvents.announce("<red>Явился босс</red> " + bossName + "<gray>! Координаты: <white>X: " + spot.getBlockX() + ", Z: " + spot.getBlockZ()
                + "</white>. Награда делится по урону. Путь: <yellow>/events where",
                bossName, "<gray>X: " + spot.getBlockX() + "  Z: " + spot.getBlockZ(), Sound.ENTITY_ENDER_DRAGON_GROWL);
        showBar(BossBar.bossBar(VanilikaEvents.mm(bossName), 1f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_10));
        tickCount = 0;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
        return true;
    }

    private void set(Attribute attribute, double value) {
        if (boss != null && boss.getAttribute(attribute) != null) boss.getAttribute(attribute).setBaseValue(value);
    }

    private void updateTicket() {
        if (boss == null) return;
        Chunk now = boss.getLocation().getChunk();
        if (ticketChunk != null && ticketChunk.getX() == now.getX() && ticketChunk.getZ() == now.getZ()) return;
        if (ticketChunk != null) ticketChunk.removePluginChunkTicket(plugin);
        now.addPluginChunkTicket(plugin);
        ticketChunk = now;
    }

    private void tick() {
        tickCount++;
        if (boss == null || !boss.isValid()) {
            // босс исчез не от урона (например, выгрузился): завершаем без наград
            manager.finished(this, true);
            return;
        }
        long left = endAt - System.currentTimeMillis();
        if (left <= 0) {
            VanilikaEvents.announce("<gray>Босс " + bossName + "<gray> ушёл в тень: его никто не победил.", null, null, null);
            manager.finished(this, true);
            return;
        }
        updateTicket();
        double max = boss.getAttribute(Attribute.MAX_HEALTH) == null ? 1 : boss.getAttribute(Attribute.MAX_HEALTH).getValue();
        float progress = (float) Math.max(0, Math.min(1, boss.getHealth() / max));
        Location at = boss.getLocation();
        if (bar() != null) {
            bar().progress(progress);
            bar().name(VanilikaEvents.mm(bossName + " <gray>— " + Math.round(progress * 100) + "% <dark_gray>| <white>X: " + at.getBlockX() + " Z: " + at.getBlockZ()
                    + " <dark_gray>| <white>" + clock(left)));
        }
        if (!enraged && progress < 0.3f) {
            enraged = true;
            set(Attribute.MOVEMENT_SPEED, boss.getAttribute(Attribute.MOVEMENT_SPEED).getBaseValue() * 1.3);
            boss.getWorld().playSound(at, Sound.ENTITY_WITHER_SPAWN, 2f, 0.7f);
            for (Player p : nearby(30)) p.sendActionBar(VanilikaEvents.mm("<dark_red>Босс в ярости!"));
        }
        List<Player> near = nearby(40);
        if (boss instanceof Mob mob && !near.isEmpty() && (mob.getTarget() == null || !mob.getTarget().isValid())) {
            near.sort(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(at)));
            mob.setTarget(near.get(0));
        }
        int every = Math.max(2, plugin.getConfig().getInt("boss.ability-seconds", 8));
        if (tickCount % every == 0 && !nearby(25).isEmpty()) ability();
    }

    private List<Player> nearby(double radius) {
        List<Player> list = new ArrayList<>();
        if (boss == null) return list;
        for (Player p : boss.getWorld().getPlayers()) {
            if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR || p.isDead()) continue;
            if (p.getLocation().distanceSquared(boss.getLocation()) <= radius * radius) list.add(p);
        }
        return list;
    }

    // ---------- умения ----------

    private void ability() {
        switch (random.nextInt(3)) {
            case 0 -> shockwave();
            case 1 -> lightning();
            default -> summon();
        }
    }

    private void shockwave() {
        Location origin = boss.getLocation();
        World world = origin.getWorld();
        for (Player p : nearby(30)) p.sendActionBar(VanilikaEvents.mm("<red>Ударная волна! Отойдите или прыгайте!"));
        world.playSound(origin, Sound.ENTITY_IRON_GOLEM_ATTACK, 3f, 0.5f);
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI * 2 / 24;
            world.spawnParticle(Particle.CRIT, origin.clone().add(Math.cos(a) * 8, 0.3, Math.sin(a) * 8), 3, 0.1, 0.1, 0.1, 0);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (boss == null || !boss.isValid()) return;
            Location now = boss.getLocation();
            now.getWorld().spawnParticle(Particle.EXPLOSION, now, 6, 3, 0.3, 3, 0);
            now.getWorld().playSound(now, Sound.ENTITY_GENERIC_EXPLODE, 3f, 0.8f);
            double dmg = plugin.getConfig().getDouble("boss.shockwave-damage", 8);
            for (Player p : nearby(8)) {
                // тот, кто в прыжке, волну пропускает
                if (!p.isOnGround()) continue;
                p.damage(dmg, boss);
                Vector push = p.getLocation().toVector().subtract(now.toVector()).setY(0);
                if (push.lengthSquared() < 0.01) push = new Vector(1, 0, 0);
                p.setVelocity(push.normalize().multiply(1.1).setY(0.6));
            }
        }, 25L);
    }

    private void lightning() {
        List<Player> targets = nearby(30);
        Collections.shuffle(targets);
        double dmg = plugin.getConfig().getDouble("boss.lightning-damage", 6);
        for (Player p : targets.subList(0, Math.min(2, targets.size()))) {
            Location spot = p.getLocation();
            p.sendActionBar(VanilikaEvents.mm("<yellow>Босс целится в вас молнией! Бегите!"));
            spot.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, spot, 40, 1, 0.1, 1, 0.2);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (boss == null || !boss.isValid()) return;
                spot.getWorld().strikeLightningEffect(spot);
                for (Player hit : spot.getWorld().getPlayers()) {
                    if (hit.getLocation().distanceSquared(spot) <= 2.5 * 2.5) hit.damage(dmg, boss);
                }
            }, 30L);
        }
    }

    private void summon() {
        minions.removeIf(id -> Bukkit.getEntity(id) == null);
        if (minions.size() >= 8) return;
        EntityType type;
        try {
            type = EntityType.valueOf(minionType.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            type = EntityType.ZOMBIE;
        }
        int count = Math.max(1, plugin.getConfig().getInt("boss.minions", 3));
        Location origin = boss.getLocation();
        origin.getWorld().playSound(origin, Sound.ENTITY_EVOKER_PREPARE_SUMMON, 3f, 0.8f);
        for (int i = 0; i < count; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            Location at = origin.clone().add(Math.cos(a) * 3, 0, Math.sin(a) * 3);
            at.setY(origin.getWorld().getHighestBlockYAt(at) + 1);
            Entity entity = origin.getWorld().spawnEntity(at, type);
            if (entity instanceof org.bukkit.entity.Zombie zombie) {
                zombie.setBaby(false);
                zombie.setShouldBurnInDay(false);
            }
            if (entity instanceof LivingEntity living) {
                living.setRemoveWhenFarAway(true);
                living.getEquipment().setHelmet(new ItemStack(Material.IRON_HELMET));
                for (EquipmentSlot slot : EquipmentSlot.values()) living.getEquipment().setDropChance(slot, 0f);
            }
            entity.getPersistentDataContainer().set(mobKey, PersistentDataType.BYTE, (byte) 1);
            minions.add(entity.getUniqueId());
            origin.getWorld().spawnParticle(Particle.SOUL, at, 12, 0.3, 0.5, 0.3, 0.02);
        }
    }

    // ---------- урон и награда ----------

    void damaged(Player player, double amount) {
        if (!running || amount <= 0) return;
        damage.merge(player.getUniqueId(), amount, Double::sum);
    }

    void died() {
        if (!running) return;
        Map<UUID, Double> shares = new HashMap<>(damage);
        double total = shares.values().stream().mapToDouble(Double::doubleValue).sum();
        String name = bossName;
        double pool = bossMoney;
        List<Map.Entry<UUID, Double>> ranking = new ArrayList<>(shares.entrySet());
        ranking.sort(Map.Entry.<UUID, Double>comparingByValue().reversed());
        manager.finished(this, true);
        if (total <= 0) return;
        double minShare = plugin.getConfig().getDouble("boss.min-share-percent", 5) / 100.0;
        int points = plugin.getConfig().getInt("boss.pass-points", 100);
        StringBuilder text = new StringBuilder();
        boolean first = true;
        int place = 0;
        for (Map.Entry<UUID, Double> entry : ranking) {
            double share = entry.getValue() / total;
            if (share < minShare) continue;
            Player player = Bukkit.getPlayer(entry.getKey());
            place++;
            if (player == null) continue;
            double money = Math.round(pool * share);
            if (plugin.economy() != null && money > 0) plugin.economy().depositPlayer(player, money);
            for (String command : plugin.getConfig().getStringList("boss.commands-all")) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("%player%", player.getName()));
            }
            if (first) {
                first = false;
                for (String command : plugin.getConfig().getStringList("boss.commands-top")) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("%player%", player.getName()));
                }
            }
            VanilikaEvents.participated(player, points, "босс");
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            VanilikaEvents.send(player, "Ваш вклад: <white>" + Math.round(share * 100) + "%</white>, награда <gold>" + VanilikaEvents.fmt(money) + "</gold> монет.");
            if (place <= 3) text.append("\n<gray>").append(place).append(". <white>").append(player.getName()).append(" <gray>— ").append(Math.round(share * 100)).append("%");
        }
        VanilikaEvents.announce("Босс " + name + " <green>повержен!</green> Лучшие бойцы:" + text, null, null, Sound.UI_TOAST_CHALLENGE_COMPLETE);
    }

    @Override
    void stop(boolean forced) {
        if (!running) return;
        running = false;
        if (task != null) task.cancel();
        task = null;
        hideBar();
        if (boss != null && boss.isValid()) boss.remove();
        boss = null;
        for (UUID id : minions) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) entity.remove();
        }
        minions.clear();
        damage.clear();
        if (ticketChunk != null) {
            ticketChunk.removePluginChunkTicket(plugin);
            ticketChunk = null;
        }
    }

    @Override
    boolean active() {
        return running;
    }
}
