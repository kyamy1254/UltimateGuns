package com.example.ultimateguns.physics;

import org.bukkit.util.Vector;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ShotgunPolarDispersion の幾何学配置および距離減衰計算の単体テスト
 */
class ShotgunPolarDispersionTest {

    @Test
    @DisplayName("距離減衰が無効の場合は距離に関係なく基本ダメージが返る")
    void falloffDisabledReturnsBaseDamage() {
        assertEquals(10.0, ShotgunPolarDispersion.calculateFalloffDamage(10.0, 50.0, 50.0, false, 0.5), 1e-6);
        assertEquals(10.0, ShotgunPolarDispersion.calculateFalloffDamage(10.0, 0.0, 50.0, false, 0.8), 1e-6);
    }

    @Test
    @DisplayName("距離減衰が有効な場合は境界値と下限1.0が正しく適用される")
    void falloffEnabledRespectsBoundsAndMinimum() {
        // 距離0mでは減衰なし
        assertEquals(10.0, ShotgunPolarDispersion.calculateFalloffDamage(10.0, 0.0, 100.0, true, 0.5), 1e-6);
        // 射程の半分・減衰率0.5 -> 7.5ダメージ
        assertEquals(7.5, ShotgunPolarDispersion.calculateFalloffDamage(10.0, 50.0, 100.0, true, 0.5), 1e-6);
        // 射程外（距離超過）は比率1.0でクランプ -> 5.0ダメージ
        assertEquals(5.0, ShotgunPolarDispersion.calculateFalloffDamage(10.0, 150.0, 100.0, true, 0.5), 1e-6);
        // 減衰率1.0・最大射程でも最低保証ダメージ1.0を下回らない
        assertEquals(1.0, ShotgunPolarDispersion.calculateFalloffDamage(10.0, 100.0, 100.0, true, 1.0), 1e-6);
    }

    @Test
    @DisplayName("正規直交基底ベクトルは水平・真上・真下の全方向でNaNにならない")
    void basisComputationHandlesVerticalLookSafely() {
        Vector[] vectors = {
                new Vector(0, 0, 1),     // 水平
                new Vector(0, 1, 0),     // 真上 (pitch = -90)
                new Vector(0, -1, 0),    // 真下 (pitch = 90)
                new Vector(0, 0.9999, 0.01).normalize() // 真上付近
        };

        for (Vector forward : vectors) {
            Vector[] basis = ShotgunPolarDispersion.computeBasis(forward);
            Vector right = basis[0];
            Vector up = basis[1];

            assertFalse(Double.isNaN(right.getX()) || Double.isNaN(right.getY()) || Double.isNaN(right.getZ()));
            assertFalse(Double.isNaN(up.getX()) || Double.isNaN(up.getY()) || Double.isNaN(up.getZ()));
            assertEquals(1.0, right.length(), 1e-6);
            assertEquals(1.0, up.length(), 1e-6);
            // 直交性の検証
            assertEquals(0.0, forward.dot(right), 1e-6);
            assertEquals(0.0, forward.dot(up), 1e-6);
            assertEquals(0.0, right.dot(up), 1e-6);
        }
    }

    @Test
    @DisplayName("中心ペレットは視線方向と一致し、外側ペレットは正規化され最大拡散範囲内に収まる")
    void pelletDirectionsAreNormalizedAndCentered() {
        Vector forward = new Vector(0, 0, 1);
        Vector[] basis = ShotgunPolarDispersion.computeBasis(forward);
        double spread = 0.08;
        int totalPellets = 10;

        Vector center = ShotgunPolarDispersion.computePelletDirection(forward, basis[0], basis[1], 0, totalPellets, spread);
        assertEquals(0.0, center.distance(forward), 1e-6);

        for (int i = 1; i < totalPellets; i++) {
            Vector dir = ShotgunPolarDispersion.computePelletDirection(forward, basis[0], basis[1], i, totalPellets, spread);
            assertEquals(1.0, dir.length(), 1e-6);
            double lateralOffset = Math.hypot(dir.getX(), dir.getY());
            assertTrue(lateralOffset > 0.0 && lateralOffset <= spread + 1e-6);
        }
    }
}
