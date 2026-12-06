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
}
