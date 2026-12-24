package com.example.ultimateguns.util;

import com.example.ultimateguns.gun.GunType;
import org.bukkit.Particle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ParticleUtil のサウンド・パーティクル名正規化の単体テスト
 */
class ParticleUtilTest {

    @Test
    @DisplayName("サウンド名の正規化でNamespacedKey形式・Enum形式の両方を扱える")
    void normalizeSoundKeyHandlesMultipleFormats() {
        assertNull(ParticleUtil.normalizeSoundKey(null));
        assertNull(ParticleUtil.normalizeSoundKey("   "));
        assertEquals("minecraft:entity.firework_rocket.blast",
                ParticleUtil.normalizeSoundKey("minecraft:entity.firework_rocket.blast"));
        assertEquals("minecraft:entity.firework_rocket.blast",
                ParticleUtil.normalizeSoundKey("entity.firework_rocket.blast"));
        assertEquals("minecraft:entity.generic.explode",
                ParticleUtil.normalizeSoundKey("ENTITY_GENERIC_EXPLODE"));
    }

    @Test
    @DisplayName("パーティクル名の正規化で旧名から現行名へのマッピングが行われる")
    void normalizeParticleNameMapsLegacyNames() {
        assertNull(ParticleUtil.normalizeParticleName(null));
        assertNull(ParticleUtil.normalizeParticleName(" "));
        assertEquals("LARGE_SMOKE", ParticleUtil.normalizeParticleName("SMOKE_LARGE"));
        assertEquals("SMOKE", ParticleUtil.normalizeParticleName("smoke_normal"));
        assertEquals("EXPLOSION_EMITTER", ParticleUtil.normalizeParticleName("EXPLOSION_HUGE"));
        assertEquals("DUST", ParticleUtil.normalizeParticleName("REDSTONE"));
        assertEquals("CAMPFIRE_COSY_SMOKE", ParticleUtil.normalizeParticleName("minecraft:campfire.cosy.smoke"));
    }

    @Test
    @DisplayName("弾道ステップ計算が長射程時に最大点数で安全に間引きされる")
    void calculateTrailStepCapsLongDistancePoints() {
        // 近〜中距離は基準間隔をそのまま維持
        assertEquals(0.8, ParticleUtil.calculateTrailStep(20.0, 0.8, 60), 1e-6);
        // 長射程（160m / 上限80点）は 2.0m 間隔へ自動間引き
        assertEquals(2.0, ParticleUtil.calculateTrailStep(160.0, 0.7, 80), 1e-6);
        // 0以下や不正パラメータへの安全ガード
        assertEquals(0.8, ParticleUtil.calculateTrailStep(0.0, 0.8, 60), 1e-6);
        assertEquals(0.2, ParticleUtil.calculateTrailStep(-5.0, 0.05, 0), 1e-6);
    }

    @Test
    @DisplayName("ADS中の本人視点マズルフラッシュ粒子数が通常・他プレイヤー視点より控えめに抑えられる")
    void adsSelfViewMuzzleFlashCountsAreReduced() {
        // 従来（腰撃ち・他プレイヤー視点）
        assertEquals(4, ParticleUtil.getMuzzleFlashFlameCount(GunType.PISTOL, false));
        assertEquals(6, ParticleUtil.getMuzzleFlashFlameCount(GunType.SNIPER, false));
        assertEquals(6, ParticleUtil.getMuzzleFlashFlameCount(GunType.ENFIELD_M1861, false));
        assertEquals(6, ParticleUtil.getMuzzleFlashSmokeCount(GunType.ENFIELD_M1861, false));
        assertEquals(0, ParticleUtil.getMuzzleFlashSmokeCount(GunType.SMG, false));

        // ADS中の本人視点（控えめ）
        assertEquals(1, ParticleUtil.getMuzzleFlashFlameCount(GunType.PISTOL, true));
        assertEquals(1, ParticleUtil.getMuzzleFlashFlameCount(GunType.SNIPER, true));
        assertEquals(1, ParticleUtil.getMuzzleFlashFlameCount(GunType.ENFIELD_M1861, true));
        assertEquals(1, ParticleUtil.getMuzzleFlashSmokeCount(GunType.ENFIELD_M1861, true));
        assertTrue(ParticleUtil.getMuzzleFlashFlameCount(GunType.SMG, true)
                < ParticleUtil.getMuzzleFlashFlameCount(GunType.SMG, false));
    }

    @Test
    @DisplayName("マズルフラッシュ・煙の強さ設定(NONE/LOW/NORMAL/HIGH)とADS本人上限が正しく計算される")
    void effectLevelScalingAndAdsCapWorkCorrectly() {
        assertEquals(ParticleUtil.EffectLevel.NONE, ParticleUtil.parseEffectLevel("none", ParticleUtil.EffectLevel.NORMAL));
        assertEquals(ParticleUtil.EffectLevel.HIGH, ParticleUtil.parseEffectLevel("HIGH", ParticleUtil.EffectLevel.NORMAL));
        assertEquals(ParticleUtil.EffectLevel.LOW, ParticleUtil.parseEffectLevel("invalid", ParticleUtil.EffectLevel.LOW));

        assertEquals(0, ParticleUtil.scaleParticleCount(6, ParticleUtil.EffectLevel.NONE));
        assertEquals(1, ParticleUtil.scaleParticleCount(6, ParticleUtil.EffectLevel.LOW));
        assertEquals(6, ParticleUtil.scaleParticleCount(6, ParticleUtil.EffectLevel.NORMAL));
        assertEquals(9, ParticleUtil.scaleParticleCount(6, ParticleUtil.EffectLevel.HIGH));

        // グローバルと ADS 本人上限の弱い方が選ばれる
        assertEquals(ParticleUtil.EffectLevel.NONE,
                ParticleUtil.effectiveAdsSelfLevel(ParticleUtil.EffectLevel.NONE, ParticleUtil.EffectLevel.LOW));
        assertEquals(ParticleUtil.EffectLevel.NONE,
                ParticleUtil.effectiveAdsSelfLevel(ParticleUtil.EffectLevel.NORMAL, ParticleUtil.EffectLevel.NONE));
        assertEquals(ParticleUtil.EffectLevel.LOW,
                ParticleUtil.effectiveAdsSelfLevel(ParticleUtil.EffectLevel.HIGH, ParticleUtil.EffectLevel.LOW));
    }

    @Test
    @DisplayName("煙パーティクル判定と上向き上昇速度が正しく設定されている")
    void smokeParticleDetectionAndRiseVelocity() {
        assertTrue(ParticleUtil.isSmokeParticle(Particle.CAMPFIRE_COSY_SMOKE));
        assertTrue(ParticleUtil.isSmokeParticle(Particle.SMOKE));
        assertTrue(ParticleUtil.isSmokeParticle(Particle.CLOUD));
        assertFalse(ParticleUtil.isSmokeParticle(Particle.CRIT));
        assertFalse(ParticleUtil.isSmokeParticle(Particle.SMALL_FLAME));

        assertTrue(ParticleUtil.getSmokeRiseVelocityY(Particle.CAMPFIRE_COSY_SMOKE) > 0.12);
        assertTrue(ParticleUtil.getSmokeRiseVelocityY(Particle.SMOKE) > 0.10);
        assertTrue(ParticleUtil.getSmokeRiseVelocityY(Particle.CLOUD) > 0.10);
    }
}
