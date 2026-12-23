package com.example.ultimateguns.gun;

import com.example.ultimateguns.UltimateGuns;
import org.bukkit.configuration.ConfigurationSection;

import java.util.EnumMap;
import java.util.Map;
import java.util.logging.Logger;

/**
 * 銃の設定データを config.yml から読み込み・管理するクラス
 */
public class GunManager {

    private final UltimateGuns plugin;
    private final Logger logger;
    private final Map<GunType, GunData> gunDataMap = new EnumMap<>(GunType.class);

    public GunManager(UltimateGuns plugin) {
        this.plugin = plugin;
        this.logger = plugin.getLogger();
        loadGuns();
    }

    /**
     * config.yml から全銃データを読み込む（異常値バリデーション付き）
     */
    public void loadGuns() {
        gunDataMap.clear();
        ConfigurationSection gunsSection = plugin.getConfig().getConfigurationSection("guns");
        if (gunsSection == null) {
            logger.warning("config.yml に 'guns' セクションが見つかりません");
            return;
        }

        for (GunType type : GunType.values()) {
            ConfigurationSection section = gunsSection.getConfigurationSection(type.getConfigKey());
            if (section == null) {
                logger.warning("銃の設定が見つかりません: " + type.getConfigKey());
                continue;
            }

            // 弾薬タイプの解決
            AmmoType ammoType = AmmoType.fromConfigKey(section.getString("ammo-type", "PISTOL_AMMO"));
            if (ammoType == null) {
                logger.warning("不明な弾薬タイプ: " + section.getString("ammo-type") + " (銃: " + type.getConfigKey() + ")");
                ammoType = AmmoType.PISTOL_AMMO;
            }

            // 数値バリデーション（ゼロ除算や不正値によるクラッシュを防止）
            double damage = clampDouble(section.getDouble("damage", 5.0), 0.0, 10000.0, "damage", type);
            int cooldownTicks = clampInt(section.getInt("cooldown-ticks", 20), 1, 20 * 60, "cooldown-ticks", type);
            double range = clampDouble(section.getDouble("range", 30.0), 1.0, 512.0, "range", type);
            int ammoPerShot = clampInt(section.getInt("ammo-per-shot", 1), 1, 64, "ammo-per-shot", type);
            int magazineSize = clampInt(section.getInt("magazine-size", 10), 1, 999, "magazine-size", type);
            int reloadTicks = clampInt(section.getInt("reload-ticks", 40), 1, 20 * 60, "reload-ticks", type);
            double hipSpread = clampDouble(section.getDouble("spread", type.getBaseHipSpread()), 0.0, 1.0, "spread", type);
            int pellets = clampInt(section.getInt("pellets", 1), 1, 64, "pellets", type);
            double projectileSpeed = clampDouble(section.getDouble("projectile-speed", 3.0), 0.1, 20.0, "projectile-speed", type);
            double headshotMult = clampDouble(section.getDouble("headshot-multiplier", 1.5), 1.0, 20.0, "headshot-multiplier", type);
            double penaltyLook = Math.max(0.0, section.getDouble("penalty-look", 1.2));
            double penaltyMove = Math.max(0.0, section.getDouble("penalty-move", 3.0));
            double penaltySprint = Math.max(0.0, section.getDouble("penalty-sprint", 5.5));
            double penaltyJump = Math.max(0.0, section.getDouble("penalty-jump", 8.0));
            int adsZoomLevel = clampInt(section.getInt("ads-zoom-level", 0), 0, 5, "ads-zoom-level", type);

            type.setSpreadModifiers(hipSpread, hipSpread, 1.0);

            GunData data = new GunData(
                    type,
                    section.getString("display-name", type.getConfigKey()),
                    damage,
                    cooldownTicks,
                    range,
                    ammoType,
                    ammoPerShot,
                    magazineSize,
                    reloadTicks,
                    hipSpread,
                    pellets,
                    projectileSpeed,
                    section.getString("sound-shoot", "ENTITY_GENERIC_EXPLODE"),
                    section.getString("sound-reload", "ITEM_ARMOR_EQUIP_IRON"),
                    section.getString("particle-shoot", "LARGE_SMOKE"),
                    section.getInt("custom-model-data", 0),
                    section.getInt("custom-model-data-empty", 0),
                    section.getInt("custom-model-data-reload", 0),
                    (float) section.getDouble("recoil-pitch", 0.0),
                    (float) section.getDouble("recoil-yaw", 0.0),
                    headshotMult,
                    section.getBoolean("incremental-reload", type == GunType.SHOTGUN),
                    penaltyLook,
                    penaltyMove,
                    penaltySprint,
                    penaltyJump,
                    adsZoomLevel
            );

            gunDataMap.put(type, data);
            logger.info("銃データを読み込みました: " + type.getConfigKey());
        }

        logger.info("合計 " + gunDataMap.size() + " 種類の銃データを読み込みました");
    }

    private int clampInt(int value, int min, int max, String field, GunType type) {
        if (value < min || value > max) {
            int clamped = Math.max(min, Math.min(max, value));
            logger.warning("設定値 '" + type.getConfigKey() + "." + field + "' (" + value + ") が範囲外のため " + clamped + " に補正しました");
            return clamped;
        }
        return value;
    }

    private double clampDouble(double value, double min, double max, String field, GunType type) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value < min || value > max) {
            double clamped = Double.isNaN(value) ? min : Math.max(min, Math.min(max, value));
            logger.warning("設定値 '" + type.getConfigKey() + "." + field + "' (" + value + ") が範囲外のため " + clamped + " に補正しました");
            return clamped;
        }
        return value;
    }

    /**
     * 指定したGunTypeのGunDataを返す
     * @param type 銃種
     * @return GunData、存在しない場合はnull
     */
    public GunData getGunData(GunType type) {
        return gunDataMap.get(type);
    }

    /**
     * 読み込まれた全GunDataのマップを返す
     * @return 銃データマップ
     */
    public Map<GunType, GunData> getAllGunData() {
        return Map.copyOf(gunDataMap);
    }
}
