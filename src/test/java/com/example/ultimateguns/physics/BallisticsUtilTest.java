package com.example.ultimateguns.physics;

import com.example.ultimateguns.gun.GunType;
import org.bukkit.Material;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BallisticsUtil の対物ライフル木材貫通判定・ダメージ減衰の単体テスト
 */
class BallisticsUtilTest {

    @Test
    @DisplayName("木材貫通は対物ライフル(SNIPER)のみ有効になっている")
    void onlySniperCanPenetrateWood() {
        assertTrue(BallisticsUtil.canPenetrateWood(GunType.SNIPER));
        assertFalse(BallisticsUtil.canPenetrateWood(GunType.PISTOL));
        assertFalse(BallisticsUtil.canPenetrateWood(GunType.SHOTGUN));
        assertFalse(BallisticsUtil.canPenetrateWood(GunType.SMG));
        assertFalse(BallisticsUtil.canPenetrateWood(GunType.ENFIELD_M1861));
        assertFalse(BallisticsUtil.canPenetrateWood(GunType.RPG7));
        assertFalse(BallisticsUtil.canPenetrateWood(GunType.GRENADE_LAUNCHER));
        assertFalse(BallisticsUtil.canPenetrateWood(null));
    }

    @Test
    @DisplayName("各種木材・原木・木製建具・木製収納が貫通対象と判定され、石・鉄・葉は除外される")
    void woodMaterialClassificationIsAccurate() {
        // 貫通対象（木材類）
        assertTrue(BallisticsUtil.isWoodMaterial(Material.OAK_PLANKS));
        assertTrue(BallisticsUtil.isWoodMaterial(Material.STRIPPED_DARK_OAK_LOG));
        assertTrue(BallisticsUtil.isWoodMaterial(Material.SPRUCE_DOOR));
        assertTrue(BallisticsUtil.isWoodMaterial(Material.BIRCH_TRAPDOOR));
        assertTrue(BallisticsUtil.isWoodMaterial(Material.CHERRY_FENCE));
        assertTrue(BallisticsUtil.isWoodMaterial(Material.BAMBOO_MOSAIC_STAIRS));
        assertTrue(BallisticsUtil.isWoodMaterial(Material.CRIMSON_STEM));
        assertTrue(BallisticsUtil.isWoodMaterial(Material.WARPED_HYPHAE));
        assertTrue(BallisticsUtil.isWoodMaterial(Material.CHEST));
        assertTrue(BallisticsUtil.isWoodMaterial(Material.BARREL));
        assertTrue(BallisticsUtil.isWoodMaterial(Material.BOOKSHELF));
        assertTrue(BallisticsUtil.isWoodMaterial(Material.CRAFTING_TABLE));

        // 貫通対象外（石・金属・葉・苗木・ガラス等）
        assertFalse(BallisticsUtil.isWoodMaterial(Material.STONE));
        assertFalse(BallisticsUtil.isWoodMaterial(Material.IRON_DOOR));
        assertFalse(BallisticsUtil.isWoodMaterial(Material.IRON_TRAPDOOR));
        assertFalse(BallisticsUtil.isWoodMaterial(Material.IRON_BLOCK));
        assertFalse(BallisticsUtil.isWoodMaterial(Material.NETHER_BRICK_FENCE));
        assertFalse(BallisticsUtil.isWoodMaterial(Material.OAK_LEAVES));
        assertFalse(BallisticsUtil.isWoodMaterial(Material.OAK_SAPLING));
        assertFalse(BallisticsUtil.isWoodMaterial(Material.OBSIDIAN));
        assertFalse(BallisticsUtil.isWoodMaterial(Material.GLASS));
        assertFalse(BallisticsUtil.isWoodMaterial(Material.AIR));
        assertFalse(BallisticsUtil.isWoodMaterial(null));
    }

    @Test
    @DisplayName("木材貫通回数に応じてダメージが段階的に減衰する")
    void penetratedDamageScalesByWoodBlocksPierced() {
        assertEquals(10.0, BallisticsUtil.calculatePenetratedDamage(10.0, 0), 1e-6);
        assertEquals(8.5, BallisticsUtil.calculatePenetratedDamage(10.0, 1), 1e-6);
        assertEquals(7.225, BallisticsUtil.calculatePenetratedDamage(10.0, 2), 1e-6);
        assertEquals(6.14125, BallisticsUtil.calculatePenetratedDamage(10.0, 3), 1e-6);
    }
}
