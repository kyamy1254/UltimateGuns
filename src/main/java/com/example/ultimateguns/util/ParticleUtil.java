package com.example.ultimateguns.util;

import com.example.ultimateguns.gun.GunType;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.lang.reflect.Field;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * 発砲・弾道・着弾時のパーティクル・サウンドエフェクトユーティリティ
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
     * 弾道距離・基準間隔・最大点数から安全な描画ステップ間隔を算出する（長射程・多人数戦のパケット負荷軽減用）
     * @param distance 弾道の全長 (ブロック)
     * @param baseStep 基準間隔 (ブロック)
     * @param maxPoints 1発あたりの最大描画点数
     * @return 実際に使用するステップ間隔
     */
    public static double calculateTrailStep(double distance, double baseStep, int maxPoints) {
        double safeBase = Math.max(0.2, baseStep);
        int safeMax = Math.max(1, maxPoints);
        if (distance <= 0.0) {
            return safeBase;
        }
        return Math.max(safeBase, distance / safeMax);
    }

    /**
     * 設定文字列からPaper 26.2のSoundインスタンスを安全に解決する
     */
    public static Sound resolveSound(String soundName) {
        if (soundName == null || soundName.isBlank()) {
            return null;
        }
        String trimmed = soundName.trim();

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

        String upper = trimmed.toUpperCase(Locale.ROOT);
        try {
            Field field = Sound.class.getField(upper);
            Object val = field.get(null);
            if (val instanceof Sound sound) {
                return sound;
            }
        } catch (NoSuchFieldException | IllegalAccessException ignored) {
        }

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
        playShootEffect(player, soundName, particleName, volume, pitch, false, logger);
    }

    /**
     * 発砲エフェクト（サウンド・設定パーティクル）をADS状態に応じた銃口位置で再生する
     */
    public static void playShootEffect(
            Player player, String soundName, String particleName,
            float volume, float pitch, boolean isAds, Logger logger) {

        Location loc = player.getEyeLocation();
        World world = player.getWorld();

        Sound sound = resolveSound(soundName);
        if (sound != null) {
            world.playSound(loc, sound, volume, pitch);
        } else if (logger != null) {
            logger.warning("不明なサウンド: " + soundName);
        }

        Particle particle = resolveParticle(particleName);
        if (particle != null && particle != Particle.FLAME) {
            Location muzzle = getMuzzleLocation(player, isAds);
            if (particle == Particle.DUST) {
                world.spawnParticle(particle, muzzle, 3, 0.05, 0.05, 0.05, 0.01,
                        new Particle.DustOptions(Color.GRAY, 1.0f));
            } else {
                world.spawnParticle(particle, muzzle, 4, 0.08, 0.06, 0.08, 0.02);
            }
        } else if (particle == null && particleName != null && !particleName.isBlank() && logger != null) {
            logger.warning("不明なパーティクル: " + particleName);
        }
    }

    /**
     * プレイヤーの腰撃ち時（右手銃口）の3次元座標を計算する
     */
    public static Location getRightHandMuzzleLocation(Player player) {
        return getMuzzleLocation(player, false);
    }

    /**
     * 腰撃ち／ADS状態に応じた銃口位置の3次元座標を計算する
     * ADS時は中央構えモデルに合わせて画面中央寄りから発射・描画されるようにオフセットを調整する
     */
    public static Location getMuzzleLocation(Player player, boolean isAds) {
        Location eyeLoc = player.getEyeLocation();
        Vector forward = eyeLoc.getDirection().clone().normalize();
        Vector up = new Vector(0, 1, 0);

        Vector right = forward.clone().crossProduct(up);
        if (right.lengthSquared() < 0.001) {
            double yaw = Math.toRadians(player.getLocation().getYaw() + 90);
            right = new Vector(Math.cos(yaw), 0, Math.sin(yaw));
        } else {
            right.normalize();
        }

        double rightOffset = isAds ? 0.04 : 0.35;
        double forwardOffset = isAds ? 0.85 : 0.80;
        double downOffset = isAds ? 0.14 : 0.25;

        return eyeLoc.clone()
                .add(right.clone().multiply(rightOffset))
                .add(forward.clone().multiply(forwardOffset))
                .subtract(0, downOffset, 0);
    }

    /**
     * 銃口位置でマズルフラッシュを表示する（旧互換オーバーロード）
     */
    public static void playMuzzleFlash(Location muzzleLocation, Logger logger) {
        playMuzzleFlash(muzzleLocation, null, logger);
    }

    /**
     * 銃種に応じたマズルフラッシュ・黒色火薬煙を表示する
     */
    public static void playMuzzleFlash(Location muzzleLocation, GunType gunType, Logger logger) {
        World world = muzzleLocation.getWorld();
        if (world == null) return;

        if (gunType == GunType.ENFIELD_M1861) {
            // M1861エンフィールド銃：発砲炎＋前装式らしい黒色火薬の白煙クラウド
            world.spawnParticle(Particle.FLAME, muzzleLocation, 6, 0.05, 0.05, 0.05, 0.03);
            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, muzzleLocation, 6, 0.14, 0.10, 0.14, 0.025);
            world.spawnParticle(Particle.CLOUD, muzzleLocation, 3, 0.10, 0.08, 0.10, 0.02);
        } else if (gunType == GunType.SNIPER) {
            world.spawnParticle(Particle.FLAME, muzzleLocation, 6, 0.04, 0.04, 0.04, 0.03);
            world.spawnParticle(Particle.CRIT, muzzleLocation, 4, 0.05, 0.05, 0.05, 0.05);
        } else {
            world.spawnParticle(Particle.FLAME, muzzleLocation, 4, 0.03, 0.03, 0.03, 0.02);
        }
    }

    /**
     * 弾道（軌跡）を描画する（旧互換オーバーロード）
     */
    public static void playBulletTrail(Location start, Location end) {
        playBulletTrail(start, end, null, false);
    }

    /**
     * 武器種・ADS状態に応じた弾道（軌跡）を描画する
     * 目の直前はスキップし、長射程でも上限点数で自動間引きすることで視界とネットワーク負荷を最適化する
     */
    public static void playBulletTrail(Location start, Location end, GunType gunType, boolean isAds) {
        World world = start.getWorld();
        if (world == null) return;

        double distance = start.distance(end);
        if (distance <= 0.1) return;

        Vector direction = end.toVector().subtract(start.toVector()).normalize();
        // ADS時は視界を塞がないよう目の直前1.2mをスキップ
        double startOffset = isAds ? 1.2 : 0.4;
        if (distance <= startOffset) return;

        Particle.DustOptions primaryDust;
        Particle.DustOptions accentDust;
        double accentChance;
        double baseStep;
        int maxPoints;

        if (gunType == GunType.SNIPER) {
            // スナイパー：白銀の高速貫通トレイル
            primaryDust = new Particle.DustOptions(Color.fromRGB(235, 245, 255), 0.6f);
            accentDust = new Particle.DustOptions(Color.fromRGB(140, 220, 255), 0.5f);
            accentChance = 0.25;
            baseStep = 0.7;
            maxPoints = 80;
        } else if (gunType == GunType.SHOTGUN) {
            // ショットガン：10ペレットでも視界と負荷を抑えた細め散弾トレイル
            primaryDust = new Particle.DustOptions(Color.fromRGB(195, 190, 175), 0.4f);
            accentDust = new Particle.DustOptions(Color.fromRGB(255, 190, 90), 0.35f);
            accentChance = 0.15;
            baseStep = 0.85;
            maxPoints = 28;
        } else if (gunType == GunType.ENFIELD_M1861) {
            // M1861エンフィールド銃：黒色火薬の太め白煙トレイル
            primaryDust = new Particle.DustOptions(Color.fromRGB(220, 220, 215), 1.15f);
            accentDust = new Particle.DustOptions(Color.fromRGB(175, 175, 170), 0.95f);
            accentChance = 0.35;
            baseStep = 0.65;
            maxPoints = 70;
        } else {
            // 拳銃・SMG：細く見やすい金〜白系の曳光弾トレイル
            primaryDust = new Particle.DustOptions(Color.fromRGB(255, 220, 130), 0.45f);
            accentDust = new Particle.DustOptions(Color.fromRGB(240, 240, 240), 0.4f);
            accentChance = 0.3;
            baseStep = 0.6;
            maxPoints = 60;
        }

        double step = calculateTrailStep(distance - startOffset, baseStep, maxPoints);
        for (double d = startOffset; d < distance; d += step) {
            Location point = start.clone().add(direction.clone().multiply(d));
            world.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, primaryDust);
            if (Math.random() < accentChance) {
                world.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, accentDust);
            }
            // M1861は発射直後の近距離にふわっとした白煙を追加
            if (gunType == GunType.ENFIELD_M1861 && d < 8.0 && Math.random() < 0.25) {
                world.spawnParticle(Particle.CLOUD, point, 1, 0.04, 0.04, 0.04, 0.005);
            }
        }
    }

    /**
     * ヒットエフェクト（ブロック指定なし時のフォールバック）
     */
    public static void playHitEffect(Location location) {
        if (location.getWorld() == null) return;
        location.getWorld().spawnParticle(
                Particle.CRIT,
                location,
                6,
                0.15, 0.15, 0.15,
                0.05
        );
    }

    /**
     * ブロック着弾時の破片パーティクル（Particle.BLOCK）と素材に応じた着弾音を再生する
     */
    public static void playBlockHitEffect(Location location, Block hitBlock) {
        World world = location.getWorld();
        if (world == null) return;

        if (hitBlock != null && !hitBlock.getType().isAir()) {
            world.spawnParticle(
                    Particle.BLOCK,
                    location,
                    8,
                    0.12, 0.12, 0.12,
                    0.08,
                    hitBlock.getBlockData()
            );
            world.spawnParticle(Particle.CRIT, location, 2, 0.08, 0.08, 0.08, 0.04);
            world.playSound(location, hitBlock.getBlockSoundGroup().getHitSound(), 0.6f, 1.2f);
        } else {
            playHitEffect(location);
        }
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
