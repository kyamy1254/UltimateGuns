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
    private final Map<UUID, ReloadData> reloadingPlayers = new HashMap<>();

    public ReloadManager(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    public boolean isReloading(UUID uuid) {
        return reloadingPlayers.containsKey(uuid);
    }

    public void startReload(Player player, GunType gunType, ItemStack handItem) {
        UUID uuid = player.getUniqueId();

        if (isReloading(uuid)) {
            MessageUtil.sendActionBar(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"), "&c既にリロード中です！");
            return;
        }

        com.example.ultimateguns.gun.GunData data = plugin.getGunManager().getGunData(gunType);
        if (data == null) return;

        int currentAmmo = plugin.getGunItem().getAmmoCount(handItem);
        if (currentAmmo >= data.getMagazineSize()) {
            MessageUtil.sendActionBar(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"), "&e弾薬は満タンです！");
            return;
        }

        int inventoryAmmo = plugin.getAmmoManager().countInventoryAmmo(player, data.getAmmoType());
        if (inventoryAmmo <= 0) {
            MessageUtil.sendActionBar(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"), "&c弾薬がありません！ &7(" + data.getAmmoType().getConfigKey() + ")");
            return;
        }

        MessageUtil.sendActionBar(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"), "&eリロード中... &7(" + (data.getReloadTicks() / 20.0) + "秒)");

        try {
            org.bukkit.Sound reloadSound = org.bukkit.Sound.valueOf(data.getSoundReload());
            double volume = plugin.getConfig().getDouble("effects.shoot-volume", 1.0);
            double pitch = plugin.getConfig().getDouble("effects.shoot-pitch", 1.0);
            player.playSound(player.getLocation(), reloadSound, (float) volume, (float) pitch * 0.8f);
        } catch (IllegalArgumentException ignored) {}

        // ホットバーにクールダウンのグレーオーバーレイを表示してリロード感を出す
        player.setCooldown(handItem.getType(), data.getReloadTicks());

        // リロード中の CustomModelData テクスチャを適用
        if (data.getCustomModelDataReload() > 0) {
            plugin.getGunItem().applyCustomModelData(handItem, data.getCustomModelDataReload());
        }

        ReloadData reloadData = new ReloadData(player, handItem, gunType, data);

        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                completeReload(uuid);
            }
        }.runTaskLater(plugin, data.getReloadTicks());

        reloadData.task = task;
        reloadingPlayers.put(uuid, reloadData);
    }

    private void completeReload(UUID uuid) {
        ReloadData data = reloadingPlayers.remove(uuid);
        if (data == null) return;

        Player p = plugin.getServer().getPlayer(uuid);
        if (p == null || !p.isOnline()) return;

        int currentCount = plugin.getGunItem().getAmmoCount(data.item);
        int newAmmo = plugin.getAmmoManager().reloadGun(p, data.gunType, currentCount);
        plugin.getGunItem().setAmmoCount(data.item, newAmmo);

        MessageUtil.sendActionBar(p, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"),
                "&aリロード完了！ &7弾数: " + newAmmo + "/" + data.gunData.getMagazineSize());

        try {
            String completeSoundName = plugin.getConfig().getString("effects.reload-complete-sound", "ENTITY_EXPERIENCE_ORB_PICKUP");
            org.bukkit.Sound completeSound = org.bukkit.Sound.valueOf(completeSoundName);
            p.playSound(p.getLocation(), completeSound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {}
    }

    public void cancelReload(UUID uuid) {
        ReloadData data = reloadingPlayers.remove(uuid);
        if (data != null && data.task != null) {
            data.task.cancel();
            // テクスチャを元の状態（通常/玉切れ）に復元
            plugin.getGunItem().setAmmoCount(data.item, plugin.getGunItem().getAmmoCount(data.item));
        }
    }

    public void cancelAll() {
        for (ReloadData data : reloadingPlayers.values()) {
            if (data.task != null) data.task.cancel();
            plugin.getGunItem().setAmmoCount(data.item, plugin.getGunItem().getAmmoCount(data.item));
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
