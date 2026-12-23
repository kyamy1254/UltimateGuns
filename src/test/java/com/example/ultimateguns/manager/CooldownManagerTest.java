package com.example.ultimateguns.manager;

import com.example.ultimateguns.gun.GunType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CooldownManager の銃種別独立クールダウン管理の単体テスト
 */
class CooldownManagerTest {

    @Test
    @DisplayName("異なる銃種のクールダウンは互いに干渉せず独立して機能する")
    void cooldownsAreIndependentPerGunType() {
        CooldownManager manager = new CooldownManager();
        UUID playerId = UUID.randomUUID();

        manager.setCooldown(playerId, GunType.SNIPER, 20);

        assertTrue(manager.isOnCooldown(playerId, GunType.SNIPER));
        assertFalse(manager.isOnCooldown(playerId, GunType.PISTOL));
        assertTrue(manager.getRemainingMs(playerId, GunType.SNIPER) > 0);
        assertEquals(0L, manager.getRemainingMs(playerId, GunType.PISTOL));
    }

    @Test
    @DisplayName("特定銃種クリアおよびプレイヤー全クリアが正しく動作する")
    void clearingCooldownsWorksAsExpected() {
        CooldownManager manager = new CooldownManager();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        manager.setCooldown(p1, GunType.SNIPER, 40);
        manager.setCooldown(p1, GunType.PISTOL, 40);
        manager.setCooldown(p2, GunType.SMG, 40);

        // 特定銃種のみクリア
        manager.clearCooldown(p1, GunType.SNIPER);
        assertFalse(manager.isOnCooldown(p1, GunType.SNIPER));
        assertTrue(manager.isOnCooldown(p1, GunType.PISTOL));

        // プレイヤー単位でクリア
        manager.clearCooldown(p1);
        assertFalse(manager.isOnCooldown(p1, GunType.PISTOL));
        assertTrue(manager.isOnCooldown(p2, GunType.SMG));

        // 全クリア
        manager.clearAll();
        assertFalse(manager.isOnCooldown(p2, GunType.SMG));
    }
}
