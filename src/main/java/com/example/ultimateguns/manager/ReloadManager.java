package com.example.ultimateguns.manager;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.util.MessageUtil;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * プレイヤーのリロード状態を管理するクラス
 */
public class ReloadManager {

    private final UltimateGuns plugin;
    /** リロード中のプレイヤーUUID -> タスク */
    private final Map<UUID, BukkitTask> reloadingPlayers = new HashMap<>();

    public ReloadManager(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    /**
     * プレイヤーがリロード中かどうかを判定する
     * @param uuid プレイヤーUUID
     * @return リロード中であればtrue
     */
    public boolean isReloading(UUID uuid) {
        return reloadingPlayers.containsKey(uuid);
    }

    /**
     * プレイヤーのリロードを開始する
     * @param player プレイヤー
     * @param gunType 銃種
     * @param handItem 手に持っている銃アイテム（リロード完了時に更新）
     */
    public void startReload(Player player, GunType gunType, org.bukkit.inventory.ItemStack handItem) {
        UUID uuid = player.getUniqueId();

        // 既にリロード中であればキャンセル
        if (isReloading(uuid)) {
            MessageUtil.send(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"),
                    "&c既にリロード中です！");
            return;
        }

        // 弾薬チェック
        com.example.ultimateguns.gun.GunData data = plugin.getGunManager().getGunData(gunType);
        if (data == null) return;

        int currentAmmo = plugin.getGunItem().getAmmoCount(handItem);
        if (currentAmmo >= data.getMagazineSize()) {
            MessageUtil.send(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"),
                    "&e弾薬は満タンです！");
            return;
        }

        int inventoryAmmo = plugin.getAmmoManager().countInventoryAmmo(player, data.getAmmoType());
        if (inventoryAmmo <= 0) {
            MessageUtil.send(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"),
                    "&c弾薬がありません！ &7(" + data.getAmmoType().getConfigKey() + ")");
            return;
        }

        // リロード開始メッセージ
        MessageUtil.send(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"),
                "&eリロード中... &7(" + (data.getReloadTicks() / 20.0) + "秒)");

        // リロードサウンド再生
        try {
            org.bukkit.Sound reloadSound = org.bukkit.Sound.valueOf(data.getSoundReload());
            double volume = plugin.getConfig().getDouble("effects.shoot-volume", 1.0);
            double pitch = plugin.getConfig().getDouble("effects.shoot-pitch", 1.0);
            player.playSound(player.getLocation(), reloadSound, (float) volume, (float) pitch * 0.8f);
        } catch (IllegalArgumentException ignored) {
            // サウンドが無効な場合は無視
        }

        // リロードタスクの登録
        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                reloadingPlayers.remove(uuid);

                // プレイヤーがオフラインになっていたらスキップ
                Player p = plugin.getServer().getPlayer(uuid);
                if (p == null || !p.isOnline()) return;

                // 現在手に持っているアイテムを再取得（ inventory が変わっている可能性）
                org.bukkit.inventory.ItemStack currentItem = p.getInventory().getItemInMainHand();
                if (!plugin.getGunItem().isGun(currentItem)) return;
                if (plugin.getGunItem().getGunType(currentItem) != gunType) return;

                // 弾薬消費してリロード
                int currentCount = plugin.getGunItem().getAmmoCount(currentItem);
                int newAmmo = plugin.getAmmoManager().reloadGun(p, gunType, currentCount);
                plugin.getGunItem().setAmmoCount(currentItem, newAmmo);

                // リロード完了メッセージ＆サウンド
                MessageUtil.send(p, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"),
                        "&aリロード完了！ &7弾数: " + newAmmo + "/" + data.getMagazineSize());

                try {
                    String completeSoundName = plugin.getConfig().getString(
                            "effects.reload-complete-sound", "ENTITY_EXPERIENCE_ORB_PICKUP");
                    org.bukkit.Sound completeSound = org.bukkit.Sound.valueOf(completeSoundName);
                    p.playSound(p.getLocation(), completeSound, 1.0f, 1.0f);
                } catch (IllegalArgumentException ignored) {
                    // サウンドが無効な場合は無視
                }
            }
        }.runTaskLater(plugin, data.getReloadTicks());

        reloadingPlayers.put(uuid, task);
    }

    /**
     * プレイヤーのリロードを強制キャンセルする
     * @param uuid プレイヤーUUID
     */
    public void cancelReload(UUID uuid) {
        BukkitTask task = reloadingPlayers.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    /**
     * 全リロードタスクをキャンセルする (プラグイン無効化時)
     */
    public void cancelAll() {
        reloadingPlayers.values().forEach(BukkitTask::cancel);
        reloadingPlayers.clear();
    }
}
