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

        // 3. マガジンの弾薬充填クラフト（フルマガジンの作成）判定
        ItemStack fullMagResult = checkMagazineFillingRecipe(matrix);
        if (fullMagResult != null) {
            inv.setResult(fullMagResult);
            return;
        }

        // 上記のマガジン統合・充填クラフト以外のバニラレシピ（染料としてのクラフト等）にマガジン/弾薬が含まれている場合は無効化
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

        // 1. 統合クラフトかどうかの検証
        if (nonAirCount == 2 && magSlots.size() == 2) {
            ItemStack mag1 = matrix[magSlots.get(0)];
            ItemStack mag2 = matrix[magSlots.get(1)];

            AmmoType type1 = plugin.getGunItem().getAmmoType(mag1);
            AmmoType type2 = plugin.getGunItem().getAmmoType(mag2);

            if (type1 != null && type1 == type2 && mag1.getAmount() == 1 && mag2.getAmount() == 1) {
                // 片方（2つ目のマガジン）を空のマガジンとしてクラフティンググリッドに残す処理
                int slot2 = magSlots.get(1);

                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (event.getWhoClicked() instanceof Player player) {
                        CraftingInventory currentInv = player.getOpenInventory().getTopInventory() instanceof CraftingInventory ci ? ci : null;
                        if (currentInv != null) {
                            ItemStack emptyMag = plugin.getGunItem().createAmmo(type1, 1);
                            plugin.getGunItem().setMagazineAmmo(emptyMag, 0);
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

        // 2. マガジン充填クラフト（フルマガジンの作成）かどうかの検証
        if (checkMagazineFillingRecipe(matrix) != null) {
            // 充填クラフトの場合はバニラの通常クラフト（各スロットから1個ずつ消費して完成品を得る）をそのまま許可する
            return;
        }

        // それ以外のクラフトに弾薬/マガジンが使われようとした場合はキャンセル
        event.setCancelled(true);
    }

    /**
     * マガジンに弾薬素材（銅、火薬、鉄）を詰めてフルマガジンを作成するレシピの判定
     */
    private ItemStack checkMagazineFillingRecipe(ItemStack[] matrix) {
        int nonAirCount = 0;
        ItemStack emptyMag = null;
        int copperCount = 0;
        int gunpowderCount = 0;
        int ironCount = 0;

        for (ItemStack item : matrix) {
            if (item != null && item.getType() != Material.AIR) {
                nonAirCount++;
                if (plugin.getGunItem().isMagazine(item)) {
                    if (plugin.getGunItem().getMagazineAmmo(item) == 0 && emptyMag == null) {
                        emptyMag = item;
                    } else {
                        // 複数のマガジンや残弾のあるマガジンは充填レシピ対象外
                        return null;
                    }
                } else if (item.getType() == Material.COPPER_INGOT) {
                    copperCount++;
                } else if (item.getType() == Material.GUNPOWDER) {
                    gunpowderCount++;
                } else if (item.getType() == Material.IRON_INGOT) {
                    ironCount++;
                } else {
                    return null;
                }
            }
        }

        if (emptyMag == null) return null;
        AmmoType magType = plugin.getGunItem().getAmmoType(emptyMag);
        if (magType == null) return null;

        // 1. ピストルマガジン充填: 空マガジン1 + 銅2 + 火薬3 + 鉄1 (計7個)
        if (magType == AmmoType.PISTOL_AMMO && nonAirCount == 7 && copperCount == 2 && gunpowderCount == 3 && ironCount == 1) {
            int max = plugin.getGunItem().getMagazineMaxAmmo(emptyMag);
            ItemStack fullMag = plugin.getGunItem().createAmmo(AmmoType.PISTOL_AMMO, 1);
            plugin.getGunItem().setMagazineAmmo(fullMag, max > 0 ? max : 15);
            return fullMag;
        }

        // 2. SMGマガジン充填: 空マガジン1 + 銅3 + 鉄1 + 火薬4 (計9個)
        if (magType == AmmoType.SMG_AMMO && nonAirCount == 9 && copperCount == 3 && ironCount == 1 && gunpowderCount == 4) {
            int max = plugin.getGunItem().getMagazineMaxAmmo(emptyMag);
            ItemStack fullMag = plugin.getGunItem().createAmmo(AmmoType.SMG_AMMO, 1);
            plugin.getGunItem().setMagazineAmmo(fullMag, max > 0 ? max : 30);
            return fullMag;
        }

        // 3. スナイパーマガジン充填: 空マガジン1 + 銅3 + 火薬3 + 鉄2 (計9個)
        if (magType == AmmoType.SNIPER_AMMO && nonAirCount == 9 && copperCount == 3 && gunpowderCount == 3 && ironCount == 2) {
            int max = plugin.getGunItem().getMagazineMaxAmmo(emptyMag);
            ItemStack fullMag = plugin.getGunItem().createAmmo(AmmoType.SNIPER_AMMO, 1);
            plugin.getGunItem().setMagazineAmmo(fullMag, max > 0 ? max : 5);
            return fullMag;
        }

        return null;
    }
}
