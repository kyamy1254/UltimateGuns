package com.example.ultimateguns.physics;

import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.listener.GunShootListener;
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
     * 視線方向から正規直交基底ベクトル {right, up} を安全に導出する
     * @param forward 正規化済み前方向ベクトル
     * @return [0]=right, [1]=up の2要素配列
     */
    public static Vector[] computeBasis(Vector forward) {
        Vector normForward = forward.clone().normalize();
        Vector referenceUp = Math.abs(normForward.getY()) > 0.999 ? ALT_UP : WORLD_UP;
        Vector right = normForward.getCrossProduct(referenceUp).normalize();
        Vector up = right.getCrossProduct(normForward).normalize();
        return new Vector[]{right, up};
    }

    /**
     * 指定ペレットインデックスに対する進行方向ベクトルを極座標リング配置で算出する
     * @param forward 正規化済み基準視線ベクトル
     * @param right 基底右方向ベクトル
     * @param up 基底上方向ベクトル
     * @param index ペレット番号 (0 .. totalPellets-1)
     * @param totalPellets 総ペレット数
     * @param maxSpreadRadius 最大スプレッド半径
     * @return 正規化済みペレット進行方向ベクトル
     */
    public static Vector computePelletDirection(
            Vector forward,
            Vector right,
            Vector up,
            int index,
            int totalPellets,
            double maxSpreadRadius) {
        double r = 0.0;
        double theta = 0.0;

        if (index > 0 && totalPellets > 1) {
            int m = totalPellets - 1;
            if (totalPellets <= 6) {
                r = maxSpreadRadius;
                theta = 2.0 * Math.PI * (index - 1) / m;
            } else {
                int numRings = Math.max(1, (m - 1) / 5 + 1);
                int sumRingIndices = numRings * (numRings + 1) / 2;
                int allocatedInPrevRings = 0;

                for (int ring = 1; ring <= numRings; ring++) {
                    int countOnRing;
                    if (ring == numRings) {
                        countOnRing = m - allocatedInPrevRings;
                    } else {
                        countOnRing = Math.max(3, (int) Math.round((double) m * ring / sumRingIndices));
                    }
                    if (index - 1 < allocatedInPrevRings + countOnRing) {
                        int indexOnRing = (index - 1) - allocatedInPrevRings;
                        r = maxSpreadRadius * ring / (double) numRings;
                        double offset = (ring % 2 == 0) ? (Math.PI / countOnRing) : 0.0;
                        theta = 2.0 * Math.PI * indexOnRing / countOnRing + offset;
                        break;
                    }
                    allocatedInPrevRings += countOnRing;
                }
            }
        }

        double cosTheta = Math.cos(theta);
        double sinTheta = Math.sin(theta);

        double dirX = forward.getX() + right.getX() * (r * cosTheta) + up.getX() * (r * sinTheta);
        double dirY = forward.getY() + right.getY() * (r * cosTheta) + up.getY() * (r * sinTheta);
        double dirZ = forward.getZ() + right.getZ() * (r * cosTheta) + up.getZ() * (r * sinTheta);

        return new Vector(dirX, dirY, dirZ).normalize();
    }

    /**
     * 幾何学的正多角形配置によってショットガンを発砲し、指定ペレット数のRayTraceおよび判定を実行する
     */
    public static void shootShotgun(Player player, GunData data, Location muzzleLocation, double maxSpreadRadius, Set<UUID> activeGunDamage) {
        shootShotgun(player, data, muzzleLocation, maxSpreadRadius, activeGunDamage, true, 0.5);
    }

    /**
     * 幾何学的正多角形配置によってショットガンを発砲し、指定ペレット数のRayTraceおよび判定を実行する（距離減衰設定対応）
     */
    public static void shootShotgun(
            Player player,
            GunData data,
            Location muzzleLocation,
            double maxSpreadRadius,
            Set<UUID> activeGunDamage,
            boolean falloffEnabled,
            double falloffRate) {
        shootShotgun(player, data, muzzleLocation, maxSpreadRadius, activeGunDamage, falloffEnabled, falloffRate, false);
    }

    /**
     * 幾何学的正多角形配置によってショットガンを発砲し、指定ペレット数のRayTraceおよび判定を実行する（距離減衰・ADS状態対応）
     */
    public static void shootShotgun(
            Player player,
            GunData data,
            Location muzzleLocation,
            double maxSpreadRadius,
            Set<UUID> activeGunDamage,
            boolean falloffEnabled,
            double falloffRate,
            boolean isAiming) {
        Location eyeLocation = player.getEyeLocation();
        World world = player.getWorld();
        Vector forward = eyeLocation.getDirection().normalize();

        Vector[] basis = computeBasis(forward);
        Vector right = basis[0];
        Vector up = basis[1];

        double maxRange = data.getRange();
        double baseDamage = data.getDamage();
        double headshotMult = data.getHeadshotMultiplier();
        int totalPellets = Math.max(1, data.getPellets());

        for (int i = 0; i < totalPellets; i++) {
            Vector pelletDirection = computePelletDirection(forward, right, up, i, totalPellets, maxSpreadRadius);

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
                    entity -> GunShootListener.isValidLivingTarget(entity, player)
            );

            if (entityResult != null && entityResult.getHitEntity() instanceof LivingEntity target) {
                hitLocation = entityResult.getHitPosition().toLocation(world);

                double distance = eyeLocation.distance(hitLocation);
                double finalDamage = calculateFalloffDamage(baseDamage, distance, maxRange, falloffEnabled, falloffRate);

                double hitHeight = hitLocation.getY() - target.getLocation().getY();
                boolean isHeadshot = hitHeight >= target.getEyeHeight() * 0.75;

                if (isHeadshot && headshotMult > 1.0) {
                    finalDamage *= headshotMult;
                }

                // PvP保護等でキャンセルされなかった場合のみヒット演出を再生
                if (GunShootListener.applyGunDamage(target, player, finalDamage, activeGunDamage)) {
                    if (isHeadshot && headshotMult > 1.0) {
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.5f);
                        ParticleUtil.playHeadshotEffect(hitLocation);
                    } else {
                        ParticleUtil.playEntityHitEffect(hitLocation);
                    }
                }

            } else if (blockResult != null) {
                ParticleUtil.playBlockHitEffect(hitLocation, blockResult.getHitBlock());
            } else {
                hitLocation = muzzleLocation.clone().add(pelletDirection.clone().multiply(maxRange));
            }

            if (hitLocation != null) {
                ParticleUtil.playBulletTrail(muzzleLocation, hitLocation, data.getType(), isAiming);
            }
        }
    }

    /**
     * 距離減衰後のダメージを計算する
     * @param baseDamage 基本ダメージ
     * @param distance ヒット距離
     * @param maxRange 最大射程
     * @param falloffEnabled 減衰有効フラグ
     * @param falloffRate 減衰率 (0.0〜1.0)
     * @return 減衰後ダメージ（最低1.0）
     */
    public static double calculateFalloffDamage(
            double baseDamage,
            double distance,
            double maxRange,
            boolean falloffEnabled,
            double falloffRate) {
        if (!falloffEnabled || maxRange <= 0.0) {
            return baseDamage;
        }
        double clampedRate = Math.max(0.0, Math.min(1.0, falloffRate));
        double ratio = Math.max(0.0, Math.min(distance / maxRange, 1.0));
        double damage = baseDamage * (1.0 - ratio * clampedRate);
        return Math.max(damage, 1.0);
    }
}
