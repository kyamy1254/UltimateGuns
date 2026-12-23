package com.example.ultimateguns.manager;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.util.ParticleUtil;
import org.bukkit.NamespacedKey;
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

    /**
     * アクションバーHUD描画用のリロード進捗スナップショット
     */
    public record ReloadProgress(boolean incremental, double progress, double remainingSeconds) {}

    public boolean isReloading(UUID uuid) {
        Map<GunType, ReloadData> map = reloadingPlayers.get(uuid);
        return map != null && !map.isEmpty();
    }

    public boolean isReloading(UUID uuid, GunType gunType) {
        Map<GunType, ReloadData> map = reloadingPlayers.get(uuid);
        return map != null && map.containsKey(gunType);
    }

    /**
     * 指定プレイヤー・銃種のリロード進捗を取得する（リロード中でなければnull）
     */
    public ReloadProgress getReloadProgress(UUID uuid, GunType gunType) {
        Map<GunType, ReloadData> map = reloadingPlayers.get(uuid);
        if (map == null) return null;
        ReloadData data = map.get(gunType);
        if (data == null) return null;

        if (data.gunData.isIncrementalReload()) {
            // 単発銃（M1861エンフィールド・RPG-7等）は経過時間ベースの滑らかな進捗バーを表示する
            if (data.gunData.getMagazineSize() <= 1) {
                long elapsedMs = System.currentTimeMillis() - data.startTimeMs;
                long totalMs = Math.max(50L, (long) data.totalTicks * 50L);
                double ratio = Math.min(1.0, (double) elapsedMs / totalMs);
                double remainingSec = Math.max(0.0, (totalMs - elapsedMs) / 1000.0);
                return new ReloadProgress(false, ratio, remainingSec);
            }
            int current = plugin.getGunItem().getAmmoCount(data.item);
            double ratio = (double) current / Math.max(1, data.gunData.getMagazineSize());
            return new ReloadProgress(true, ratio, 0.0);
        }

        double ratio = Math.min(1.0, (double) data.elapsedTicks / Math.max(1, data.totalTicks));
        double remainingSec = Math.max(0.0, (data.totalTicks - data.elapsedTicks) / 20.0);
        return new ReloadProgress(false, ratio, remainingSec);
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
            plugin.getHudManager().sendNotice(player, "&c⚠ 既にリロード中です！", 800L);
            return;
        }

        GunData data = plugin.getGunManager().getGunData(gunType);
        if (data == null) return;

        int currentAmmo = plugin.getGunItem().getAmmoCount(handItem);
        if (currentAmmo >= data.getMagazineSize()) {
            plugin.getHudManager().sendNotice(player, "&a✔ 弾薬は満タンです！");
            return;
        }

        if (data.isIncrementalReload()) {
            int inventoryAmmo = plugin.getAmmoManager().countInventoryAmmo(player, data.getAmmoType());
            if (inventoryAmmo <= 0) {
                plugin.getHudManager().sendNotice(player, "&c✖ 弾薬がありません！ &7[" + data.getAmmoType().getConfigKey() + "]");
                return;
            }
        } else {
            ItemStack bestMag = plugin.getAmmoManager().findBestMagazine(player, data.getAmmoType());
            if (bestMag == null) {
                plugin.getHudManager().sendNotice(player, "&c✖ 装填可能なマガジンがありません！ &7[" + data.getAmmoType().getConfigKey() + "]");
                return;
            }
        }

        // ADS中なら解除し、進行中の遅延発砲サウンドもキャンセル
        plugin.getAdsManager().exitAds(player);
        plugin.getGunShootListener().cancelDelayedEffects(uuid);
        // 既存の一時通知をクリアして即座にリロード進捗HUDを表示させる
        plugin.getHudManager().clearNotice(uuid);

        Sound reloadSound = ParticleUtil.resolveSound(data.getSoundReload());
        if (reloadSound != null) {
            double volume = plugin.getConfig().getDouble("effects.shoot-volume", 1.0);
            double pitch = plugin.getConfig().getDouble("effects.shoot-pitch", 1.0);
            player.playSound(player.getLocation(), reloadSound, (float) volume, (float) pitch * 0.8f);
        }

        // リロード用 CustomModelData テクスチャを適用（表示名は固定のまま、UseCooldownGroupも保証）
        plugin.getGunItem().setReloadingState(handItem, true);

        // 銃種固有のクールダウングループに対してホットバーのグレーオーバーレイを表示
        player.setCooldown(handItem, data.getReloadTicks());

        int totalTicks = data.isIncrementalReload() ? data.getReloadTicks() : Math.max(10, data.getReloadTicks());
        ReloadData reloadData = new ReloadData(player, handItem, gunType, data, totalTicks);

        if (data.isIncrementalReload()) {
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
                    player.playSound(player.getLocation(), Sound.BLOCK_LEVER_CLICK, 1.0f, 1.5f);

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
            int stepRemove = 1;
            int stepInsert = Math.max(4, (int) (totalTicks * 0.40));
            int stepCockPull = Math.max(7, (int) (totalTicks * 0.75));
            int stepCockRelease = Math.max(9, (int) (totalTicks * 0.88));

            BukkitTask task = new BukkitRunnable() {
                @Override
                public void run() {
                    if (!player.isOnline()) {
                        cancel();
                        cancelReload(uuid, gunType);
                        return;
                    }

                    reloadData.elapsedTicks++;
                    int elapsed = reloadData.elapsedTicks;

                    if (elapsed == stepRemove) {
                        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1.0f, 1.2f);
                        player.playSound(player.getLocation(), Sound.BLOCK_PISTON_EXTEND, 0.8f, 1.8f);
                    } else if (elapsed == stepInsert) {
                        player.playSound(player.getLocation(), Sound.ITEM_FLINTANDSTEEL_USE, 1.0f, 1.0f);
                        player.playSound(player.getLocation(), Sound.BLOCK_PISTON_CONTRACT, 0.9f, 1.5f);
                        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_CHAIN, 0.8f, 1.4f);
                    } else if (elapsed == stepCockPull) {
                        player.playSound(player.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_OPEN, 0.9f, 1.8f);
                        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 0.7f, 1.5f);
                    } else if (elapsed == stepCockRelease) {
                        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.4f, 2.0f);
                        player.playSound(player.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.8f, 2.0f);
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
        clearVisualCooldown(p, gunType);

        plugin.getHudManager().sendNotice(p, "&a✔ リロード完了！ &7[&f " + newCount + " &8/ &7" + data.gunData.getMagazineSize() + " &7]");

        playReloadCompleteSound(p);
        // スニーク継続中ならADSを再適用
        plugin.getAdsManager().updateAdsState(p, p.isSneaking(), p.getInventory().getItemInMainHand());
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
        if (bestMag == null) {
            // リロード途中でマガジンを紛失・捨てた場合は空マガジン誤消費を防ぎ安全に中断
            plugin.getGunItem().setReloadingState(data.item, false);
            clearVisualCooldown(p, gunType);
            plugin.getHudManager().sendNotice(p, "&c✖ 装填可能なマガジンが見つからないためリロードを中断しました");
            plugin.getAdsManager().updateAdsState(p, p.isSneaking(), p.getInventory().getItemInMainHand());
            return;
        }

        int magAmmo = plugin.getGunItem().getMagazineAmmo(bestMag);
        plugin.getAmmoManager().consumeOneItem(p, bestMag);

        // 新しいマガジンを銃に装填
        plugin.getGunItem().setAmmoCount(data.item, magAmmo);
        clearVisualCooldown(p, gunType);

        // 旧マガジンの返却処理（インベントリ満杯時は足元にドロップ）
        ItemStack returnMag = plugin.getGunItem().createAmmo(data.gunData.getAmmoType(), 1);
        plugin.getGunItem().setMagazineAmmo(returnMag, Math.max(0, currentCount));
        AmmoManager.giveOrDrop(p, returnMag);

        plugin.getHudManager().sendNotice(p, "&a✔ リロード完了！ &7[&f " + magAmmo + " &8/ &7" + data.gunData.getMagazineSize() + " &7]");
        playReloadCompleteSound(p);
        // スニーク継続中ならADSを再適用
        plugin.getAdsManager().updateAdsState(p, p.isSneaking(), p.getInventory().getItemInMainHand());
    }

    private void playReloadCompleteSound(Player p) {
        String completeSoundName = plugin.getConfig().getString("effects.reload-complete-sound", "ENTITY_EXPERIENCE_ORB_PICKUP");
        Sound completeSound = ParticleUtil.resolveSound(completeSoundName);
        if (completeSound != null) {
            p.playSound(p.getLocation(), completeSound, 1.0f, 1.0f);
        }
    }

    private void clearVisualCooldown(Player player, GunType gunType) {
        if (player == null || !player.isOnline()) return;
        NamespacedKey groupKey = plugin.getGunItem().getCooldownGroupKey(gunType);
        if (groupKey != null) {
            player.setCooldown(groupKey, 0);
        }
    }

    public void cancelReload(UUID uuid, GunType gunType) {
        Map<GunType, ReloadData> map = reloadingPlayers.get(uuid);
        if (map == null) return;
        ReloadData data = map.remove(gunType);
        if (map.isEmpty()) reloadingPlayers.remove(uuid);
        if (data != null) {
            if (data.task != null) data.task.cancel();
            plugin.getGunItem().setReloadingState(data.item, false);
            clearVisualCooldown(data.player, gunType);
        }
    }

    public void cancelReload(UUID uuid) {
        Map<GunType, ReloadData> map = reloadingPlayers.remove(uuid);
        if (map != null) {
            for (ReloadData data : map.values()) {
                if (data.task != null) data.task.cancel();
                plugin.getGunItem().setReloadingState(data.item, false);
                clearVisualCooldown(data.player, data.gunType);
            }
        }
    }

    public void cancelAll() {
        for (Map<GunType, ReloadData> map : reloadingPlayers.values()) {
            for (ReloadData data : map.values()) {
                if (data.task != null) data.task.cancel();
                plugin.getGunItem().setReloadingState(data.item, false);
                clearVisualCooldown(data.player, data.gunType);
            }
        }
        reloadingPlayers.clear();
    }

    private static class ReloadData {
        final Player player;
        final ItemStack item;
        final GunType gunType;
        final GunData gunData;
        final int totalTicks;
        final long startTimeMs;
        int elapsedTicks;
        BukkitTask task;

        ReloadData(Player p, ItemStack item, GunType type, GunData data, int totalTicks) {
            this.player = p;
            this.item = item;
            this.gunType = type;
            this.gunData = data;
            this.totalTicks = totalTicks;
            this.startTimeMs = System.currentTimeMillis();
        }
    }
}
