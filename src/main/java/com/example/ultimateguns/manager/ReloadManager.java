package com.example.ultimateguns.manager;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.util.MessageUtil;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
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
    private final Map<UUID, Map<GunType, ReloadData>> reloadingPlayers = new HashMap<>();

    public ReloadManager(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    public boolean isReloading(UUID uuid) {
        Map<GunType, ReloadData> map = reloadingPlayers.get(uuid);
        return map != null && !map.isEmpty();
    }

    public boolean isReloading(UUID uuid, GunType gunType) {
        Map<GunType, ReloadData> map = reloadingPlayers.get(uuid);
        return map != null && map.containsKey(gunType);
    }

    public boolean isReloadingItem(ItemStack item) {
        if (item == null) return false;
        GunType type = plugin.getGunItem().getGunType(item);
        if (type == null) return false;
        for (Map<GunType, ReloadData> map : reloadingPlayers.values()) {
            ReloadData data = map.get(type);
            if (data != null && data.item.equals(item)) return true;
        }
        return false;
    }

    public void startReload(Player player, GunType gunType, ItemStack handItem) {
        UUID uuid = player.getUniqueId();

        if (isReloading(uuid, gunType)) {
            MessageUtil.sendActionBar(player, "&c⚠ 既にリロード中です！");
            return;
        }

        com.example.ultimateguns.gun.GunData data = plugin.getGunManager().getGunData(gunType);
        if (data == null) return;

        int currentAmmo = plugin.getGunItem().getAmmoCount(handItem);
        if (currentAmmo >= data.getMagazineSize()) {
            MessageUtil.sendActionBar(player, "&a✔ 弾薬は満タンです！");
            return;
        }

        int inventoryAmmo = plugin.getAmmoManager().countInventoryAmmo(player, data.getAmmoType());
        if (inventoryAmmo <= 0) {
            MessageUtil.sendActionBar(player, "&c✖ 弾薬がありません！ &7[" + data.getAmmoType().getConfigKey() + "]");
            return;
        }

        MessageUtil.sendActionBar(player, "&e⚡ リロード中... &7[" + String.format("%.1f", data.getReloadTicks() / 20.0) + "秒]");

        try {
            org.bukkit.Sound reloadSound = org.bukkit.Sound.valueOf(data.getSoundReload());
            double volume = plugin.getConfig().getDouble("effects.shoot-volume", 1.0);
            double pitch = plugin.getConfig().getDouble("effects.shoot-pitch", 1.0);
            player.playSound(player.getLocation(), reloadSound, (float) volume, (float) pitch * 0.8f);
        } catch (IllegalArgumentException ignored) {}

        // ホットバーにクールダウンのグレーオーバーレイを表示してリロード感を出す
        player.setCooldown(handItem.getType(), data.getReloadTicks());

        // リロード中のアイテム名表示および CustomModelData テクスチャを適用
        plugin.getGunItem().setReloadingState(handItem, true);

        ReloadData reloadData = new ReloadData(player, handItem, gunType, data);

        if (data.isIncrementalReload()) {
            // ショットガン等：1発ずつのインクリメンタルリロードタイマー
            int intervalTicks = Math.max(4, data.getReloadTicks() / Math.max(1, data.getMagazineSize()));
            BukkitTask task = new BukkitRunnable() {
                @Override
                public void run() {
                    if (!player.isOnline()) {
                        cancel();
                        cancelReload(uuid, gunType);
                        return;
                    }
                    int currentCount = plugin.getGunItem().getAmmoCount(handItem);
                    if (currentCount >= data.getMagazineSize()) {
                        cancel();
                        completeIncrementalReload(uuid, gunType);
                        return;
                    }
                    int invAmmo = plugin.getAmmoManager().countInventoryAmmo(player, data.getAmmoType());
                    if (invAmmo <= 0) {
                        cancel();
                        completeIncrementalReload(uuid, gunType);
                        return;
                    }

                    // 1発消費して1発装填
                    plugin.getAmmoManager().consumeInventoryAmmo(player, data.getAmmoType(), 1);
                    int newCount = currentCount + 1;
                    plugin.getGunItem().setAmmoCount(handItem, newCount);

                    // 装填時のカチッ音
                    player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_LEVER_CLICK, 1.0f, 1.5f);
                    MessageUtil.sendActionBar(player, "&e⚡ 装填中... &7[&f " + newCount + " &8/ &7" + data.getMagazineSize() + " &7]");

                    if (newCount >= data.getMagazineSize()) {
                        cancel();
                        completeIncrementalReload(uuid, gunType);
                    }
                }
            }.runTaskTimer(plugin, intervalTicks, intervalTicks);

            reloadData.task = task;
            reloadingPlayers.computeIfAbsent(uuid, k -> new HashMap<>()).put(gunType, reloadData);
        } else {
            // 通常銃：一括リロード
            BukkitTask task = new BukkitRunnable() {
                @Override
                public void run() {
                    completeReload(uuid, gunType);
                }
            }.runTaskLater(plugin, data.getReloadTicks());

            reloadData.task = task;
            reloadingPlayers.computeIfAbsent(uuid, k -> new HashMap<>()).put(gunType, reloadData);
        }
    }

    private void completeIncrementalReload(UUID uuid, GunType gunType) {
        Map<GunType, ReloadData> map = reloadingPlayers.get(uuid);
        if (map == null) return;
        ReloadData data = map.remove(gunType);
        if (map.isEmpty()) reloadingPlayers.remove(uuid);
        if (data == null) return;

        Player p = plugin.getServer().getPlayer(uuid);
        if (p == null || !p.isOnline()) return;

        int newCount = plugin.getGunItem().getAmmoCount(data.item);
        plugin.getGunItem().setReloadingState(data.item, false);

        MessageUtil.sendActionBar(p, "&a✔ リロード完了！ &7[&f " + newCount + " &8/ &7" + data.gunData.getMagazineSize() + " &7]");

        try {
            String completeSoundName = plugin.getConfig().getString("effects.reload-complete-sound", "ENTITY_EXPERIENCE_ORB_PICKUP");
            org.bukkit.Sound completeSound = org.bukkit.Sound.valueOf(completeSoundName);
            p.playSound(p.getLocation(), completeSound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {}
    }

    private void completeReload(UUID uuid, GunType gunType) {
        Map<GunType, ReloadData> map = reloadingPlayers.get(uuid);
        if (map == null) return;
        ReloadData data = map.remove(gunType);
        if (map.isEmpty()) reloadingPlayers.remove(uuid);
        if (data == null) return;

        Player p = plugin.getServer().getPlayer(uuid);
        if (p == null || !p.isOnline()) return;

        int currentCount = plugin.getGunItem().getAmmoCount(data.item);
        int newAmmo = plugin.getAmmoManager().reloadGun(p, data.gunType, currentCount);
        plugin.getGunItem().setAmmoCount(data.item, newAmmo);

        MessageUtil.sendActionBar(p, "&a✔ リロード完了！ &7[&f " + newAmmo + " &8/ &7" + data.gunData.getMagazineSize() + " &7]");

        try {
            String completeSoundName = plugin.getConfig().getString("effects.reload-complete-sound", "ENTITY_EXPERIENCE_ORB_PICKUP");
            org.bukkit.Sound completeSound = org.bukkit.Sound.valueOf(completeSoundName);
            p.playSound(p.getLocation(), completeSound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {}
    }

    public void cancelReload(UUID uuid, GunType gunType) {
        Map<GunType, ReloadData> map = reloadingPlayers.get(uuid);
        if (map == null) return;
        ReloadData data = map.remove(gunType);
        if (map.isEmpty()) reloadingPlayers.remove(uuid);
        if (data != null && data.task != null) {
            data.task.cancel();
            // アイテム名とテクスチャを元の状態（通常/玉切れ）に復元
            plugin.getGunItem().setReloadingState(data.item, false);
        }
    }

    public void cancelReload(UUID uuid) {
        Map<GunType, ReloadData> map = reloadingPlayers.remove(uuid);
        if (map != null) {
            for (ReloadData data : map.values()) {
                if (data.task != null) data.task.cancel();
                plugin.getGunItem().setReloadingState(data.item, false);
            }
        }
    }

    public void cancelAll() {
        for (Map<GunType, ReloadData> map : reloadingPlayers.values()) {
            for (ReloadData data : map.values()) {
                if (data.task != null) data.task.cancel();
                plugin.getGunItem().setReloadingState(data.item, false);
            }
        }
        reloadingPlayers.clear();
    }

    private static class ReloadData {
        Player player;
        ItemStack item;
        GunType gunType;
        com.example.ultimateguns.gun.GunData gunData;
        BukkitTask task;

        ReloadData(Player p, ItemStack item, GunType type, com.example.ultimateguns.gun.GunData data) {
            this.player = p;
            this.item = item;
            this.gunType = type;
            this.gunData = data;
        }
    }
}
