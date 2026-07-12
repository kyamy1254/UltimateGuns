package com.example.ultimateguns.manager;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.util.MessageUtil;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.inventory.meta.ItemMeta;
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
            MessageUtil.send(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"), "&c既にリロード中です！");
            return;
        }

        com.example.ultimateguns.gun.GunData data = plugin.getGunManager().getGunData(gunType);
        if (data == null) return;

        int currentAmmo = plugin.getGunItem().getAmmoCount(handItem);
        if (currentAmmo >= data.getMagazineSize()) {
            MessageUtil.send(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"), "&e弾薬は満タンです！");
            return;
        }

        int inventoryAmmo = plugin.getAmmoManager().countInventoryAmmo(player, data.getAmmoType());
        if (inventoryAmmo <= 0) {
            MessageUtil.send(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"), "&c弾薬がありません！ &7(" + data.getAmmoType().getConfigKey() + ")");
            return;
        }

        MessageUtil.send(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"), "&eリロード中... &7(" + (data.getReloadTicks() / 20.0) + "秒)");

        try {
            org.bukkit.Sound reloadSound = org.bukkit.Sound.valueOf(data.getSoundReload());
            double volume = plugin.getConfig().getDouble("effects.shoot-volume", 1.0);
            double pitch = plugin.getConfig().getDouble("effects.shoot-pitch", 1.0);
            player.playSound(player.getLocation(), reloadSound, (float) volume, (float) pitch * 0.8f);
        } catch (IllegalArgumentException ignored) {}

        // --- クロスボウの構え方に変更する処理 ---
        Material originalMaterial = handItem.getType();
        ItemMeta originalMeta = handItem.getItemMeta().clone();

        handItem.setType(Material.CROSSBOW);
        if (handItem.getItemMeta() instanceof CrossbowMeta cbMeta) {
            cbMeta.setDisplayName(originalMeta.getDisplayName());
            cbMeta.setLore(originalMeta.getLore());
            // Charged(装填済み)にすることで、両腕を上げるモーションになる
            cbMeta.addChargedProjectile(new ItemStack(Material.ARROW));
            // 元のPersistentDataContainerキーは、ここでは復元用に保持しない（持っている必要がないため）
            handItem.setItemMeta(cbMeta);
        }

        // ホットバーにクールダウンのグレーオーバーレイを表示してリロード感を出す
        player.setCooldown(Material.CROSSBOW, data.getReloadTicks());

        ReloadData reloadData = new ReloadData(player, handItem, originalMaterial, originalMeta, gunType, data);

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
        
        // アイテムの見た目（材質）を元に戻す
        if (data.item != null) {
            data.item.setType(data.originalMaterial);
            data.item.setItemMeta(data.originalMeta);
        }

        if (p == null || !p.isOnline()) return;

        int currentCount = plugin.getGunItem().getAmmoCount(data.item);
        int newAmmo = plugin.getAmmoManager().reloadGun(p, data.gunType, currentCount);
        plugin.getGunItem().setAmmoCount(data.item, newAmmo);

        MessageUtil.send(p, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"),
                "&aリロード完了！ &7弾数: " + newAmmo + "/" + data.gunData.getMagazineSize());

        try {
            String completeSoundName = plugin.getConfig().getString("effects.reload-complete-sound", "ENTITY_EXPERIENCE_ORB_PICKUP");
            org.bukkit.Sound completeSound = org.bukkit.Sound.valueOf(completeSoundName);
            p.playSound(p.getLocation(), completeSound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {}
    }

    public void cancelReload(UUID uuid) {
        ReloadData data = reloadingPlayers.remove(uuid);
        if (data != null) {
            if (data.task != null) data.task.cancel();
            if (data.item != null) {
                data.item.setType(data.originalMaterial);
                data.item.setItemMeta(data.originalMeta);
            }
        }
    }

    public void cancelAll() {
        for (ReloadData data : reloadingPlayers.values()) {
            if (data.task != null) data.task.cancel();
            if (data.item != null) {
                data.item.setType(data.originalMaterial);
                data.item.setItemMeta(data.originalMeta);
            }
        }
        reloadingPlayers.clear();
    }

    private static class ReloadData {
        Player player;
        ItemStack item;
        Material originalMaterial;
        ItemMeta originalMeta;
        GunType gunType;
        com.example.ultimateguns.gun.GunData gunData;
        BukkitTask task;

        ReloadData(Player p, ItemStack item, Material origMat, ItemMeta origMeta, GunType type, com.example.ultimateguns.gun.GunData data) {
            this.player = p;
            this.item = item;
            this.originalMaterial = origMat;
            this.originalMeta = origMeta;
            this.gunType = type;
            this.gunData = data;
        }
    }
}
