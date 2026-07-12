package com.example.ultimateguns.util;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.logging.Logger;

/**
 * 発砲・ヒット時のパーティクル・サウンドエフェクトユーティリティ
 */
public final class ParticleUtil {

    private ParticleUtil() {}

    /**
     * 発砲エフェクト（サウンド等）を再生する
     */
    public static void playShootEffect(
            Player player, String soundName, String particleName,
            float volume, float pitch, Logger logger) {

        Location loc = player.getEyeLocation();
        World world = player.getWorld();

        // サウンド再生
        try {
            Sound sound = Sound.valueOf(soundName);
            world.playSound(loc, sound, volume, pitch);
        } catch (IllegalArgumentException e) {
            logger.warning("不明なサウンド: " + soundName);
        }
    }

    /**
     * プレイヤーの右側の手元（右手銃口）の3次元座標を計算する
     * 目の位置から右へ約0.35、下へ約0.25、前へ約0.8オフセット
     */
    public static Location getRightHandMuzzleLocation(Player player) {
        Location eyeLoc = player.getEyeLocation();
        Vector forward = eyeLoc.getDirection().clone().normalize();
        Vector up = new Vector(0, 1, 0);

        // 視線とY軸の外積で「右方向」のベクトルを算出
        Vector right = forward.clone().crossProduct(up);
        if (right.lengthSquared() < 0.001) {
            // 真上・真下を向いている場合のフォールバック
            double yaw = Math.toRadians(player.getLocation().getYaw() + 90);
            right = new Vector(Math.cos(yaw), 0, Math.sin(yaw));
        } else {
            right.normalize();
        }

        // オフセット適用: 右に0.35, 前に0.8, 下に0.25
        return eyeLoc.clone()
                .add(right.clone().multiply(0.35))
                .add(forward.clone().multiply(0.8))
                .subtract(0, 0.25, 0);
    }

    /**
     * 右手手元の銃口位置でマズルフラッシュ（炎・煙）を表示する
     */
    public static void playMuzzleFlash(Location muzzleLocation, Logger logger) {
        World world = muzzleLocation.getWorld();
        if (world == null) return;

        // マズルフラッシュ (炎と煙の小さなバースト)
        world.spawnParticle(Particle.FLAME, muzzleLocation, 6, 0.05, 0.05, 0.05, 0.03);
        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, muzzleLocation, 3, 0.05, 0.05, 0.05, 0.01);
    }

    /**
     * 弾道（軌跡）を黒系DUSTパーティクルで高視認性に描画する
     */
    public static void playBulletTrail(Location start, Location end) {
        World world = start.getWorld();
        if (world == null) return;

        double distance = start.distance(end);
        if (distance <= 0.1) return;

        Vector direction = end.toVector().subtract(start.toVector()).normalize();

        // 黒・ダークグレー系の曳光弾風 DUST オプション
        Particle.DustOptions darkDust = new Particle.DustOptions(Color.fromRGB(40, 40, 40), 0.8f);
        Particle.DustOptions orangeDust = new Particle.DustOptions(Color.fromRGB(255, 140, 0), 0.6f);

        // 0.4ブロック間隔で隙間なくパーティクルを描画して弾道を明確にする
        for (double d = 0.2; d < distance; d += 0.4) {
            Location point = start.clone().add(direction.clone().multiply(d));
            world.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, darkDust);
            // 弾道中心のアクセントに薄いオレンジ/火花を混ぜる
            if (Math.random() < 0.3) {
                world.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, orangeDust);
            }
        }
    }

    /**
     * ヒットエフェクト（パーティクル）をロケーションに表示する
     */
    public static void playHitEffect(Location location) {
        if (location.getWorld() == null) return;
        location.getWorld().spawnParticle(
                Particle.SMOKE,
                location,
                8,
                0.2, 0.2, 0.2,
                0.05
        );
    }

    /**
     * エンティティヒットエフェクト（血しぶき風）を表示する
     */
    public static void playEntityHitEffect(Location location) {
        if (location.getWorld() == null) return;
        location.getWorld().spawnParticle(
                Particle.DAMAGE_INDICATOR,
                location,
                5,
                0.2, 0.2, 0.2,
                0.05
        );
        location.getWorld().spawnParticle(
                Particle.DUST,
                location,
                10,
                0.2, 0.2, 0.2,
                0.05,
                new Particle.DustOptions(Color.RED, 1.0f)
        );
    }

    /**
     * ヘッドショット専用ヒットエフェクトを表示する
     */
    public static void playHeadshotEffect(Location location) {
        if (location.getWorld() == null) return;
        location.getWorld().spawnParticle(
                Particle.CRIT,
                location,
                15,
                0.2, 0.2, 0.2,
                0.1
        );
        location.getWorld().spawnParticle(
                Particle.DUST,
                location,
                15,
                0.25, 0.25, 0.25,
                0.05,
                new Particle.DustOptions(Color.fromRGB(255, 20, 20), 1.3f)
        );
    }
}
