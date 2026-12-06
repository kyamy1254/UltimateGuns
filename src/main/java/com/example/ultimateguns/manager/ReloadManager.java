package com.example.ultimateguns.manager;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.util.MessageUtil;
import com.example.ultimateguns.util.ParticleUtil;
import org.bukkit.Material;
import org.bukkit.Sound;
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

        if (data.isIncrementalReload()) {
            int inventoryAmmo = plugin.getAmmoManager().countInventoryAmmo(player, data.getAmmoType());
            if (inventoryAmmo <= 0) {
                MessageUtil.sendActionBar(player, "&c✖ 弾薬がありません！ &7[" + data.getAmmoType().getConfigKey() + "]");
                return;
            }
        } else {
            ItemStack bestMag = plugin.getAmmoManager().findBestMagazine(player, data.getAmmoType());
            if (bestMag == null) {
                MessageUtil.sendActionBar(player, "&c✖ 装填可能なマガジンがありません！ &7[" + data.getAmmoType().getConfigKey() + "]");
                return;
            }
        }

        MessageUtil.sendActionBar(player, "&e⚡ リロード中... &7[" + String.format("%.1f", data.getReloadTicks() / 20.0) + "秒]");

        Sound reloadSound = ParticleUtil.resolveSound(data.getSoundReload());
        if (reloadSound != null) {
            double volume = plugin.getConfig().getDouble("effects.shoot-volume", 1.0);
            double pitch = plugin.getConfig().getDouble("effects.shoot-pitch", 1.0);
            player.playSound(player.getLocation(), reloadSound, (float) volume, (float) pitch * 0.8f);
        }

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
            // 通常銃：マガジン着脱＆スライド／チャージングハンドル操作の多段階サウンド演出
            int totalTicks = Math.max(10, data.getReloadTicks());
            int stepRemove = 1;
            int stepInsert = Math.max(4, (int) (totalTicks * 0.40));
            int stepCockPull = Math.max(7, (int) (totalTicks * 0.75));
            int stepCockRelease = Math.max(9, (int) (totalTicks * 0.88));

            BukkitTask task = new BukkitRunnable() {
                int elapsed = 0;

                @Override
                public void run() {
                    if (!player.isOnline()) {
                        cancel();
                        cancelReload(uuid, gunType);
                        return;
                    }

                    elapsed++;

                    if (elapsed == stepRemove) {
                        // 1. マガジンを抜く音（マガジンキャッチと抜き出し）
                        player.playSound(player.getLocation(), org.bukkit.Sound.ITEM_ARMOR_EQUIP_IRON, 1.0f, 1.2f);
                        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_PISTON_EXTEND, 0.8f, 1.8f);
                    } else if (elapsed == stepInsert) {
                        // 2. マガジンを挿す／ロックする音
                        player.playSound(player.getLocation(), org.bukkit.Sound.ITEM_FLINTANDSTEEL_USE, 1.0f, 1.0f);
                        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_PISTON_CONTRACT, 0.9f, 1.5f);
                        player.playSound(player.getLocation(), org.bukkit.Sound.ITEM_ARMOR_EQUIP_CHAIN, 0.8f, 1.4f);
                    } else if (elapsed == stepCockPull) {
                        // 3. スライド／チャージングハンドルを引く音
                        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_IRON_TRAPDOOR_OPEN, 0.9f, 1.8f);
                        player.playSound(player.getLocation(), org.bukkit.Sound.ITEM_ARMOR_EQUIP_NETHERITE, 0.7f, 1.5f);
                    } else if (elapsed == stepCockRelease) {
                        // 4. スライド／チャージングハンドルが戻って弾をチャンバーに送り込む音（ジャキン！）
                        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_ANVIL_LAND, 0.4f, 2.0f);
                        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.8f, 2.0f);
                    }

                    if (elapsed >= totalTicks) {
                        cancel();
                        completeReload(uuid, gunType);
                    }
                }
            }.runTaskTimer(plugin, 1, 1);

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

        String completeSoundName = plugin.getConfig().getString("effects.reload-complete-sound", "ENTITY_EXPERIENCE_ORB_PICKUP");
        Sound completeSound = ParticleUtil.resolveSound(completeSoundName);
        if (completeSound != null) {
            p.playSound(p.getLocation(), completeSound, 1.0f, 1.0f);
        }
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

        ItemStack bestMag = plugin.getAmmoManager().findBestMagazine(p, data.gunData.getAmmoType());
        if (bestMag != null) {
            int magAmmo = plugin.getGunItem().getMagazineAmmo(bestMag);
            plugin.getAmmoManager().consumeOneItem(p, bestMag);

            // 新しいマガジンを銃に装填
            plugin.getGunItem().setAmmoCount(data.item, magAmmo);

            // 旧マガジンの返却処理（インベントリ満杯時は足元にドロップ）
            ItemStack returnMag = plugin.getGunItem().createAmmo(data.gunData.getAmmoType(), 1);
            if (currentCount > 0) {
                // タクティカルリロード（残弾を記録したマガジンを返却）
                plugin.getGunItem().setMagazineAmmo(returnMag, currentCount);
            } else {
                // エマージェンシーリロード（空のマガジンを返却）
                plugin.getGunItem().setMagazineAmmo(returnMag, 0);
            }
            AmmoManager.giveOrDrop(p, returnMag);

            MessageUtil.sendActionBar(p, "&a✔ リロード完了！ &7[&f " + magAmmo + " &8/ &7" + data.gunData.getMagazineSize() + " &7]");
        } else {
            // マガジンがない場合はフォールバック
            int newAmmo = plugin.getAmmoManager().reloadGun(p, data.gunType, currentCount);
            plugin.getGunItem().setAmmoCount(data.item, newAmmo);
            MessageUtil.sendActionBar(p, "&a✔ リロード完了！ &7[&f " + newAmmo + " &8/ &7" + data.gunData.getMagazineSize() + " &7]");
        }

        String completeSoundName = plugin.getConfig().getString("effects.reload-complete-sound", "ENTITY_EXPERIENCE_ORB_PICKUP");
        Sound completeSound = ParticleUtil.resolveSound(completeSoundName);
        if (completeSound != null) {
            p.playSound(p.getLocation(), completeSound, 1.0f, 1.0f);
        }
    }

    public void cancelReload(UUID uuid, GunType gunType) {
        Map<GunType, ReloadData> map = reloadingPlayers.get(uuid);
        if (map == null) return;
        ReloadData data = map.remove(gunType);
        if (map.isEmpty()) reloadingPlayers.remove(uuid);
        if (data != null && data.task != null) {
            data.task.cancel();
            // アイテム名とテクスチャを元の状態（通常/玉切れ）に復元し、ホットバーのクールダウン表示も解除
            plugin.getGunItem().setReloadingState(data.item, false);
            if (data.player != null && data.player.isOnline()) {
                data.player.setCooldown(Material.CROSSBOW, 0);
            }
        }
    }

    public void cancelReload(UUID uuid) {
        Map<GunType, ReloadData> map = reloadingPlayers.remove(uuid);
        if (map != null) {
            for (ReloadData data : map.values()) {
                if (data.task != null) data.task.cancel();
                plugin.getGunItem().setReloadingState(data.item, false);
                if (data.player != null && data.player.isOnline()) {
                    data.player.setCooldown(Material.CROSSBOW, 0);
                }
            }
        }
    }

    public void cancelAll() {
        for (Map<GunType, ReloadData> map : reloadingPlayers.values()) {
            for (ReloadData data : map.values()) {
                if (data.task != null) data.task.cancel();
                plugin.getGunItem().setReloadingState(data.item, false);
                if (data.player != null && data.player.isOnline()) {
                    data.player.setCooldown(Material.CROSSBOW, 0);
                }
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
