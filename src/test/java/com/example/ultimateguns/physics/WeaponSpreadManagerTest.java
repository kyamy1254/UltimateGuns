package com.example.ultimateguns.physics;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * WeaponSpreadManager の ADS 精度向上および移動・視点ペナルティ計算の単体テスト
 */
class WeaponSpreadManagerTest {

    @Test
    @DisplayName("静止状態でもADS(Shift)時は腰撃ちより基礎ブレが確実に小さくなる")
    void adsTightensBaseSpreadEvenWhenStandingStill() {
        double hipStanding = WeaponSpreadManager.computeSpread(
                0.05, false, false, false, true, 0.0,
                3.0, 5.5, 1.2, 8.0, 0.35, 0.5
        );
        double adsStanding = WeaponSpreadManager.computeSpread(
                0.05, true, false, false, true, 0.0,
                3.0, 5.5, 1.2, 8.0, 0.35, 0.5
        );

        assertEquals(0.05, hipStanding, 1e-6);
        assertEquals(0.0175, adsStanding, 1e-6);
        assertTrue(adsStanding < hipStanding);
    }

    @Test
    @DisplayName("ADS中はスニーク歩行ペナルティが免除され、視点移動ブレも軽減される")
    void adsNegatesMovePenaltyAndReducesLookPenalty() {
        double hipMovingLooking = WeaponSpreadManager.computeSpread(
                0.04, false, true, false, true, 4.0,
                2.0, 4.0, 0.8, 6.0, 0.35, 0.5
        );
        double adsMovingLooking = WeaponSpreadManager.computeSpread(
                0.04, true, true, false, true, 4.0,
                2.0, 4.0, 0.8, 6.0, 0.35, 0.5
        );

        // 腰撃ち歩行+視点移動: 0.04 + (2.0 + 0.8) * 0.01 = 0.068
        assertEquals(0.068, hipMovingLooking, 1e-6);
        // ADSスニーク歩行+視点移動: 0.04*0.35 + (0.8*0.5)*0.01 = 0.014 + 0.004 = 0.018
        assertEquals(0.018, adsMovingLooking, 1e-6);
        assertTrue(adsMovingLooking < hipMovingLooking);
    }

    @Test
    @DisplayName("空中ジャンプペナルティと下限クランプ(0.0001)が正しく機能する")
    void jumpPenaltyAndMinimumClampWork() {
        double airborne = WeaponSpreadManager.computeSpread(
                0.01, false, false, false, false, 0.0,
                2.0, 4.0, 1.0, 8.0, 0.35, 0.5
        );
        assertEquals(0.09, airborne, 1e-6);

        double zeroSpreadAds = WeaponSpreadManager.computeSpread(
                0.0, true, false, false, true, 0.0,
                0.0, 0.0, 0.0, 0.0, 0.0, 0.0
        );
        assertEquals(0.0001, zeroSpreadAds, 1e-9);
    }
}
