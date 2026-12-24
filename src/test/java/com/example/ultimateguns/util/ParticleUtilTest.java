package com.example.ultimateguns.util;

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
}
