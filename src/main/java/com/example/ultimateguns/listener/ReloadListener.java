package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.AmmoType;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.manager.AmmoManager;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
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
 * Fキーによるリロード・弾込め、および退出・死亡・持ち替え・ドロップ時のリロード管理を行うリスナー
 */
public class ReloadListener implements Listener {

    private final UltimateGuns plugin;

    public ReloadListener(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    /**
     * プレイヤー退出時にリロードとクールダウンをクリアする
     */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        plugin.getReloadManager().cancelReload(event.getPlayer().getUniqueId());
        plugin.getCooldownManager().clearCooldown(event.getPlayer().getUniqueId());
    }

    /**
     * プレイヤー死亡時にリロード・クールダウン・遅延サウンドをクリアする
     */
    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        var uuid = event.getEntity().getUniqueId();
        plugin.getReloadManager().cancelReload(uuid);
        plugin.getCooldownManager().clearCooldown(uuid);
        plugin.getGunShootListener().cancelDelayedEffects(uuid);
    }

    /**
     * ホットバースロット切替時にリロード中であれば中断し、遅延サウンドも停止する
     */
    @EventHandler(ignoreCancelled = true)
    public void onItemHeld(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        plugin.getGunShootListener().cancelDelayedEffects(player.getUniqueId());
        if (plugin.getReloadManager().isReloading(player.getUniqueId())) {
            plugin.getReloadManager().cancelReload(player.getUniqueId());
            plugin.getHudManager().sendNotice(player, "&c✖ 持ち替えによりリロードを中断しました");
        }
    }

    /**
     * リロード中の銃をドロップした場合はリロードを中断し、ドロップアイテムのモデル状態も復元する
     */
    @EventHandler(ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        ItemStack dropped = event.getItemDrop().getItemStack();
        if (plugin.getReloadManager().isReloading(player.getUniqueId()) && plugin.getGunItem().isGun(dropped)) {
            plugin.getReloadManager().cancelReload(player.getUniqueId());
            plugin.getGunItem().setReloadingState(dropped, false);
            event.getItemDrop().setItemStack(dropped);
            plugin.getHudManager().sendNotice(player, "&c✖ ドロップによりリロードを中断しました");
        }
    }

    /**
     * Fキー（オフハンド切替）押下時の処理：
     * - メインハンドが銃 → オフハンド切替をキャンセルしてリロード開始
     * - メインハンドがマガジン → オフハンド切替をキャンセルして弾込め実行
     * - リロード中またはオフハンド側が銃 → 誤移動防止のためキャンセル
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHandItems(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        ItemStack offHand = player.getInventory().getItemInOffHand();

        if (plugin.getGunItem().isGun(mainHand)) {
            event.setCancelled(true);
            if (!player.hasPermission("ultimateguns.use")) {
                plugin.getHudManager().sendNotice(player, "&c✖ 銃を使用する権限がありません。");
                return;
            }
            GunType gunType = plugin.getGunItem().getGunType(mainHand);
            if (gunType != null) {
                plugin.getReloadManager().startReload(player, gunType, mainHand);
            }
            return;
        }

        if (plugin.getGunItem().isMagazine(mainHand)) {
            event.setCancelled(true);
            refillMagazine(player, mainHand);
            return;
        }

        if (plugin.getReloadManager().isReloading(player.getUniqueId()) || plugin.getGunItem().isGun(offHand)) {
            event.setCancelled(true);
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
            plugin.getHudManager().sendNotice(player, "&c⚠ リロード中は銃を移動できません", 800L);
        }
    }

    /**
     * 手元のマガジンを Shift+右クリック で弾込めする処理（Fキーと併用可能）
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
        if (!plugin.getGunItem().isMagazine(item)) return;

        event.setCancelled(true);
        refillMagazine(player, item);
    }

    /**
     * マガジンへの弾丸一括装填処理（Fキー・Shift+右クリック共通）
     */
    private void refillMagazine(Player player, ItemStack item) {
        int currentAmmo = plugin.getGunItem().getMagazineAmmo(item);
        int maxAmmo = plugin.getGunItem().getMagazineMaxAmmo(item);

        if (currentAmmo >= maxAmmo) {
            player.playSound(player.getLocation(), Sound.BLOCK_LEVER_CLICK, 0.6f, 2.0f);
            plugin.getHudManager().sendNotice(player, "&c✖ このマガジンは既に満タンです！ &7[&f " + currentAmmo + " &8/ &7" + maxAmmo + " &7]");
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
            plugin.getHudManager().sendNotice(player, "&c✖ インベントリに " + bulletName + " &cがありません！");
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
        plugin.getHudManager().sendNotice(player, "&a✔ マガジンに弾を装填しました &7[&f " + newAmmo + " &8/ &7" + maxAmmo + " &7]");
    }
}
