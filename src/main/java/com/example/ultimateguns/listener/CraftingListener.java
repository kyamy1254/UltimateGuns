package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.AmmoType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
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
                if (plugin.getGunItem().isGun(item)) {
                    // 銃本体のバニラ修理合成によるメタデータ消失を防止
                    inv.setResult(new ItemStack(Material.AIR));
                    return;
                }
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

        // 上記のマガジン統合クラフト以外のバニラレシピにマガジン/弾薬が含まれている場合は無効化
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
                if (plugin.getGunItem().isGun(item)) {
                    event.setCancelled(true);
                    return;
                }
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

    private void consumeOneItemFromSlot(CraftingInventory inv, int matrixIndex) {
        consumeItemsFromSlot(inv, matrixIndex, 1);
    }

    @EventHandler
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        ItemStack first = event.getInventory().getFirstItem();
        ItemStack second = event.getInventory().getSecondItem();
        if (isPluginItem(first) || isPluginItem(second)) {
            event.setResult(null);
        }
    }

    @EventHandler
    public void onPrepareGrindstone(PrepareGrindstoneEvent event) {
        ItemStack upper = event.getInventory().getUpperItem();
        ItemStack lower = event.getInventory().getLowerItem();
        if (isPluginItem(upper) || isPluginItem(lower)) {
            event.setResult(null);
        }
    }

    @EventHandler
    public void onPrepareEnchant(PrepareItemEnchantEvent event) {
        if (isPluginItem(event.getItem())) {
            event.setCancelled(true);
        }
    }

    private boolean isPluginItem(ItemStack item) {
        return item != null && (plugin.getGunItem().isGun(item) || plugin.getGunItem().isAmmo(item));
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
}
