package com.example.ultimateguns.util;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.logging.Logger;

/**
 * 発砲・ヒット時のパーティクル・サウンドエフェクトユーティリティ
 */
public final class ParticleUtil {

    private ParticleUtil() {}

    /**
     * 発砲エフェクト（パーティクル＋サウンド）を再生する
     * @param player 発砲プレイヤー
     * @param soundName サウンド名
     * @param particleName パーティクル名
     * @param volume 音量
     * @param pitch ピッチ
     * @param logger ロガー
     */
    public static void playShootEffect(
            Player player, String soundName, String particleName,
            float volume, float pitch, Logger logger) {

        Location loc = player.getEyeLocation();
        World world = player.getWorld();

        // パーティクルを銃口の前に生成
        Location muzzle = loc.clone().add(loc.getDirection().multiply(1.5));

        // パーティクル表示
        try {
            Particle particle = Particle.valueOf(particleName);
            world.spawnParticle(particle, muzzle, 5, 0.05, 0.05, 0.05, 0.01);
        } catch (IllegalArgumentException e) {
            // フォールバック: 煙パーティクル
            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, muzzle, 3, 0.05, 0.05, 0.05, 0.01);
        }

        // サウンド再生（周囲にも聞こえる）
        try {
            Sound sound = Sound.valueOf(soundName);
            world.playSound(loc, sound, volume, pitch);
        } catch (IllegalArgumentException e) {
            logger.warning("不明なサウンド: " + soundName);
        }
    }

    /**
     * ヒットエフェクト（パーティクル）をロケーションに表示する
     * @param location ヒット地点
     */
    public static void playHitEffect(Location location) {
        if (location.getWorld() == null) return;
        location.getWorld().spawnParticle(
                Particle.CRIT,
                location,
                8,
                0.2, 0.2, 0.2,
                0.1
        );
    }

    /**
     * エンティティヒットエフェクト（血しぶき風）を表示する
     * @param location ヒット地点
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
                Particle.CRIT,
                location,
                3,
                0.1, 0.1, 0.1,
                0.05
        );
    }
}
