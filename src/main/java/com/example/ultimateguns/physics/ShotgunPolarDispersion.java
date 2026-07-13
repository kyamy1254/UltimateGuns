package com.example.ultimateguns.physics;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.util.ParticleUtil;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.Set;
import java.util.UUID;

/**
 * 正多角形・同心円リングの幾何学配置を用いた決定論的・超高速ショットガン散弾分散システム
 */
public class ShotgunPolarDispersion {

    /** 参照用ワールド上方向ベクトル (0, 1, 0) */
    private static final Vector WORLD_UP = new Vector(0, 1, 0);
    /** 真上・真下を向いた場合の代替参照ベクトル (1, 0, 0) */
    private static final Vector ALT_UP = new Vector(1, 0, 0);

    /**
     * 幾何学的正多角形配置によってショットガンを発砲し、指定ペレット数のRayTraceおよび判定を実行する
     * @param player 射撃プレイヤー
     * @param data 銃設定データ
     * @param muzzleLocation 銃口のロケーション（パーティクル軌跡用）
     * @param maxSpreadRadius 計算済みの最大スプレッド半径
     * @param activeGunDamage 近接攻撃誤判定防止用UUIDセット
     */
    public static void shootShotgun(Player player, GunData data, Location muzzleLocation, double maxSpreadRadius, Set<UUID> activeGunDamage) {
        Location eyeLocation = player.getEyeLocation();
        World world = player.getWorld();
        Vector forward = eyeLocation.getDirection().normalize();

        // --- 1. 正規直交基底ベクトル (right, up) の安全導出 ---
        Vector referenceUp = Math.abs(forward.getY()) > 0.999 ? ALT_UP : WORLD_UP;
        Vector right = forward.getCrossProduct(referenceUp).normalize();
        Vector up = right.getCrossProduct(forward).normalize();

        double maxRange = data.getRange();
        double baseDamage = data.getDamage();
        double headshotMult = data.getHeadshotMultiplier();

        int totalPellets = Math.max(1, data.getPellets());

        // --- 2. 決定論的・幾何学的ペレット配置ループ ---
        // ペレット数 n における正多角形および同心円リング座標の高速算出
        for (int i = 0; i < totalPellets; i++) {
            double r = 0.0;
            double theta = 0.0;

            if (i == 0) {
                // index 0: 中心に1発固定
                r = 0.0;
                theta = 0.0;
            } else {
                int m = totalPellets - 1; // 外側の配置対象ペレット数
                if (totalPellets <= 6) {
                    // n <= 6 の時: 中心に1発、残りの m 発を外周(radius=maxSpreadRadius)の正m角形頂点に均等配置
                    r = maxSpreadRadius;
                    theta = 2.0 * Math.PI * (i - 1) / m;
                } else {
                    // n > 6 の時: 必要に応じて内側に同心円の正多角形リングを増やして配置
                    int numRings = Math.max(1, (m - 1) / 5 + 1);
                    int sumRingIndices = numRings * (numRings + 1) / 2;

                    int currentRing = 1;
                    int allocatedInPrevRings = 0;

                    for (int ring = 1; ring <= numRings; ring++) {
                        int countOnRing;
                        if (ring == numRings) {
                            countOnRing = m - allocatedInPrevRings;
                        } else {
                            countOnRing = Math.max(3, (int) Math.round((double) m * ring / sumRingIndices));
                        }
                        if (i - 1 < allocatedInPrevRings + countOnRing) {
                            currentRing = ring;
                            int indexOnRing = (i - 1) - allocatedInPrevRings;
                            r = maxSpreadRadius * currentRing / (double) numRings;
                            // 偶数リングは半角ずらしてハニカム構造のように配置
                            double offset = (currentRing % 2 == 0) ? (Math.PI / countOnRing) : 0.0;
                            theta = 2.0 * Math.PI * indexOnRing / countOnRing + offset;
                            break;
                        }
                        allocatedInPrevRings += countOnRing;
                    }
                }
            }

            double cosTheta = Math.cos(theta);
            double sinTheta = Math.sin(theta);

            // --- 3. デカルト座標へのオフセット加算と進行方向の決定 ---
            double dirX = forward.getX() + right.getX() * (r * cosTheta) + up.getX() * (r * sinTheta);
            double dirY = forward.getY() + right.getY() * (r * cosTheta) + up.getY() * (r * sinTheta);
            double dirZ = forward.getZ() + right.getZ() * (r * cosTheta) + up.getZ() * (r * sinTheta);

            Vector pelletDirection = new Vector(dirX, dirY, dirZ).normalize();

            // --- 4. HitScan処理 ---
            RayTraceResult blockResult = world.rayTraceBlocks(
                    eyeLocation,
                    pelletDirection,
                    maxRange,
                    FluidCollisionMode.NEVER,
                    false
            );

            double rayDistance = maxRange;
            Location hitLocation = null;

            if (blockResult != null && blockResult.getHitPosition() != null) {
                hitLocation = blockResult.getHitPosition().toLocation(world);
                rayDistance = eyeLocation.distance(hitLocation);
            }

            RayTraceResult entityResult = world.rayTraceEntities(
                    eyeLocation,
                    pelletDirection,
                    rayDistance,
                    0.1,
                    entity -> entity != player && entity instanceof LivingEntity
            );

            if (entityResult != null && entityResult.getHitEntity() instanceof LivingEntity target) {
                hitLocation = entityResult.getHitPosition().toLocation(world);

                double distance = eyeLocation.distance(hitLocation);
                double finalDamage = calculateFalloffDamage(baseDamage, distance, maxRange);

                double hitHeight = hitLocation.getY() - target.getLocation().getY();
                boolean isHeadshot = hitHeight >= target.getEyeHeight() * 0.75;

                if (isHeadshot && headshotMult > 1.0) {
                    finalDamage *= headshotMult;
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.5f);
                    ParticleUtil.playHeadshotEffect(hitLocation);
                } else {
                    ParticleUtil.playEntityHitEffect(hitLocation);
                }

                target.setNoDamageTicks(0);
                target.setKiller(player);

                try {
                    activeGunDamage.add(player.getUniqueId());
                    target.damage(finalDamage, player);
                } finally {
                    activeGunDamage.remove(player.getUniqueId());
                }

                target.setNoDamageTicks(0);

            } else if (blockResult != null) {
                ParticleUtil.playHitEffect(hitLocation);
            } else {
                hitLocation = muzzleLocation.clone().add(pelletDirection.clone().multiply(maxRange));
            }

            if (hitLocation != null) {
                ParticleUtil.playBulletTrail(muzzleLocation, hitLocation);
            }
        }
    }

    /**
     * 距離減衰後のダメージを計算する
     */
    private static double calculateFalloffDamage(double baseDamage, double distance, double maxRange) {
        double ratio = Math.min(distance / maxRange, 1.0);
        double damage = baseDamage * (1.0 - ratio * 0.5);
        return Math.max(damage, 1.0);
    }
}
