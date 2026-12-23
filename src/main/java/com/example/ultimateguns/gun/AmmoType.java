package com.example.ultimateguns.gun;

/**
 * 弾薬の種類を定義するEnum
 */
public enum AmmoType {
    /** 拳銃弾薬 */
    PISTOL_AMMO("PISTOL_AMMO"),
    /** ショットガン弾薬 */
    SHOTGUN_AMMO("SHOTGUN_AMMO"),
    /** スナイパー弾薬 */
    SNIPER_AMMO("SNIPER_AMMO"),
    /** SMG弾薬 */
    SMG_AMMO("SMG_AMMO"),
    /** 9mm弾丸 (ピストル・SMG補充用) */
    BULLET_9MM("BULLET_9MM"),
    /** .50 BMG弾丸 (スナイパー補充用) */
    BULLET_50BMG("BULLET_50BMG"),
    /** RPG用弾薬 */
    RPG_AMMO("RPG_AMMO"),
    /** グレネードランチャー用弾薬 */
    GRENADE_AMMO("GRENADE_AMMO"),
    /** .577 紙薬莢 (M1861エンフィールド銃用ミニエー弾) */
    BULLET_577("BULLET_577");

    /** config.yml のキー名 */
    private final String configKey;

    AmmoType(String configKey) {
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
     * キー名からAmmoTypeを取得する
     * @param key キー名
     * @return 対応するAmmoType、見つからない場合はnull
     */
    public static AmmoType fromConfigKey(String key) {
        for (AmmoType type : values()) {
            if (type.configKey.equalsIgnoreCase(key)) {
                return type;
            }
        }
        return null;
    }
}
