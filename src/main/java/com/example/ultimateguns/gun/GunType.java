package com.example.ultimateguns.gun;

/**
 * 銃の種類を定義するEnum
 */
public enum GunType {
    /** 拳銃 - バランス型 */
    PISTOL("pistol"),
    /** ショットガン - 近距離拡散型 */
    SHOTGUN("shotgun"),
    /** スナイパーライフル - 長距離高火力型 */
    SNIPER("sniper"),
    /** サブマシンガン - 高連射型 */
    SMG("smg");

    /** config.yml のキー名 */
    private final String configKey;

    GunType(String configKey) {
        this.configKey = configKey;
    }

    /**
     * config.yml のキー名を返す
     * @return キー名
     */
    public String getConfigKey() {
        return configKey;
    }

    /**
     * キー名からGunTypeを取得する
     * @param key キー名
     * @return 対応するGunType、見つからない場合はnull
     */
    public static GunType fromConfigKey(String key) {
        for (GunType type : values()) {
            if (type.configKey.equalsIgnoreCase(key)) {
                return type;
            }
        }
        return null;
    }
}
