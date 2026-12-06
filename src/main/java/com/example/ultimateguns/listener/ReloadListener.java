package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.AmmoType;
import com.example.ultimateguns.manager.AmmoManager;
import com.example.ultimateguns.util.MessageUtil;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * プレイヤー退出・死亡・持ち替え・ドロップ時のリロード管理および手元マガジンの手動弾込めを処理するリスナー
 */
public class ReloadListener implements Listener {

    private final UltimateGuns plugin;

    public ReloadListener(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    /**
     * プレイヤーが退出した際にリロードタスクをキャンセルする
     */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        plugin.getReloadManager().cancelReload(event.getPlayer().getUniqueId());
        plugin.getCooldownManager().clearCooldown(event.getPlayer().getUniqueId());
    }

    /**
     * プレイヤー死亡時にリロードとクールダウンをキャンセルする
     */
    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        plugin.getReloadManager().cancelReload(event.getEntity().getUniqueId());
        plugin.getCooldownManager().clearCooldown(event.getEntity().getUniqueId());
    }

    /**
     * リロード中にホットバースロットを切り替えた場合はリロードを中断する
     */
    @EventHandler(ignoreCancelled = true)
    public void onItemHeld(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        if (plugin.getReloadManager().isReloading(player.getUniqueId())) {
            plugin.getReloadManager().cancelReload(player.getUniqueId());
            MessageUtil.sendActionBar(player, "&c✖ 持ち替えによりリロードを中断しました");
        }
    }

    /**
     * リロード中の銃をドロップした場合はリロードを中断し、ドロップアイテムの表示も復元する
     */
    @EventHandler(ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        ItemStack dropped = event.getItemDrop().getItemStack();
        if (plugin.getReloadManager().isReloading(player.getUniqueId()) && plugin.getGunItem().isGun(dropped)) {
            plugin.getReloadManager().cancelReload(player.getUniqueId());
            plugin.getGunItem().setReloadingState(dropped, false);
            event.getItemDrop().setItemStack(dropped);
            MessageUtil.sendActionBar(player, "&c✖ ドロップによりリロードを中断しました");
        }
    }

    /**
     * リロード中にFキーでオフハンドと入れ替えようとした場合は誤操作防止のためキャンセルする
     */
    @EventHandler(ignoreCancelled = true)
    public void onSwapHandItems(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (plugin.getReloadManager().isReloading(player.getUniqueId())) {
            event.setCancelled(true);
            MessageUtil.sendActionBar(player, "&c⚠ リロード中はオフハンドに持ち替えられません");
        }
    }

    /**
     * リロード中にインベントリ内で銃を移動しようとした場合は参照ズレ防止のためキャンセルする
     */
    @EventHandler(ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!plugin.getReloadManager().isReloading(player.getUniqueId())) return;

        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        boolean involvesGun = plugin.getGunItem().isGun(current) || plugin.getGunItem().isGun(cursor);
        if (!involvesGun && event.getHotbarButton() >= 0) {
            ItemStack hotbarItem = player.getInventory().getItem(event.getHotbarButton());
            involvesGun = plugin.getGunItem().isGun(hotbarItem);
        }
        if (involvesGun) {
            event.setCancelled(true);
            MessageUtil.sendActionBar(player, "&c⚠ リロード中は銃を移動できません");
        }
    }

    /**
     * 手元のマガジンをShift+右クリックで弾込め（充填）する処理 (案A: 一括即時装填)
     */
    @EventHandler
    public void onMagazineRefillInteract(PlayerInteractEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        if (!player.isSneaking()) return;

        ItemStack item = player.getInventory().getItemInMainHand();
        if (item == null || item.getType() == Material.AIR) return;
        if (!plugin.getGunItem().isAmmo(item) || !plugin.getGunItem().isMagazine(item)) return;

        event.setCancelled(true);

        int currentAmmo = plugin.getGunItem().getMagazineAmmo(item);
        int maxAmmo = plugin.getGunItem().getMagazineMaxAmmo(item);

        if (currentAmmo >= maxAmmo) {
            player.playSound(player.getLocation(), Sound.BLOCK_LEVER_CLICK, 0.6f, 2.0f);
            MessageUtil.sendActionBar(player, "&c✖ このマガジンは既に満タンです！ &7[&f " + currentAmmo + " &8/ &7" + maxAmmo + " &7]");
            return;
        }

        AmmoType magType = plugin.getGunItem().getAmmoType(item);
        AmmoType requiredBullet = null;
        String bulletName = "";
        if (magType == AmmoType.PISTOL_AMMO || magType == AmmoType.SMG_AMMO) {
            requiredBullet = AmmoType.BULLET_9MM;
            bulletName = "9mm弾";
        } else if (magType == AmmoType.SNIPER_AMMO) {
            requiredBullet = AmmoType.BULLET_50BMG;
            bulletName = ".50 BMG弾";
        }

        if (requiredBullet == null) return;

        int needed = maxAmmo - currentAmmo;
        int available = plugin.getAmmoManager().countInventoryAmmo(player, requiredBullet);

        if (available <= 0) {
            player.playSound(player.getLocation(), Sound.BLOCK_LEVER_CLICK, 0.6f, 0.5f);
            MessageUtil.sendActionBar(player, "&c✖ インベントリに " + bulletName + " &cがありません！");
            return;
        }

        int toLoad = Math.min(needed, available);
        boolean consumed = plugin.getAmmoManager().consumeInventoryAmmo(player, requiredBullet, toLoad);
        if (!consumed) {
            return;
        }

        int newAmmo = currentAmmo + toLoad;

        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
            ItemStack filledMag = item.clone();
            filledMag.setAmount(1);
            plugin.getGunItem().setMagazineAmmo(filledMag, newAmmo);
            AmmoManager.giveOrDrop(player, filledMag);
        } else {
            plugin.getGunItem().setMagazineAmmo(item, newAmmo);
        }

        player.playSound(player.getLocation(), Sound.ITEM_FLINTANDSTEEL_USE, 1.0f, 1.2f);
        player.playSound(player.getLocation(), Sound.BLOCK_IRON_DOOR_CLOSE, 0.5f, 2.0f);
        MessageUtil.sendActionBar(player, "&a✔ マガジンに弾を装填しました &7[&f " + newAmmo + " &8/ &7" + maxAmmo + " &7]");
    }
}
