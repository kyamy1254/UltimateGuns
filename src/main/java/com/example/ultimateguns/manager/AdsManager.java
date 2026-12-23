package com.example.ultimateguns.manager;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.gun.GunType;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * スニークによるADS（覗き込み）状態とズーム用Transient AttributeModifierを管理するクラス
 * ポーションエフェクトを使わず非永続の属性モディファイアを用いることで、
 * クラッシュ残留や他ポーションとの競合を完全に防止する
 */
public class AdsManager implements Listener {

    /** ADSズーム用Transient AttributeModifierの固有キー */
    private final NamespacedKey adsZoomKey;
    private final UltimateGuns plugin;
    /** 現在ADS状態にあるプレイヤーUUIDセット */
    private final Set<UUID> aimingPlayers = ConcurrentHashMap.newKeySet();

    public AdsManager(UltimateGuns plugin) {
        this.plugin = plugin;
        this.adsZoomKey = new NamespacedKey(plugin, "ads_zoom");
    }

    /**
     * ズームレベル (0〜5) から MOVEMENT_SPEED の MULTIPLY_SCALAR_1 倍率を算出する
     * @param zoomLevel ズームレベル (0=なし, 1〜5=段階的ズーム)
     * @return 属性モディファイア値 (0.0 または -0.15 〜 -0.75)
     */
    public static double calculateZoomModifierAmount(int zoomLevel) {
        if (zoomLevel <= 0) {
            return 0.0;
        }
        return -Math.min(0.75, zoomLevel * 0.15);
    }

    /**
     * プレイヤーが現在ADS中かどうかを返す
     */
    public boolean isAiming(Player player) {
        return player != null && aimingPlayers.contains(player.getUniqueId());
    }

    /**
     * プレイヤーのADS状態とズームモディファイアを最新化する
     * @param player 対象プレイヤー
     * @param sneaking スニーク中か
     * @param handItem メインハンド予定（または現在）のアイテム
     */
    public void updateAdsState(Player player, boolean sneaking, ItemStack handItem) {
        if (player == null || !player.isOnline() || player.isDead()) {
            return;
        }
        if (!sneaking || !plugin.getGunItem().isGun(handItem)) {
            exitAds(player);
            return;
        }

        GunType gunType = plugin.getGunItem().getGunType(handItem);
        if (gunType == null || plugin.getReloadManager().isReloading(player.getUniqueId(), gunType)) {
            exitAds(player);
            return;
        }

        GunData data = plugin.getGunManager().getGunData(gunType);
        if (data == null) {
            exitAds(player);
            return;
        }

        aimingPlayers.add(player.getUniqueId());
        applyZoomModifier(player, data.getAdsZoomLevel());
    }

    /**
     * プレイヤーのADS状態を解除し、ズーム用属性モディファイアを削除する
     */
    public void exitAds(Player player) {
        if (player == null) return;
        aimingPlayers.remove(player.getUniqueId());
        removeZoomModifier(player);
    }

    /**
     * プラグイン停止・リロード時に全プレイヤーのADSモディファイアを安全にクリーンアップする
     */
    public void cleanupAll() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            removeZoomModifier(player);
        }
        aimingPlayers.clear();
    }

    private void applyZoomModifier(Player player, int zoomLevel) {
        AttributeInstance attr = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (attr == null) return;

        // 重複追加による例外を防ぐため既存のADSモディファイアを先に除去
        attr.removeModifier(adsZoomKey);

        double amount = calculateZoomModifierAmount(zoomLevel);
        if (amount < 0.0) {
            AttributeModifier modifier = new AttributeModifier(
                    adsZoomKey,
                    amount,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1
            );
            attr.addTransientModifier(modifier);
        }
    }

    private void removeZoomModifier(Player player) {
        AttributeInstance attr = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (attr != null) {
            attr.removeModifier(adsZoomKey);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onToggleSneak(PlayerToggleSneakEvent event) {
        Player player = event.getPlayer();
        updateAdsState(player, event.isSneaking(), player.getInventory().getItemInMainHand());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemHeld(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        ItemStack nextItem = player.getInventory().getItem(event.getNewSlot());
        updateAdsState(player, player.isSneaking(), nextItem);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDrop(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        if (aimingPlayers.contains(player.getUniqueId())) {
            // ドロップ直後のメインハンド再確認（1tick後）
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    updateAdsState(player, player.isSneaking(), player.getInventory().getItemInMainHand());
                }
            });
        }
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        updateAdsState(player, player.isSneaking(), player.getInventory().getItemInMainHand());
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        exitAds(event.getEntity());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        exitAds(event.getPlayer());
    }
}
