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

    /** マズルフラッシュ・煙エフェクトの強さ段階 */
    public enum EffectLevel {
        NONE,
        LOW,
        NORMAL,
        HIGH
    }

    /** 他プレイヤー向けパーティクル配信の最大距離 (64ブロックの2乗) */
    private static final double PARTICLE_VIEW_DISTANCE_SQUARED = 64.0 * 64.0;

    /**
     * 設定文字列から EffectLevel を安全に解決する
     */
    public static EffectLevel parseEffectLevel(String raw, EffectLevel fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return EffectLevel.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    /**
     * 強さ段階に応じて基準粒子数をスケーリングする
     */
    public static int scaleParticleCount(int baseNormalCount, EffectLevel level) {
        if (baseNormalCount <= 0 || level == null || level == EffectLevel.NONE) {
            return 0;
        }
        return switch (level) {
            case NONE -> 0;
            case LOW -> Math.max(1, baseNormalCount / 4);
            case NORMAL -> baseNormalCount;
            case HIGH -> Math.max(baseNormalCount + 1, (int) Math.round(baseNormalCount * 1.5));
        };
    }

    /**
     * グローバル設定と ADS 本人視点上限のうち弱い方の強さ段階を返す
     */
    public static EffectLevel effectiveAdsSelfLevel(EffectLevel globalLevel, EffectLevel adsSelfCap) {
        EffectLevel g = globalLevel != null ? globalLevel : EffectLevel.NORMAL;
        EffectLevel c = adsSelfCap != null ? adsSelfCap : EffectLevel.LOW;
        return g.ordinal() <= c.ordinal() ? g : c;
    }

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
        playShootEffect(player, soundName, particleName, volume, pitch, isAds,
                EffectLevel.NORMAL, EffectLevel.LOW, logger);
    }

    /**
     * 発砲エフェクト（サウンド・設定パーティクル）を煙レベル設定・ADS状態に応じて再生する
     */
    public static void playShootEffect(
            Player player, String soundName, String particleName,
            float volume, float pitch, boolean isAds,
            EffectLevel smokeLevel, EffectLevel adsSelfCap, Logger logger) {

        Location loc = player.getEyeLocation();
        World world = player.getWorld();

        Sound sound = resolveSound(soundName);
        if (sound != null) {
            world.playSound(loc, sound, volume, pitch);
        } else if (logger != null) {
            logger.warning("不明なサウンド: " + soundName);
        }

        if (smokeLevel == EffectLevel.NONE) {
            return;
        }

        Particle particle = resolveParticle(particleName);
        if (particle != null && particle != Particle.FLAME) {
            Location muzzle = getMuzzleLocation(player, isAds);
            int worldDustCount = scaleParticleCount(3, smokeLevel);
            int worldOtherCount = scaleParticleCount(4, smokeLevel);
            double worldSpread = smokeLevel == EffectLevel.LOW ? 0.04 : (smokeLevel == EffectLevel.HIGH ? 0.11 : 0.08);

            if (isAds) {
                // ADS中：周囲の他プレイヤーにはグローバル設定どおり表示し、本人には上限キャップで控えめ表示
                EffectLevel selfLevel = effectiveAdsSelfLevel(smokeLevel, adsSelfCap);
                Location selfMuzzle = getAdsSelfMuzzleLocation(player, muzzle);
                if (particle == Particle.DUST) {
                    Particle.DustOptions dust = new Particle.DustOptions(Color.GRAY, smokeLevel == EffectLevel.LOW ? 0.65f : 1.0f);
                    if (worldDustCount > 0) {
                        spawnParticleForOthers(world, player, particle, muzzle, worldDustCount, 0.05, 0.05, 0.05, 0.01, dust);
                    }
                    int selfCount = scaleParticleCount(3, selfLevel);
                    if (selfCount > 0) {
                        Particle.DustOptions selfDust = new Particle.DustOptions(Color.GRAY, selfLevel == EffectLevel.LOW ? 0.5f : 0.9f);
                        player.spawnParticle(particle, selfMuzzle, selfCount, 0.02, 0.02, 0.02, 0.005, selfDust);
                    }
                } else {
                    if (worldOtherCount > 0) {
                        spawnParticleForOthers(world, player, particle, muzzle, worldOtherCount, worldSpread, worldSpread * 0.75, worldSpread, 0.02, null);
                    }
                    int selfCount = scaleParticleCount(4, selfLevel);
                    if (selfCount > 0) {
                        double selfSpread = selfLevel == EffectLevel.LOW ? 0.03 : 0.06;
                        player.spawnParticle(particle, selfMuzzle, selfCount, selfSpread, selfSpread * 0.7, selfSpread, 0.008);
                    }
                }
            } else {
                if (particle == Particle.DUST) {
                    if (worldDustCount > 0) {
                        world.spawnParticle(particle, muzzle, worldDustCount, 0.05, 0.05, 0.05, 0.01,
                                new Particle.DustOptions(Color.GRAY, smokeLevel == EffectLevel.LOW ? 0.65f : 1.0f));
                    }
                } else if (worldOtherCount > 0) {
                    world.spawnParticle(particle, muzzle, worldOtherCount, worldSpread, worldSpread * 0.75, worldSpread, 0.02);
                }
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
     * ADS中の本人視点向けに、照準直前を避けて少し前方・下寄りへ逃がしたマズル座標を返す
     */
    private static Location getAdsSelfMuzzleLocation(Player shooter, Location baseMuzzle) {
        Vector forward = shooter.getEyeLocation().getDirection().clone().normalize();
        return baseMuzzle.clone()
                .add(forward.multiply(0.30))
                .subtract(0, 0.05, 0);
    }

    /**
     * 指定プレイヤーを除く周囲のプレイヤーへパーティクルを送信する
     */
    private static <T> void spawnParticleForOthers(
            World world, Player excluded, Particle particle, Location location,
            int count, double offsetX, double offsetY, double offsetZ, double extra, T data) {
        for (Player viewer : world.getPlayers()) {
            if (viewer.equals(excluded)) continue;
            if (viewer.getLocation().distanceSquared(location) > PARTICLE_VIEW_DISTANCE_SQUARED) continue;
            if (data != null) {
                viewer.spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, extra, data);
            } else {
                viewer.spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, extra);
            }
        }
    }

    /**
     * 銃種・視点条件（ADS本人向け控えめ表示か）に応じたマズルフラッシュ炎粒子数を返す
     */
    public static int getMuzzleFlashFlameCount(GunType gunType, boolean adsSelfView) {
        if (adsSelfView) {
            return 1;
        }
        if (gunType == GunType.ENFIELD_M1861 || gunType == GunType.SNIPER) {
            return 6;
        }
        return 4;
    }

    /**
     * M1861等の黒色火薬煙粒子数を視点条件（ADS本人向け控えめ表示か）に応じて返す
     */
    public static int getMuzzleFlashSmokeCount(GunType gunType, boolean adsSelfView) {
        if (gunType != GunType.ENFIELD_M1861) {
            return 0;
        }
        return adsSelfView ? 1 : 6;
    }

    /**
     * 銃口位置でマズルフラッシュを表示する（旧互換オーバーロード）
     */
    public static void playMuzzleFlash(Location muzzleLocation, Logger logger) {
        playMuzzleFlash(null, muzzleLocation, null, false, logger);
    }

    /**
     * 銃種に応じたマズルフラッシュ・黒色火薬煙を表示する（旧互換オーバーロード）
     */
    public static void playMuzzleFlash(Location muzzleLocation, GunType gunType, Logger logger) {
        playMuzzleFlash(null, muzzleLocation, gunType, false, logger);
    }

    /**
     * 銃種・ADS状態に応じたマズルフラッシュ・黒色火薬煙を表示する（デフォルト強さオーバーロード）
     */
    public static void playMuzzleFlash(Player shooter, Location muzzleLocation, GunType gunType, boolean isAds, Logger logger) {
        playMuzzleFlash(shooter, muzzleLocation, gunType, isAds,
                EffectLevel.NORMAL, EffectLevel.NORMAL, EffectLevel.LOW, logger);
    }

    /**
     * 銃種・ADS状態・強さ設定（フラッシュ／煙／ADS本人上限）に応じたマズルフラッシュと銃煙を表示する
     */
    public static void playMuzzleFlash(
            Player shooter, Location muzzleLocation, GunType gunType, boolean isAds,
            EffectLevel flashLevel, EffectLevel smokeLevel, EffectLevel adsSelfCap, Logger logger) {
        World world = muzzleLocation.getWorld();
        if (world == null) return;
        if (flashLevel == EffectLevel.NONE && smokeLevel == EffectLevel.NONE) {
            return;
        }

        int baseFlame = getMuzzleFlashFlameCount(gunType, false);
        int baseSmoke = getMuzzleFlashSmokeCount(gunType, false);
        int worldFlame = scaleParticleCount(baseFlame, flashLevel);
        int worldCrit = gunType == GunType.SNIPER ? scaleParticleCount(4, flashLevel) : 0;
        int worldCampSmoke = scaleParticleCount(baseSmoke, smokeLevel);
        int worldCloud = gunType == GunType.ENFIELD_M1861 ? scaleParticleCount(3, smokeLevel) : 0;
        double flameSpread = flashLevel == EffectLevel.LOW ? 0.015 : (flashLevel == EffectLevel.HIGH ? 0.06 : 0.035);
        double smokeSpread = smokeLevel == EffectLevel.LOW ? 0.05 : (smokeLevel == EffectLevel.HIGH ? 0.18 : 0.12);

        if (!isAds || shooter == null) {
            if (worldFlame > 0) {
                world.spawnParticle(Particle.FLAME, muzzleLocation, worldFlame, flameSpread, flameSpread, flameSpread, 0.025);
            }
            if (worldCrit > 0) {
                world.spawnParticle(Particle.CRIT, muzzleLocation, worldCrit, 0.05, 0.05, 0.05, 0.05);
            }
            if (worldCampSmoke > 0) {
                world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, muzzleLocation, worldCampSmoke, smokeSpread, smokeSpread * 0.75, smokeSpread, 0.025);
            }
            if (worldCloud > 0) {
                world.spawnParticle(Particle.CLOUD, muzzleLocation, worldCloud, smokeSpread * 0.8, smokeSpread * 0.65, smokeSpread * 0.8, 0.02);
            }
            return;
        }

        // ADS中：周囲の他プレイヤーにはグローバル設定に応じたフル演出を送信
        if (worldFlame > 0) {
            spawnParticleForOthers(world, shooter, Particle.FLAME, muzzleLocation, worldFlame, flameSpread, flameSpread, flameSpread, 0.025, null);
        }
        if (worldCrit > 0) {
            spawnParticleForOthers(world, shooter, Particle.CRIT, muzzleLocation, worldCrit, 0.05, 0.05, 0.05, 0.05, null);
        }
        if (worldCampSmoke > 0) {
            spawnParticleForOthers(world, shooter, Particle.CAMPFIRE_COSY_SMOKE, muzzleLocation, worldCampSmoke, smokeSpread, smokeSpread * 0.75, smokeSpread, 0.025, null);
        }
        if (worldCloud > 0) {
            spawnParticleForOthers(world, shooter, Particle.CLOUD, muzzleLocation, worldCloud, smokeSpread * 0.8, smokeSpread * 0.65, smokeSpread * 0.8, 0.02, null);
        }

        // ADS中の本人視点：ads-self-muzzle-level を上限として視界を遮らない控えめ表示（NONEなら完全非表示）
        EffectLevel selfFlashLevel = effectiveAdsSelfLevel(flashLevel, adsSelfCap);
        EffectLevel selfSmokeLevel = effectiveAdsSelfLevel(smokeLevel, adsSelfCap);
        Location selfMuzzle = getAdsSelfMuzzleLocation(shooter, muzzleLocation);

        int selfFlame = scaleParticleCount(baseFlame, selfFlashLevel);
        if (selfFlame > 0) {
            double sSpread = selfFlashLevel == EffectLevel.LOW ? 0.01 : 0.03;
            shooter.spawnParticle(Particle.FLAME, selfMuzzle, selfFlame, sSpread, sSpread, sSpread, 0.008);
        }
        if (gunType == GunType.SNIPER) {
            int selfCrit = scaleParticleCount(4, selfFlashLevel);
            if (selfCrit > 0) {
                shooter.spawnParticle(Particle.CRIT, selfMuzzle, selfCrit, 0.02, 0.02, 0.02, 0.02);
            }
        }
        if (gunType == GunType.ENFIELD_M1861) {
            int selfSmoke = scaleParticleCount(baseSmoke, selfSmokeLevel);
            if (selfSmoke > 0) {
                double sSmokeSpread = selfSmokeLevel == EffectLevel.LOW ? 0.04 : 0.10;
                shooter.spawnParticle(Particle.SMOKE, selfMuzzle, Math.max(1, selfSmoke), sSmokeSpread, sSmokeSpread * 0.7, sSmokeSpread, 0.012);
                shooter.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, selfMuzzle, selfSmoke, sSmokeSpread, sSmokeSpread * 0.6, sSmokeSpread, 0.01);
            }
        }
    }

    /**
     * 弾道（軌跡）を描画する（旧互換オーバーロード）
     */
    public static void playBulletTrail(Location start, Location end) {
        playBulletTrail(start, end, null, false);
    }

    /**
     * 武器種・ADS状態に応じた弾道（軌跡）を描画する（標準煙設定オーバーロード）
     */
    public static void playBulletTrail(Location start, Location end, GunType gunType, boolean isAds) {
        playBulletTrail(start, end, gunType, isAds, EffectLevel.NORMAL);
    }

    /**
     * 武器種・ADS状態・煙強さ設定に応じた弾道（軌跡）を描画する
     * 目の直前はスキップし、長射程でも上限点数で自動間引きすることで視界とネットワーク負荷を最適化する
     */
    public static void playBulletTrail(Location start, Location end, GunType gunType, boolean isAds, EffectLevel smokeLevel) {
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

        double cloudChance = switch (smokeLevel != null ? smokeLevel : EffectLevel.NORMAL) {
            case NONE -> 0.0;
            case LOW -> 0.10;
            case NORMAL -> 0.25;
            case HIGH -> 0.45;
        };

        double step = calculateTrailStep(distance - startOffset, baseStep, maxPoints);
        for (double d = startOffset; d < distance; d += step) {
            Location point = start.clone().add(direction.clone().multiply(d));
            world.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, primaryDust);
            if (Math.random() < accentChance) {
                world.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, accentDust);
            }
            // M1861は煙レベルに応じて発射直後の近距離にふわっとした白煙を追加
            if (gunType == GunType.ENFIELD_M1861 && cloudChance > 0.0 && d < 8.0 && Math.random() < cloudChance) {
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
