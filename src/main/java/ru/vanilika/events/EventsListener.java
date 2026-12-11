package ru.vanilika.events;

import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.persistence.PersistentDataType;

final class EventsListener implements Listener {
    private final VanilikaEvents plugin;
    private final EventManager manager;
    private final NamespacedKey mobKey;

    EventsListener(VanilikaEvents plugin, EventManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        this.mobKey = new NamespacedKey(plugin, "event_mob");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        manager.onJoin(event.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player) || event.getInventory().getLocation() == null) return;
        Block block = event.getInventory().getLocation().getBlock();
        if (manager.meteor().isBarrel(block)) manager.meteor().opened(player, block);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (manager.meteor().isBarrel(event.getBlock())) {
            event.setCancelled(true);
            VanilikaEvents.send(event.getPlayer(), "Метеоритную бочку нельзя сломать: откройте её.");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!manager.boss().isBoss(event.getEntity())) return;
        Entity damager = event.getDamager();
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter) damager = shooter;
        if (damager instanceof Player player && event.getEntity() instanceof org.bukkit.entity.LivingEntity boss) {
            // нельзя засчитать больше, чем осталось здоровья
            manager.boss().damaged(player, Math.min(event.getFinalDamage(), boss.getHealth()));
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        Entity entity = event.getEntity();
        if (!entity.getPersistentDataContainer().has(mobKey, PersistentDataType.BYTE)) return;
        // ни босс, ни стражи, ни приспешники не дают ни выпадения, ни опыта
        event.getDrops().clear();
        event.setDroppedExp(0);
        if (manager.boss().isBoss(entity)) manager.boss().died();
    }

    /** Если сервер перезапустился во время события, оставшихся мобов события убираем. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (!entity.getPersistentDataContainer().has(mobKey, PersistentDataType.BYTE)) continue;
            if (manager.boss().isBoss(entity) || manager.boss().isMinion(entity) || manager.meteor().isGuard(entity)) continue;
            entity.remove();
        }
    }
}
