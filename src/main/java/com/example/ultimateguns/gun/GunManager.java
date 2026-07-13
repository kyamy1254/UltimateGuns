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
     * config.yml から全銃データを読み込む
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

            // スプレッドおよび個別ペナルティの読み込み
            double hipSpread = section.getDouble("spread", type.getBaseHipSpread());
            double penaltyLook = section.getDouble("penalty-look", 1.2);
            double penaltyMove = section.getDouble("penalty-move", 3.0);
            double penaltySprint = section.getDouble("penalty-sprint", 5.5);
            double penaltyJump = section.getDouble("penalty-jump", 8.0);
            type.setSpreadModifiers(hipSpread, hipSpread, 1.0);

            GunData data = new GunData(
                    type,
                    section.getString("display-name", type.getConfigKey()),
                    section.getDouble("damage", 5.0),
                    section.getInt("cooldown-ticks", 20),
                    section.getDouble("range", 30.0),
                    ammoType,
                    section.getInt("ammo-per-shot", 1),
                    section.getInt("magazine-size", 10),
                    section.getInt("reload-ticks", 40),
                    hipSpread,
                    section.getInt("pellets", 1),
                    section.getDouble("projectile-speed", 3.0),
                    section.getString("sound-shoot", "ENTITY_GENERIC_EXPLODE"),
                    section.getString("sound-reload", "ITEM_ARMOR_EQUIP_IRON"),
                    section.getString("particle-shoot", "SMOKE_LARGE"),
                    section.getInt("custom-model-data", 0),
                    section.getInt("custom-model-data-empty", 0),
                    section.getInt("custom-model-data-reload", 0),
                    (float) section.getDouble("recoil-pitch", 0.0),
                    (float) section.getDouble("recoil-yaw", 0.0),
                    section.getDouble("headshot-multiplier", 1.5),
                    section.getBoolean("incremental-reload", type == GunType.SHOTGUN),
                    penaltyLook,
                    penaltyMove,
                    penaltySprint,
                    penaltyJump
            );

            gunDataMap.put(type, data);
            logger.info("銃データを読み込みました: " + type.getConfigKey());
        }

        logger.info("合計 " + gunDataMap.size() + " 種類の銃データを読み込みました");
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
