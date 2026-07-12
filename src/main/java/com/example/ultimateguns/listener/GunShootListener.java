package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.util.MessageUtil;
import com.example.ultimateguns.util.ParticleUtil;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * 右クリックで銃を発砲するリスナー (HitScan / RayTrace 方式)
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
     * 実際の発砲処理（HitScan 方式）
     */
    private void shoot(Player player, ItemStack gunItem, GunType gunType, GunData data, int ammoCount) {
        // クールダウン設定
        plugin.getCooldownManager().setCooldown(player.getUniqueId(), data.getCooldownTicks());

        // 弾数を減らす
        plugin.getGunItem().setAmmoCount(gunItem, ammoCount - data.getAmmoPerShot());

        // マズルフラッシュ + 発砲サウンド
        float volume = (float) plugin.getConfig().getDouble("effects.shoot-volume", 1.0);
        float pitch  = (float) plugin.getConfig().getDouble("effects.shoot-pitch", 1.0);
        ParticleUtil.playMuzzleFlash(player, plugin.getLogger());
        ParticleUtil.playShootEffect(player, data.getSoundShoot(), data.getParticleShoot(), volume, pitch, plugin.getLogger());

        // HitScan: ペレット数ぶんレイを飛ばす
        int pellets = Math.max(1, data.getPellets());
        for (int i = 0; i < pellets; i++) {
            performHitScan(player, data);
        }
    }

    /**
     * RayTrace による HitScan 判定。
     * スプレッドをランダムに適用し、射程内のエンティティ・ブロックを即時判定する。
     */
    private void performHitScan(Player player, GunData data) {
        Location eyeLocation = player.getEyeLocation();
        Vector direction = eyeLocation.getDirection().clone();

        // スプレッド（拡散）を方向ベクトルに適用
        double spread = data.getSpread();
        if (spread > 0) {
            direction.add(new Vector(
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0
            )).normalize();
        }

        // RayTrace 実行（自分自身は除外・流体は無視・ヒットボックスサイズ 0.1）
        RayTraceResult result = player.getWorld().rayTrace(
                eyeLocation,
                direction,
                data.getRange(),
                FluidCollisionMode.NEVER,
                false,
                0.1,
                entity -> entity != player && entity instanceof LivingEntity
        );

        if (result == null) {
            // どこにも当たらなかった場合でも弾道を描画
            Location endLoc = eyeLocation.clone().add(direction.clone().multiply(data.getRange()));
            ParticleUtil.playBulletTrail(eyeLocation, endLoc);
            return;
        }

        if (result.getHitEntity() instanceof LivingEntity target) {
            Location hitLocation = result.getHitPosition().toLocation(player.getWorld());

            // 距離減衰ダメージ計算
            double distance = eyeLocation.distance(hitLocation);
            double finalDamage = calculateFalloffDamage(data.getDamage(), distance, data.getRange());

            // ダメージ適用
            target.damage(finalDamage, player);

            // エンティティヒットエフェクト
            ParticleUtil.playEntityHitEffect(hitLocation);
            ParticleUtil.playBulletTrail(eyeLocation, hitLocation);

        } else if (result.getHitBlock() != null) {
            // ブロックヒットエフェクト
            Location blockHit = result.getHitPosition().toLocation(player.getWorld());
            ParticleUtil.playHitEffect(blockHit);
            ParticleUtil.playBulletTrail(eyeLocation, blockHit);
        }
    }

    /**
     * 距離減衰後のダメージを計算する
     * @param baseDamage 基礎ダメージ
     * @param distance   実際の距離
     * @param maxRange   最大射程
     * @return 減衰後ダメージ（最低 1.0）
     */
    private double calculateFalloffDamage(double baseDamage, double distance, double maxRange) {
        if (!plugin.getConfig().getBoolean("damage.falloff-enabled", true)) {
            return baseDamage;
        }
        double falloffRate = plugin.getConfig().getDouble("damage.falloff-rate", 0.5);
        double ratio = Math.min(distance / maxRange, 1.0);
        double damage = baseDamage * (1.0 - ratio * falloffRate);
        return Math.max(damage, 1.0);
    }
}
