package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.util.MessageUtil;
import com.example.ultimateguns.util.ParticleUtil;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

/**
 * 右クリックで銃を発砲するリスナー
 */
public class GunShootListener implements Listener {

    private final UltimateGuns plugin;

    public GunShootListener(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        // オフハンドのイベントは無視
        if (event.getHand() == EquipmentSlot.OFF_HAND) return;

        // 右クリックのみ処理
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();

        // 銃を持っているか確認
        if (!plugin.getGunItem().isGun(item)) return;

        // イベントをキャンセル（ブロック設置などを防ぐ）
        event.setCancelled(true);

        // Shift+右クリック = リロード
        if (player.isSneaking()) {
            GunType gunType = plugin.getGunItem().getGunType(item);
            if (gunType == null) return;
            plugin.getReloadManager().startReload(player, gunType, item);
            return;
        }

        // 使用権限確認
        if (!player.hasPermission("ultimateguns.use")) {
            MessageUtil.send(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"),
                    "&c銃を使用する権限がありません。");
            return;
        }

        // リロード中チェック
        if (plugin.getReloadManager().isReloading(player.getUniqueId())) {
            MessageUtil.send(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"),
                    "&cリロード中は発砲できません！");
            return;
        }

        // クールダウンチェック
        if (plugin.getCooldownManager().isOnCooldown(player.getUniqueId())) {
            return; // サイレントに無視（連打防止）
        }

        // 銃種と銃データの取得
        GunType gunType = plugin.getGunItem().getGunType(item);
        if (gunType == null) return;

        GunData data = plugin.getGunManager().getGunData(gunType);
        if (data == null) return;

        // 弾数チェック
        int ammoCount = plugin.getGunItem().getAmmoCount(item);
        if (ammoCount <= 0) {
            MessageUtil.send(player, plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r"),
                    "&c弾切れです！ &eShift+右クリック&cでリロードしてください。");
            // 空撃ち音
            player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_DISPENSER_FAIL, 1.0f, 1.5f);
            return;
        }

        // 発砲処理
        shoot(player, item, gunType, data, ammoCount);
    }

    /**
     * 実際の発砲処理
     */
    private void shoot(Player player, ItemStack gunItem, GunType gunType, GunData data, int ammoCount) {
        String prefix = plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r");

        // クールダウン設定
        plugin.getCooldownManager().setCooldown(player.getUniqueId(), data.getCooldownTicks());

        // 弾数を減らす
        plugin.getGunItem().setAmmoCount(gunItem, ammoCount - data.getAmmoPerShot());

        // 発砲エフェクト
        float volume = (float) plugin.getConfig().getDouble("effects.shoot-volume", 1.0);
        float pitch = (float) plugin.getConfig().getDouble("effects.shoot-pitch", 1.0);
        ParticleUtil.playShootEffect(
                player, data.getSoundShoot(), data.getParticleShoot(),
                volume, pitch, plugin.getLogger());

        // ショットガンの場合は複数の弾を発射
        int pellets = Math.max(1, data.getPellets());
        for (int i = 0; i < pellets; i++) {
            fireProjectile(player, gunType, data);
        }
    }

    /**
     * 弾丸（Snowball）を発射する
     */
    private void fireProjectile(Player player, GunType gunType, GunData data) {
        Snowball projectile = player.launchProjectile(Snowball.class);

        // スプレッド（拡散）の適用
        Vector direction = player.getLocation().getDirection().clone();
        if (data.getSpread() > 0) {
            direction.add(new Vector(
                    (Math.random() - 0.5) * data.getSpread() * 2,
                    (Math.random() - 0.5) * data.getSpread() * 2,
                    (Math.random() - 0.5) * data.getSpread() * 2
            ));
        }
        direction.normalize().multiply(data.getProjectileSpeed());
        projectile.setVelocity(direction);

        // 弾丸を見えなくする（スノーボールのエンティティを非表示にはできないため、
        // PDCで識別してヒット時に処理）
        NamespacedKey gunTypeKey = new NamespacedKey(plugin, "bullet_gun_type");
        NamespacedKey shooterKey = new NamespacedKey(plugin, "bullet_shooter");
        NamespacedKey damageKey = new NamespacedKey(plugin, "bullet_damage");
        NamespacedKey rangeKey = new NamespacedKey(plugin, "bullet_range");

        projectile.getPersistentDataContainer().set(
                gunTypeKey, PersistentDataType.STRING, gunType.getConfigKey());
        projectile.getPersistentDataContainer().set(
                shooterKey, PersistentDataType.STRING, player.getUniqueId().toString());
        projectile.getPersistentDataContainer().set(
                damageKey, PersistentDataType.DOUBLE, data.getDamage());
        projectile.getPersistentDataContainer().set(
                rangeKey, PersistentDataType.DOUBLE, data.getRange());

        // グラビティ設定（スナイパーは重力の影響を抑える）
        if (gunType == GunType.SNIPER) {
            projectile.setGravity(false);
        }

        // 発射元のshooterをセット（デフォルトで設定済みだが念のため）
        projectile.setShooter(player);
    }
}
