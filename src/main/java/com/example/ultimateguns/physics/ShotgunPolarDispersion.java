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
import java.util.concurrent.ThreadLocalRandom;

/**
 * 極座標 (r, theta) サンプリングを用いたショットガンのリアル・高速散弾分散システム
 */
public class ShotgunPolarDispersion {

    /** 1回の発砲における固定ペレット数 */
    public static final int PELLET_COUNT = 8;

    /** 参照用ワールド上方向ベクトル (0, 1, 0) */
    private static final Vector WORLD_UP = new Vector(0, 1, 0);
    /** 真上・真下を向いた場合の代替参照ベクトル (1, 0, 0) */
    private static final Vector ALT_UP = new Vector(1, 0, 0);

    /**
     * 極座標サンプリングによってショットガンを発砲し、8ペレット分のRayTraceおよび判定を実行する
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
        // プレイヤー視点ベクトル (forward) から、垂直方向（見上げ/見下ろし）のエッジケースを安全に処理して右方向と上方向を算出する。
        // 外積計算 (Cross Product) がゼロベクトルにならないよう、|forward.getY()| が 0.999 より大きい場合は別の参照軸 (1,0,0) を用いる。
        Vector referenceUp = Math.abs(forward.getY()) > 0.999 ? ALT_UP : WORLD_UP;

        // right = forward x referenceUp
        Vector right = forward.getCrossProduct(referenceUp).normalize();
        // up = right x forward (相互に直交し、単位長さ 1.0 の基底を形成)
        Vector up = right.getCrossProduct(forward).normalize();

        double maxRange = data.getRange();
        double baseDamage = data.getDamage();
        double headshotMult = data.getHeadshotMultiplier();

        ThreadLocalRandom random = ThreadLocalRandom.current();

        // 8ペレット間でベクトルオブジェクトの新規生成を最小化し、サーバー負荷を極限まで低減する
        for (int i = 0; i < PELLET_COUNT; i++) {
            // --- 2. 極座標 (r, theta) サンプリング ---
            // 角度 theta: 0 から 2pi までの範囲で均一にランダム生成
            double theta = random.nextDouble() * 2.0 * Math.PI;

            // 半径 r: 0 <= r <= maxSpreadRadius
            // 通常の均一円盤サンプリング (r = R * sqrt(u)) と異なり、中心部にペレットが密に集まり
            // 外縁部に行くほど疎になるガウス風分布 (Gaussian-like distribution) を実現するため、
            // u^1.5 相当の分布を使用する。 Math.pow() よりも高速な u * Math.sqrt(u) を用いて軽量化。
            double u = random.nextDouble();
            double r = maxSpreadRadius * u * Math.sqrt(u);

            // cos/sin の算出
            double cosTheta = Math.cos(theta);
            double sinTheta = Math.sin(theta);

            // --- 3. デカルト座標へのオフセット加算と射撃方向ベクトルの決定 ---
            // offset = right * (r * cos(theta)) + up * (r * sin(theta))
            // 算出したオフセットを forward に加算し、ペレットの最終進行方向とする
            double dirX = forward.getX() + right.getX() * (r * cosTheta) + up.getX() * (r * sinTheta);
            double dirY = forward.getY() + right.getY() * (r * cosTheta) + up.getY() * (r * sinTheta);
            double dirZ = forward.getZ() + right.getZ() * (r * cosTheta) + up.getZ() * (r * sinTheta);

            Vector pelletDirection = new Vector(dirX, dirY, dirZ).normalize();

            // --- 4. PaperMC Modern RayTrace API によるHitScan処理 ---
            // まずブロックへのRayTraceを実行し、最大到達距離を制限することでエンティティ判定を高速化する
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

            // ブロック手前までの範囲でエンティティへのRayTraceを実行（ヒットボックス半径 0.1 を許容）
            RayTraceResult entityResult = world.rayTraceEntities(
                    eyeLocation,
                    pelletDirection,
                    rayDistance,
                    0.1,
                    entity -> entity != player && entity instanceof LivingEntity
            );

            if (entityResult != null && entityResult.getHitEntity() instanceof LivingEntity target) {
                hitLocation = entityResult.getHitPosition().toLocation(world);

                // 距離減衰計算
                double distance = eyeLocation.distance(hitLocation);
                double finalDamage = calculateFalloffDamage(baseDamage, distance, maxRange);

                // ヘッドショット判定
                double hitHeight = hitLocation.getY() - target.getLocation().getY();
                boolean isHeadshot = hitHeight >= target.getEyeHeight() * 0.75;

                if (isHeadshot && headshotMult > 1.0) {
                    finalDamage *= headshotMult;
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.5f);
                    ParticleUtil.playHeadshotEffect(hitLocation);
                } else {
                    ParticleUtil.playEntityHitEffect(hitLocation);
                }

                // 無敵時間リセットとダメージ適用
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
                // ブロックヒットパーティクル
                ParticleUtil.playHitEffect(hitLocation);
            } else {
                // どこにも当たらなかった場合、射程限界点の座標を得る
                hitLocation = muzzleLocation.clone().add(pelletDirection.clone().multiply(maxRange));
            }

            // 弾道パーティクル軌跡の描画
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
