package com.example.ultimateguns.manager;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.AmmoType;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.gun.GunType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * プレイヤーの弾薬をインベントリから消費・管理するクラス
 */
public class AmmoManager {

    private final UltimateGuns plugin;

    public AmmoManager(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    /**
     * プレイヤーが指定した銃で発砲するのに十分な弾薬を持っているか確認する
     * @param player プレイヤー
     * @param gunData 銃データ
     * @param ammoCount 銃内の現在弾数
     * @return 弾薬があればtrue
     */
    public boolean hasEnoughAmmo(Player player, GunData gunData, int ammoCount) {
        // 銃内に弾が残っている場合はOK
        return ammoCount > 0;
    }

    /**
     * インベントリから指定した弾薬種のアイテムを検索・消費する
     * @param player プレイヤー
     * @param ammoType 弾薬種
     * @param amount 消費量
     * @return 消費に成功したならtrue
     */
    public boolean consumeInventoryAmmo(Player player, AmmoType ammoType, int amount) {
        int remaining = amount;
        ItemStack[] contents = player.getInventory().getContents();

        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (item == null) continue;
            if (!plugin.getGunItem().isAmmo(item)) continue;
            if (!ammoType.equals(plugin.getGunItem().getAmmoType(item))) continue;

            if (item.getAmount() >= remaining) {
                item.setAmount(item.getAmount() - remaining);
                remaining = 0;
            } else {
                remaining -= item.getAmount();
                item.setAmount(0);
            }
        }

        return remaining == 0;
    }

    /**
     * プレイヤーのインベントリにある指定弾薬の総数を返す
     * @param player プレイヤー
     * @param ammoType 弾薬種
     * @return 弾薬の総数
     */
    public int countInventoryAmmo(Player player, AmmoType ammoType) {
        int count = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item == null) continue;
            if (!plugin.getGunItem().isAmmo(item)) continue;
            if (!ammoType.equals(plugin.getGunItem().getAmmoType(item))) continue;
            if (plugin.getGunItem().isMagazine(item)) {
                if (plugin.getGunItem().getMagazineAmmo(item) > 0) {
                    count += item.getAmount();
                }
            } else {
                count += item.getAmount();
            }
        }
        return count;
    }

    /**
     * インベントリ内から残弾数1以上の最適なマガジンアイテムを検索して返す
     * @param player プレイヤー
     * @param ammoType 弾薬種
     * @return 残弾が最も多いマガジンアイテム、なければnull
     */
    public ItemStack findBestMagazine(Player player, AmmoType ammoType) {
        ItemStack bestItem = null;
        int maxAmmo = -1;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item == null) continue;
            if (!plugin.getGunItem().isAmmo(item)) continue;
            if (!ammoType.equals(plugin.getGunItem().getAmmoType(item))) continue;
            if (!plugin.getGunItem().isMagazine(item)) continue;

            int ammo = plugin.getGunItem().getMagazineAmmo(item);
            if (ammo > 0 && ammo > maxAmmo) {
                maxAmmo = ammo;
                bestItem = item;
            }
        }
        return bestItem;
    }

    /**
     * インベントリ内の特定のアイテムスタックを1個消費する
     */
    public void consumeOneItem(Player player, ItemStack targetItem) {
        if (targetItem == null) return;
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (item != null && item.equals(targetItem)) {
                if (item.getAmount() > 1) {
                    item.setAmount(item.getAmount() - 1);
                } else {
                    player.getInventory().setItem(i, null);
                }
                break;
            }
        }
    }

    /**
     * リロードに必要な弾薬数を計算して消費する
     * @param player プレイヤー
     * @param gunType 銃種
     * @param currentAmmo 現在の弾数
     * @return リロード後の弾数（消費した分だけ補充）
     */
    public int reloadGun(Player player, GunType gunType, int currentAmmo) {
        GunData data = plugin.getGunManager().getGunData(gunType);
        if (data == null) return currentAmmo;

        int needed = data.getMagazineSize() - currentAmmo;
        if (needed <= 0) return currentAmmo;

        AmmoType ammoType = data.getAmmoType();
        int available = countInventoryAmmo(player, ammoType);
        int toConsume = Math.min(needed, available);

        if (toConsume <= 0) return currentAmmo;

        consumeInventoryAmmo(player, ammoType, toConsume);
        return currentAmmo + toConsume;
    }

    /**
     * アイテムをプレイヤーのインベントリに付与し、入りきらない分は足元にドロップする
     * @param player 対象プレイヤー
     * @param item 付与するアイテム
     */
    public static void giveOrDrop(Player player, ItemStack item) {
        if (player == null || item == null || item.getType().isAir() || item.getAmount() <= 0) {
            return;
        }
        java.util.Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
        if (!leftover.isEmpty()) {
            for (ItemStack drop : leftover.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
        }
    }
}
