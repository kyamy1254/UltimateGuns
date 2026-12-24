package com.example.ultimateguns.manager;

import com.example.ultimateguns.gun.GunType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * HudManager の進捗バー・HUDフォーマットおよび AdsManager のズーム倍率計算の単体テスト
 */
class HudManagerTest {

    @Test
    @DisplayName("プログレスバーが0%・50%・100%・範囲外値に対して | 形式で正しく描画される")
    void progressBarFormatsAndClampsCorrectly() {
        assertEquals("&e&7||||||||||", HudManager.buildProgressBar(0.0, 10));
        assertEquals("&e|||||&7|||||", HudManager.buildProgressBar(0.5, 10));
        assertEquals("&e||||||||||&7", HudManager.buildProgressBar(1.0, 10));
        // 範囲外やNaNのクランプ確認
        assertEquals("&e&7|||||", HudManager.buildProgressBar(-0.5, 5));
        assertEquals("&e|||||&7", HudManager.buildProgressBar(2.0, 5));
        assertEquals("&e&7|||||", HudManager.buildProgressBar(Double.NaN, 5));
    }

    @Test
    @DisplayName("通常リロードHUDと単発装填HUDの文字列が正しく生成される")
    void reloadHudFormatsContainExpectedIndicators() {
        String magHud = HudManager.formatMagazineReloadHud(0.4, 1.25);
        assertTrue(magHud.contains("リロード中"));
        assertTrue(magHud.contains("1.3秒") || magHud.contains("1.2秒"));

        String incHud = HudManager.formatIncrementalReloadHud(3, 6);
        assertTrue(incHud.contains("装填中"));
        assertTrue(incHud.contains("3"));
        assertTrue(incHud.contains("6"));
        assertTrue(incHud.contains("右クリックで即射撃"));
    }

    @Test
    @DisplayName("ADSズームレベルからTransient AttributeModifier倍率が安全に算出される")
    void adsZoomModifierAmountCalculation() {
        assertEquals(0.0, AdsManager.calculateZoomModifierAmount(0), 1e-6);
        assertEquals(0.0, AdsManager.calculateZoomModifierAmount(-2), 1e-6);
        assertEquals(-0.15, AdsManager.calculateZoomModifierAmount(1), 1e-6);
        assertEquals(-0.60, AdsManager.calculateZoomModifierAmount(4), 1e-6);
        assertEquals(-0.75, AdsManager.calculateZoomModifierAmount(5), 1e-6);
        // 上限クランプ検証
        assertEquals(-0.75, AdsManager.calculateZoomModifierAmount(10), 1e-6);
    }

    @Test
    @DisplayName("ADS専用一人称中央構えモデルの対応銃種判定が正しく動作する")
    void adsPoseSupportMatchesConfiguredWeapons() {
        assertTrue(AdsManager.hasAdsPose(GunType.PISTOL));
        assertTrue(AdsManager.hasAdsPose(GunType.SHOTGUN));
        assertTrue(AdsManager.hasAdsPose(GunType.SNIPER));
        assertTrue(AdsManager.hasAdsPose(GunType.SMG));
        assertTrue(AdsManager.hasAdsPose(GunType.GRENADE_LAUNCHER));
        assertTrue(AdsManager.hasAdsPose(GunType.ENFIELD_M1861));
        assertFalse(AdsManager.hasAdsPose(GunType.RPG7));
        assertFalse(AdsManager.hasAdsPose(null));
    }
}
