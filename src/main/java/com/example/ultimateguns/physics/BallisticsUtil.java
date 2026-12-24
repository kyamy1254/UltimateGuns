package com.example.ultimateguns.physics;

import com.example.ultimateguns.gun.GunType;
import org.bukkit.Material;

import java.util.List;
import java.util.Set;

/**
 * 弾道貫通（対物ライフルの木材類貫通など）の判定・ダメージ減衰ユーティリティ
 */
public final class BallisticsUtil {

    /** 対物ライフル（スナイパー）が1射撃で貫通できる木材ブロックの最大数 */
    public static final int SNIPER_MAX_WOOD_PENETRATIONS = 3;
    /** 木材1ブロック貫通ごとのダメージ維持率（85%） */
    public static final double WOOD_PENETRATION_DAMAGE_RETENTION = 0.85;

    /** 樹種プレフィックス（板材・原木・階段・ハーフ・ドア・トラップドア・フェンス・看板等を網羅） */
    private static final List<String> WOOD_SPECIES_PREFIXES = List.of(
            "OAK_", "SPRUCE_", "BIRCH_", "JUNGLE_", "ACACIA_", "DARK_OAK_",
            "MANGROVE_", "CHERRY_", "PALE_OAK_", "BAMBOO_", "CRIMSON_", "WARPED_"
    );

    /** 樹種プレフィックスを持たない木製ブロック群 */
    private static final Set<String> EXTRA_WOOD_BLOCKS = Set.of(
            "CRAFTING_TABLE",
            "BOOKSHELF",
            "CHISELED_BOOKSHELF",
            "BARREL",
            "CHEST",
            "TRAPPED_CHEST",
            "LOOM",
            "COMPOSTER",
            "BEEHIVE",
            "BEE_NEST",
            "JUKEBOX",
            "NOTE_BLOCK",
            "LECTERN",
            "FLETCHING_TABLE",
            "CARTOGRAPHY_TABLE",
            "SMITHING_TABLE",
            "SCAFFOLDING",
            "LADDER",
            "CAMPFIRE",
            "SOUL_CAMPFIRE"
    );

    private BallisticsUtil() {}

    /**
     * 指定銃種が木材類を貫通できるか（対物ライフル＝スナイパーのみtrue）
     */
    public static boolean canPenetrateWood(GunType gunType) {
        return gunType == GunType.SNIPER;
    }

    /** 樹種プレフィックスに続いて木材ブロックを構成するサフィックス一覧 */
    private static final List<String> WOOD_BLOCK_SUFFIXES = List.of(
            "PLANKS", "LOG", "WOOD", "STEM", "HYPHAE", "BLOCK",
            "SLAB", "STAIRS", "FENCE", "FENCE_GATE", "DOOR", "TRAPDOOR",
            "SIGN", "WALL_SIGN", "HANGING_SIGN", "WALL_HANGING_SIGN",
            "PRESSURE_PLATE", "BUTTON", "MOSAIC", "MOSAIC_SLAB", "MOSAIC_STAIRS",
            "SHELF"
    );

    /**
     * 指定マテリアルが対物ライフルで貫通可能な木材類ブロックかどうかを判定する
     * Paper 26.2 の RegistryAccess に依存せず Material 名ベースで安全・厳密に判定する
     */
    public static boolean isWoodMaterial(Material material) {
        if (material == null) {
            return false;
        }
        return isWoodMaterialName(material.name());
    }

    /**
     * マテリアル名文字列が対物ライフルで貫通可能な木材類ブロックかどうかを判定する
     */
    public static boolean isWoodMaterialName(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        if (EXTRA_WOOD_BLOCKS.contains(name)) {
            return true;
        }

        String normalized = name.startsWith("STRIPPED_") ? name.substring("STRIPPED_".length()) : name;
        for (String prefix : WOOD_SPECIES_PREFIXES) {
            if (normalized.startsWith(prefix)) {
                String suffix = normalized.substring(prefix.length());
                return WOOD_BLOCK_SUFFIXES.contains(suffix);
            }
        }
        return false;
    }

    /**
     * 木材貫通回数に応じたダメージ減衰を計算する
     * @param baseDamage 貫通前のダメージ
     * @param penetratedBlocks 貫通した木材ブロック数 (0以上)
     * @return 減衰後のダメージ
     */
    public static double calculatePenetratedDamage(double baseDamage, int penetratedBlocks) {
        if (penetratedBlocks <= 0) {
            return baseDamage;
        }
        return baseDamage * Math.pow(WOOD_PENETRATION_DAMAGE_RETENTION, penetratedBlocks);
    }
}
