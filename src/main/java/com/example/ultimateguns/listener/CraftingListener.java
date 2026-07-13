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
import java.util.HashMap;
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
            if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
                if (plugin.getGunItem().isAmmo(item)) {
                    hasAmmoOrMag = true;
                    if (plugin.getGunItem().isMagazine(item)) {
                        magSlots.add(i);
                    }
                }
            }
        }

        if (!hasAmmoOrMag) {
            ItemStack currentResult = inv.getResult();
            if (currentResult != null && plugin.getGunItem().isAmmo(currentResult)) {
                inv.setResult(new ItemStack(Material.AIR));
            }
            return;
        }

        // マガジンがちょうど2つだけ置かれ、その他のアイテムが無い場合 -> マガジン統合クラフトの判定
        int nonAirCount = 0;
        for (ItemStack item : matrix) {
            if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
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

                // 片方または両方が空（ammo <= 0）、または両方が満タン（ammo >= max）の場合はクラフト不可
                if (ammo1 <= 0 || ammo2 <= 0 || (ammo1 >= max && ammo2 >= max)) {
                    inv.setResult(new ItemStack(Material.AIR));
                    return;
                }

                // 2つのマガジンの残弾を合計し、上限を超えない範囲でまとめたマガジンを結果に設定
                int combinedAmmo = Math.min(ammo1 + ammo2, max);

                // 残弾が変化しない（片方から弾が一切移動しないなど）場合もキャンセル
                if (combinedAmmo == Math.max(ammo1, ammo2)) {
                    inv.setResult(new ItemStack(Material.AIR));
                    return;
                }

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
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        CraftingInventory inv = event.getInventory();
        ItemStack[] matrix = inv.getMatrix();

        List<Integer> magSlots = new ArrayList<>();
        boolean hasAmmoOrMag = false;
        int nonAirCount = 0;

        for (int i = 0; i < matrix.length; i++) {
            ItemStack item = matrix[i];
            if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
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
                int ammo1 = plugin.getGunItem().getMagazineAmmo(mag1);
                int ammo2 = plugin.getGunItem().getMagazineAmmo(mag2);
                int max = plugin.getGunItem().getMagazineMaxAmmo(mag1);

                if (ammo1 <= 0 || ammo2 <= 0 || (ammo1 >= max && ammo2 >= max)) {
                    event.setCancelled(true);
                    return;
                }

                int combinedAmmo = Math.min(ammo1 + ammo2, max);
                if (combinedAmmo == Math.max(ammo1, ammo2)) {
                    event.setCancelled(true);
                    return;
                }

                // バニラおよびBukkitのオンテイク/クイックムーブの自動消費・ロールバック衝突を確実に停止
                event.setCancelled(true);
                boolean isShiftClick = event.isShiftClick();

                // 1tick後にクリーンな状態で安全に素材消費とアイテム付与を行う
                Bukkit.getScheduler().runTask(plugin, () -> {
                    executeMagazineCombiningCraft(player, isShiftClick);
                });
                return;
            }
        }

        // 2. マガジン充填クラフト（フルマガジンの作成）かどうかの検証
        if (checkMagazineFillingRecipe(matrix) != null) {
            // バニラおよびBukkitのオンテイク/クイックムーブの自動消費・ロールバック衝突を確実に停止
            event.setCancelled(true);
            boolean isShiftClick = event.isShiftClick();

            // 1tick後にクリーンな状態で安全に素材消費とアイテム付与を行う
            Bukkit.getScheduler().runTask(plugin, () -> {
                executeMagazineFillingCraft(player, isShiftClick);
            });
            return;
        }

        // それ以外のクラフトに弾薬/マガジンが使われようとした場合はキャンセル
        event.setCancelled(true);
    }

    private void executeMagazineCombiningCraft(Player player, boolean isShiftClick) {
        if (!(player.getOpenInventory().getTopInventory() instanceof CraftingInventory inv)) {
            return;
        }
        ItemStack[] matrix = inv.getMatrix();
        List<Integer> magSlots = new ArrayList<>();
        int nonAirCount = 0;
        for (int i = 0; i < matrix.length; i++) {
            ItemStack item = matrix[i];
            if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
                nonAirCount++;
                if (plugin.getGunItem().isAmmo(item) && plugin.getGunItem().isMagazine(item)) {
                    magSlots.add(i);
                }
            }
        }
        if (nonAirCount != 2 || magSlots.size() != 2) {
            inv.setResult(new ItemStack(Material.AIR));
            player.updateInventory();
            return;
        }
        ItemStack mag1 = matrix[magSlots.get(0)];
        ItemStack mag2 = matrix[magSlots.get(1)];
        AmmoType type1 = plugin.getGunItem().getAmmoType(mag1);
        AmmoType type2 = plugin.getGunItem().getAmmoType(mag2);
        if (type1 == null || type1 != type2 || mag1.getAmount() != 1 || mag2.getAmount() != 1) {
            return;
        }
        int ammo1 = plugin.getGunItem().getMagazineAmmo(mag1);
        int ammo2 = plugin.getGunItem().getMagazineAmmo(mag2);
        int max = plugin.getGunItem().getMagazineMaxAmmo(mag1);
        if (ammo1 <= 0 || ammo2 <= 0 || (ammo1 >= max && ammo2 >= max)) {
            return;
        }
        int combinedAmmo = Math.min(ammo1 + ammo2, max);
        if (combinedAmmo == Math.max(ammo1, ammo2)) {
            return;
        }

        ItemStack resultMag = plugin.getGunItem().createAmmo(type1, 1);
        plugin.getGunItem().setMagazineAmmo(resultMag, combinedAmmo);

        if (!isShiftClick) {
            ItemStack cursor = player.getItemOnCursor();
            if (cursor != null && cursor.getType() != Material.AIR) {
                if (!cursor.isSimilar(resultMag) || cursor.getAmount() + 1 > cursor.getMaxStackSize()) {
                    return;
                }
                cursor.setAmount(cursor.getAmount() + 1);
            } else {
                player.setItemOnCursor(resultMag);
            }
        } else {
            HashMap<Integer, ItemStack> leftover = player.getInventory().addItem(resultMag);
            if (!leftover.isEmpty()) {
                for (ItemStack drop : leftover.values()) {
                    player.getWorld().dropItem(player.getLocation(), drop);
                }
            }
        }

        int slot0 = magSlots.get(0);
        int slot1 = magSlots.get(1);
        consumeItemsFromSlot(inv, slot0, 1);
        consumeItemsFromSlot(inv, slot1, 1);

        int remainderAmmo = Math.max(0, (ammo1 + ammo2) - max);
        ItemStack remainderMag = plugin.getGunItem().createAmmo(type1, 1);
        plugin.getGunItem().setMagazineAmmo(remainderMag, remainderAmmo);

        ItemStack currentSlot1 = inv.getItem(slot1 + 1);
        if (currentSlot1 == null || currentSlot1.getType() == Material.AIR) {
            inv.setItem(slot1 + 1, remainderMag);
        } else {
            HashMap<Integer, ItemStack> leftoverRem = player.getInventory().addItem(remainderMag);
            if (!leftoverRem.isEmpty()) {
                for (ItemStack drop : leftoverRem.values()) {
                    player.getWorld().dropItem(player.getLocation(), drop);
                }
            }
        }

        inv.setResult(new ItemStack(Material.AIR));
        player.updateInventory();
    }

    private void executeMagazineFillingCraft(Player player, boolean isShiftClick) {
        if (!(player.getOpenInventory().getTopInventory() instanceof CraftingInventory inv)) {
            return;
        }
        ItemStack[] matrix = inv.getMatrix();
        ItemStack fillingResult = checkMagazineFillingRecipe(matrix);
        if (fillingResult == null) {
            inv.setResult(new ItemStack(Material.AIR));
            player.updateInventory();
            return;
        }

        List<Integer> requiredSlots = new ArrayList<>();
        for (int i = 0; i < matrix.length; i++) {
            if (matrix[i] != null && matrix[i].getType() != Material.AIR && matrix[i].getAmount() > 0) {
                requiredSlots.add(i);
            }
        }

        if (!isShiftClick) {
            ItemStack cursor = player.getItemOnCursor();
            if (cursor != null && cursor.getType() != Material.AIR) {
                if (!cursor.isSimilar(fillingResult) || cursor.getAmount() + fillingResult.getAmount() > cursor.getMaxStackSize()) {
                    return;
                }
                cursor.setAmount(cursor.getAmount() + fillingResult.getAmount());
            } else {
                player.setItemOnCursor(fillingResult.clone());
            }

            for (int slot : requiredSlots) {
                consumeItemsFromSlot(inv, slot, 1);
            }
        } else {
            int maxPossibleCrafts = Integer.MAX_VALUE;
            for (int slot : requiredSlots) {
                ItemStack slotItem = matrix[slot];
                if (slotItem != null && slotItem.getType() != Material.AIR && slotItem.getAmount() > 0) {
                    maxPossibleCrafts = Math.min(maxPossibleCrafts, slotItem.getAmount());
                } else {
                    maxPossibleCrafts = 0;
                    break;
                }
            }

            if (maxPossibleCrafts <= 0) {
                return;
            }

            int craftedCount = 0;
            for (int c = 0; c < maxPossibleCrafts; c++) {
                HashMap<Integer, ItemStack> leftover = player.getInventory().addItem(fillingResult.clone());
                if (!leftover.isEmpty()) {
                    for (ItemStack drop : leftover.values()) {
                        player.getWorld().dropItem(player.getLocation(), drop);
                    }
                    craftedCount++;
                    break;
                }
                craftedCount++;
            }

            if (craftedCount > 0) {
                for (int slot : requiredSlots) {
                    consumeItemsFromSlot(inv, slot, craftedCount);
                }
            }
        }

        ItemStack[] newMatrix = inv.getMatrix();
        ItemStack nextResult = checkMagazineFillingRecipe(newMatrix);
        inv.setResult(nextResult != null ? nextResult : new ItemStack(Material.AIR));
        player.updateInventory();
    }

    private void consumeOneItemFromSlot(CraftingInventory inv, int matrixIndex) {
        consumeItemsFromSlot(inv, matrixIndex, 1);
    }

    private void consumeItemsFromSlot(CraftingInventory inv, int matrixIndex, int count) {
        int invSlot = matrixIndex + 1;
        ItemStack item = inv.getItem(invSlot);
        if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
            int newAmount = item.getAmount() - count;
            if (newAmount <= 0) {
                inv.setItem(invSlot, new ItemStack(Material.AIR));
            } else {
                item.setAmount(newAmount);
                inv.setItem(invSlot, item);
            }
        } else {
            inv.setItem(invSlot, new ItemStack(Material.AIR));
        }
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
            if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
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
