package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.AmmoType;
import com.example.ultimateguns.util.MessageUtil;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;

/**
 * プレイヤー退出時のリロードキャンセルおよび手元マガジンの手動弾込めを処理するリスナー
 */
public class ReloadListener implements Listener {

    private final UltimateGuns plugin;

    public ReloadListener(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    /**
     * プレイヤーが退出した際にリロードタスクをキャンセルする
     */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        plugin.getReloadManager().cancelReload(event.getPlayer().getUniqueId());
        plugin.getCooldownManager().clearCooldown(event.getPlayer().getUniqueId());
    }

    /**
     * 手元のマガジンをShift+右クリックで弾込め（充填）する処理 (案A: 一括即時装填)
     */
    @EventHandler
    public void onMagazineRefillInteract(PlayerInteractEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        if (!player.isSneaking()) return;

        ItemStack item = player.getInventory().getItemInMainHand();
        if (item == null || item.getType() == Material.AIR) return;
        if (!plugin.getGunItem().isAmmo(item) || !plugin.getGunItem().isMagazine(item)) return;

        event.setCancelled(true);

        int currentAmmo = plugin.getGunItem().getMagazineAmmo(item);
        int maxAmmo = plugin.getGunItem().getMagazineMaxAmmo(item);

        if (currentAmmo >= maxAmmo) {
            player.playSound(player.getLocation(), Sound.BLOCK_LEVER_CLICK, 0.6f, 2.0f);
            MessageUtil.sendActionBar(player, "&c✖ このマガジンは既に満タンです！ &7[&f " + currentAmmo + " &8/ &7" + maxAmmo + " &7]");
            return;
        }

        AmmoType magType = plugin.getGunItem().getAmmoType(item);
        AmmoType requiredBullet = null;
        String bulletName = "";
        if (magType == AmmoType.PISTOL_AMMO || magType == AmmoType.SMG_AMMO) {
            requiredBullet = AmmoType.BULLET_9MM;
            bulletName = "9mm弾";
        } else if (magType == AmmoType.SNIPER_AMMO) {
            requiredBullet = AmmoType.BULLET_50BMG;
            bulletName = ".50 BMG弾";
        }

        if (requiredBullet == null) return;

        int needed = maxAmmo - currentAmmo;
        int available = plugin.getAmmoManager().countInventoryAmmo(player, requiredBullet);

        if (available <= 0) {
            player.playSound(player.getLocation(), Sound.BLOCK_LEVER_CLICK, 0.6f, 0.5f);
            MessageUtil.sendActionBar(player, "&c✖ インベントリに " + bulletName + " &cがありません！");
            return;
        }

        int toLoad = Math.min(needed, available);
        boolean consumed = plugin.getAmmoManager().consumeInventoryAmmo(player, requiredBullet, toLoad);
        if (!consumed) {
            return;
        }

        int newAmmo = currentAmmo + toLoad;

        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
            ItemStack filledMag = item.clone();
            filledMag.setAmount(1);
            plugin.getGunItem().setMagazineAmmo(filledMag, newAmmo);
            HashMap<Integer, ItemStack> leftover = player.getInventory().addItem(filledMag);
            if (!leftover.isEmpty()) {
                for (ItemStack drop : leftover.values()) {
                    player.getWorld().dropItem(player.getLocation(), drop);
                }
            }
        } else {
            plugin.getGunItem().setMagazineAmmo(item, newAmmo);
        }

        player.playSound(player.getLocation(), Sound.ITEM_FLINTANDSTEEL_USE, 1.0f, 1.2f);
        player.playSound(player.getLocation(), Sound.BLOCK_IRON_DOOR_CLOSE, 0.5f, 2.0f);
        MessageUtil.sendActionBar(player, "&a✔ マガジンに弾を装填しました &7[&f " + newAmmo + " &8/ &7" + maxAmmo + " &7]");
    }
}
