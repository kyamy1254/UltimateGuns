package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.AmmoType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * マガジン・弾薬のクラフト制限およびマガジン統合クラフトを処理するリスナー
 */
public class CraftingListener implements Listener {

    private final UltimateGuns plugin;

    public CraftingListener(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        CraftingInventory inv = event.getInventory();
        ItemStack[] matrix = inv.getMatrix();

        List<Integer> magSlots = new ArrayList<>();
        boolean hasAmmoOrMag = false;

        for (int i = 0; i < matrix.length; i++) {
            ItemStack item = matrix[i];
            if (item != null && item.getType() != Material.AIR) {
                if (plugin.getGunItem().isAmmo(item)) {
                    hasAmmoOrMag = true;
                    if (plugin.getGunItem().isMagazine(item)) {
                        magSlots.add(i);
                    }
                }
            }
        }

        if (!hasAmmoOrMag) {
            return;
        }

        // マガジンがちょうど2つだけ置かれ、その他のアイテムが無い場合 -> マガジン統合クラフトの判定
        int nonAirCount = 0;
        for (ItemStack item : matrix) {
            if (item != null && item.getType() != Material.AIR) {
                nonAirCount++;
            }
        }

        if (nonAirCount == 2 && magSlots.size() == 2) {
            ItemStack mag1 = matrix[magSlots.get(0)];
            ItemStack mag2 = matrix[magSlots.get(1)];

            AmmoType type1 = plugin.getGunItem().getAmmoType(mag1);
            AmmoType type2 = plugin.getGunItem().getAmmoType(mag2);

            if (type1 != null && type1 == type2 && mag1.getAmount() == 1 && mag2.getAmount() == 1) {
                int ammo1 = plugin.getGunItem().getMagazineAmmo(mag1);
                int ammo2 = plugin.getGunItem().getMagazineAmmo(mag2);
                int max = plugin.getGunItem().getMagazineMaxAmmo(mag1);

                // 2つのマガジンの残弾を合計し、上限を超えない範囲でまとめたマガジンを結果に設定
                int combinedAmmo = Math.min(ammo1 + ammo2, max);

                ItemStack resultMag = plugin.getGunItem().createAmmo(type1, 1);
                plugin.getGunItem().setMagazineAmmo(resultMag, combinedAmmo);

                inv.setResult(resultMag);
                return;
            }
        }

        // 上記のマガジン統合クラフト以外のバニラレシピ（染料としてのクラフト等）にマガジン/弾薬が含まれている場合は無効化
        inv.setResult(new ItemStack(Material.AIR));
    }

    @EventHandler
    public void onCraftItem(CraftItemEvent event) {
        CraftingInventory inv = event.getInventory();
        ItemStack[] matrix = inv.getMatrix();

        List<Integer> magSlots = new ArrayList<>();
        boolean hasAmmoOrMag = false;
        int nonAirCount = 0;

        for (int i = 0; i < matrix.length; i++) {
            ItemStack item = matrix[i];
            if (item != null && item.getType() != Material.AIR) {
                nonAirCount++;
                if (plugin.getGunItem().isAmmo(item)) {
                    hasAmmoOrMag = true;
                    if (plugin.getGunItem().isMagazine(item)) {
                        magSlots.add(i);
                    }
                }
            }
        }

        if (!hasAmmoOrMag) {
            return;
        }

        // 統合クラフトかどうかの検証
        if (nonAirCount == 2 && magSlots.size() == 2) {
            ItemStack mag1 = matrix[magSlots.get(0)];
            ItemStack mag2 = matrix[magSlots.get(1)];

            AmmoType type1 = plugin.getGunItem().getAmmoType(mag1);
            AmmoType type2 = plugin.getGunItem().getAmmoType(mag2);

            if (type1 != null && type1 == type2 && mag1.getAmount() == 1 && mag2.getAmount() == 1) {
                // 片方（2つ目のマガジン）を空のマガジンとしてクラフティンググリッドに残す処理
                // バニラのクラフト消費後にグリッドへ配置するため、1tick後に実行
                int slot2 = magSlots.get(1);

                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (event.getWhoClicked() instanceof Player player) {
                        CraftingInventory currentInv = player.getOpenInventory().getTopInventory() instanceof CraftingInventory ci ? ci : null;
                        if (currentInv != null) {
                            ItemStack emptyMag = plugin.getGunItem().createAmmo(type1, 1);
                            plugin.getGunItem().setMagazineAmmo(emptyMag, 0);

                            // 2つ目のマガジンがあったスロット番号に対応するアイテムを配置 (Matrix番号 + 1)
                            currentInv.setItem(slot2 + 1, emptyMag);
                        } else {
                            ItemStack emptyMag = plugin.getGunItem().createAmmo(type1, 1);
                            plugin.getGunItem().setMagazineAmmo(emptyMag, 0);
                            player.getInventory().addItem(emptyMag);
                        }
                    }
                });
                return;
            }
        }

        // それ以外のクラフトに弾薬/マガジンが使われようとした場合はキャンセル
        event.setCancelled(true);
    }
}
