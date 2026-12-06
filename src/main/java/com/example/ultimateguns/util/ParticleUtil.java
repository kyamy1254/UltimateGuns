package com.example.ultimateguns.util;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.lang.reflect.Field;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * 発砲・ヒット時のパーティクル・サウンドエフェクトユーティリティ
 */
public final class ParticleUtil {

    /** 旧パーティクル名の互換マッピング */
    private static final Map<String, String> LEGACY_PARTICLE_MAP = Map.of(
            "SMOKE_LARGE", "LARGE_SMOKE",
            "SMOKE_NORMAL", "SMOKE",
            "EXPLOSION_LARGE", "EXPLOSION",
            "EXPLOSION_HUGE", "EXPLOSION_EMITTER",
            "REDSTONE", "DUST",
            "VILLAGER_HAPPY", "HAPPY_VILLAGER",
            "VILLAGER_ANGRY", "ANGRY_VILLAGER"
    );

    private ParticleUtil() {}

    /**
     * サウンド名文字列をレジストリ用のキー文字列（例: "minecraft:entity.firework_rocket.blast"）へ正規化する
     * @param soundName 設定値等のサウンド名
     * @return 正規化されたキー文字列、無効な場合はnull
     */
    public static String normalizeSoundKey(String soundName) {
        if (soundName == null || soundName.isBlank()) {
            return null;
        }
        String trimmed = soundName.trim().toLowerCase(Locale.ROOT);
        if (trimmed.contains(":")) {
            return trimmed;
        }
        if (trimmed.contains(".")) {
            return "minecraft:" + trimmed;
        }
        return "minecraft:" + trimmed.replace('_', '.');
    }

    /**
     * パーティクル名文字列を現行のパーティクル名へ正規化する
     * @param particleName 設定値等のパーティクル名
     * @return 正規化されたパーティクル名、無効な場合はnull
     */
    public static String normalizeParticleName(String particleName) {
        if (particleName == null || particleName.isBlank()) {
            return null;
        }
        String upper = particleName.trim().toUpperCase(Locale.ROOT);
        if (upper.startsWith("MINECRAFT:")) {
            upper = upper.substring("MINECRAFT:".length());
        }
        upper = upper.replace('.', '_');
        return LEGACY_PARTICLE_MAP.getOrDefault(upper, upper);
    }

    /**
     * 設定文字列からPaper 26.2のSoundインスタンスを安全に解決する
     * Enum風定数名（ENTITY_FIREWORK_ROCKET_BLAST）とNamespacedKey風（entity.firework_rocket.blast）の両方に対応
     * @param soundName サウンド名
     * @return 解決されたSound、見つからない場合はnull
     */
    public static Sound resolveSound(String soundName) {
        if (soundName == null || soundName.isBlank()) {
            return null;
        }
        String trimmed = soundName.trim();

        // 1. NamespacedKey形式（"." や ":" を含む）ならレジストリ検索
        if (trimmed.contains(".") || trimmed.contains(":")) {
            String normalized = normalizeSoundKey(trimmed);
            NamespacedKey key = normalized != null ? NamespacedKey.fromString(normalized) : null;
            if (key != null) {
                Registry<Sound> registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.SOUND_EVENT);
                Sound fromRegistry = registry.get(key);
                if (fromRegistry != null) {
                    return fromRegistry;
                }
            }
        }

        // 2. Soundインターフェース上の定数フィールドから解決（Sound.valueOf削除予定警告を回避）
        String upper = trimmed.toUpperCase(Locale.ROOT);
        try {
            Field field = Sound.class.getField(upper);
            Object val = field.get(null);
            if (val instanceof Sound sound) {
                return sound;
            }
        } catch (NoSuchFieldException | IllegalAccessException ignored) {
        }

        // 3. フォールバックとしてドット変換したNamespacedKeyでレジストリ検索
        String fallbackKey = normalizeSoundKey(trimmed);
        if (fallbackKey != null) {
            NamespacedKey key = NamespacedKey.fromString(fallbackKey);
            if (key != null) {
                return RegistryAccess.registryAccess().getRegistry(RegistryKey.SOUND_EVENT).get(key);
            }
        }
        return null;
    }

    /**
     * 設定文字列からParticleを安全に解決する
     * @param particleName パーティクル名
     * @return 解決されたParticle、見つからない場合はnull
     */
    public static Particle resolveParticle(String particleName) {
        String normalized = normalizeParticleName(particleName);
        if (normalized == null) {
            return null;
        }
        try {
            return Particle.valueOf(normalized);
        } catch (IllegalArgumentException ignored) {
        }
        NamespacedKey key = NamespacedKey.minecraft(normalized.toLowerCase(Locale.ROOT));
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.PARTICLE_TYPE).get(key);
    }

    /**
     * 発砲エフェクト（サウンド・設定パーティクル）を再生する
     */
    public static void playShootEffect(
            Player player, String soundName, String particleName,
            float volume, float pitch, Logger logger) {

        Location loc = player.getEyeLocation();
        World world = player.getWorld();

        // サウンド再生
        Sound sound = resolveSound(soundName);
        if (sound != null) {
            world.playSound(loc, sound, volume, pitch);
        } else if (logger != null) {
            logger.warning("不明なサウンド: " + soundName);
        }

        // 設定された発砲パーティクルを銃口位置に再生（FLAMEはplayMuzzleFlash側で描画するため重複を避ける）
        Particle particle = resolveParticle(particleName);
        if (particle != null && particle != Particle.FLAME) {
            Location muzzle = getRightHandMuzzleLocation(player);
            if (particle == Particle.DUST) {
                world.spawnParticle(particle, muzzle, 3, 0.05, 0.05, 0.05, 0.01,
                        new Particle.DustOptions(Color.GRAY, 1.0f));
            } else {
                world.spawnParticle(particle, muzzle, 3, 0.05, 0.05, 0.05, 0.01);
            }
        } else if (particle == null && particleName != null && !particleName.isBlank() && logger != null) {
            logger.warning("不明なパーティクル: " + particleName);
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
     * 右手手元の銃口位置でマズルフラッシュ（炎）を表示する
     */
    public static void playMuzzleFlash(Location muzzleLocation, Logger logger) {
        World world = muzzleLocation.getWorld();
        if (world == null) return;

        // マズルフラッシュ (炎のみ・煙を除去して視界をクリアに維持)
        world.spawnParticle(Particle.FLAME, muzzleLocation, 5, 0.03, 0.03, 0.03, 0.02);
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
        // ブロックヒットエフェクト (煙の代わりにCRITで視界を妨げない)
        location.getWorld().spawnParticle(
                Particle.CRIT,
                location,
                6,
                0.15, 0.15, 0.15,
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
