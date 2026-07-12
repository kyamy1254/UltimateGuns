package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.util.ParticleUtil;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.UUID;

/**
 * 弾丸のヒット処理リスナー
 */
public class ProjectileListener implements Listener {

    private final UltimateGuns plugin;

    public ProjectileListener(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    /**
     * 弾丸がブロックまたはエンティティに当たったときの処理
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onProjectileHit(ProjectileHitEvent event) {
        Projectile projectile = event.getEntity();

        // UltimateGuns の弾丸か確認
        if (!(projectile instanceof Snowball)) return;
        NamespacedKey gunTypeKey = new NamespacedKey(plugin, "bullet_gun_type");
        if (!projectile.getPersistentDataContainer().has(gunTypeKey, PersistentDataType.STRING)) return;

        // ヒットエフェクト
        if (event.getHitEntity() instanceof LivingEntity hitEntity) {
            // エンティティヒットエフェクト
            ParticleUtil.playEntityHitEffect(hitEntity.getLocation().add(0, 1, 0));

            // ダメージ処理
            NamespacedKey shooterKey = new NamespacedKey(plugin, "bullet_shooter");
            NamespacedKey damageKey = new NamespacedKey(plugin, "bullet_damage");
            NamespacedKey rangeKey = new NamespacedKey(plugin, "bullet_range");

            Double damage = projectile.getPersistentDataContainer().get(damageKey, PersistentDataType.DOUBLE);
            Double maxRange = projectile.getPersistentDataContainer().get(rangeKey, PersistentDataType.DOUBLE);
            String shooterUuidStr = projectile.getPersistentDataContainer().get(shooterKey, PersistentDataType.STRING);

            if (damage == null) damage = 5.0;
            if (maxRange == null) maxRange = 30.0;

            // 距離によるダメージ減衰
            double finalDamage = damage;
            if (plugin.getConfig().getBoolean("damage.falloff-enabled", true) && shooterUuidStr != null) {
                try {
                    Player shooter = plugin.getServer().getPlayer(UUID.fromString(shooterUuidStr));
                    if (shooter != null) {
                        double distance = shooter.getLocation().distance(hitEntity.getLocation());
                        double falloffRate = plugin.getConfig().getDouble("damage.falloff-rate", 0.5);
                        double ratio = Math.min(distance / maxRange, 1.0);
                        finalDamage = damage * (1.0 - ratio * falloffRate);
                        finalDamage = Math.max(finalDamage, 1.0); // 最低1ダメージ
                    }
                } catch (Exception ignored) {
                    // UUID解析エラーなど
                }
            }

            // ダメージを与える（自分自身は除外）
            if (shooterUuidStr != null && hitEntity.getUniqueId().toString().equals(shooterUuidStr)) {
                projectile.remove();
                return;
            }

            hitEntity.damage(finalDamage, projectile.getShooter() instanceof LivingEntity le ? le : null);
        } else if (event.getHitBlock() != null) {
            // ブロックヒットエフェクト
            ParticleUtil.playHitEffect(event.getHitBlock().getLocation().add(0.5, 0.5, 0.5));
        }

        // 弾丸を削除
        projectile.remove();
    }

    /**
     * エンティティダメージイベント（スノーボールのデフォルトダメージをキャンセル）
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Snowball snowball)) return;

        NamespacedKey gunTypeKey = new NamespacedKey(plugin, "bullet_gun_type");
        if (!snowball.getPersistentDataContainer().has(gunTypeKey, PersistentDataType.STRING)) return;

        // デフォルトのスノーボールダメージをキャンセル（ProjectileHitEventで処理）
        event.setCancelled(true);
    }
}
