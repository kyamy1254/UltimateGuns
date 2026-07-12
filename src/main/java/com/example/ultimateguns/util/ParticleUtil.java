package com.example.ultimateguns.util;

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
     * マズルフラッシュ（炎のパーティクル）を表示する
     */
    public static void playMuzzleFlash(Player player, Logger logger) {
        Location loc = player.getEyeLocation();
        Location muzzle = loc.clone().add(loc.getDirection().multiply(1.2));
        
        // マズルフラッシュ (炎と煙)
        player.getWorld().spawnParticle(Particle.FLAME, muzzle, 10, 0.1, 0.1, 0.1, 0.05);
        player.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, muzzle, 5, 0.1, 0.1, 0.1, 0.02);
    }

    /**
     * 弾道（軌跡）を描画する
     */
    public static void playBulletTrail(Location start, Location end) {
        World world = start.getWorld();
        if (world == null) return;
        
        double distance = start.distance(end);
        Vector direction = end.toVector().subtract(start.toVector()).normalize();
        
        // 銃口の少し先から軌跡を描き始める
        for (double d = 1.5; d < distance; d += 1.0) {
            Location point = start.clone().add(direction.clone().multiply(d));
            world.spawnParticle(Particle.CRIT, point, 1, 0, 0, 0, 0);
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
                new Particle.DustOptions(org.bukkit.Color.RED, 1.0f)
        );
    }
}
