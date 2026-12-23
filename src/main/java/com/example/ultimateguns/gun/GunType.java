package com.example.ultimateguns.gun;

/**
 * 銃の種類を定義するEnum
 */
public enum GunType {
    /** 拳銃 - バランス型 */
    PISTOL("pistol", 0.05, 0.005, 0.8),
    /** ショットガン - 近距離拡散型 */
    SHOTGUN("shotgun", 0.08, 0.008, 1.2),
    /** スナイパーライフル - 長距離高火力型 */
    SNIPER("sniper", 0.01, 0.001, 2.5),
    /** サブマシンガン - 高連射型 */
    SMG("smg", 0.075, 0.0075, 0.5),
    /** RPG-7 - 爆発型 */
    RPG7("rpg7", 0.1, 0.01, 3.0),
    /** グレネードランチャー - 跳弾・爆発型 */
    GRENADE_LAUNCHER("grenade_launcher", 0.1, 0.01, 2.5),
    /** M1861 エンフィールド銃 - 前装単発高火力型 */
    ENFIELD_M1861("enfield_m1861", 0.008, 0.002, 2.0);

    /** config.yml のキー名 */
    private final String configKey;
    private double baseHipSpread;
    private double baseAdsSpread;
    private double weightModifier;

    GunType(String configKey, double baseHipSpread, double baseAdsSpread, double weightModifier) {
        this.configKey = configKey;
        this.baseHipSpread = baseHipSpread;
        this.baseAdsSpread = baseAdsSpread;
        this.weightModifier = weightModifier;
    }

    /**
     * config.yml のキー名を返す
     * @return キー名
     */
    public String getConfigKey() {
        return configKey;
    }

    /**
     * デフォルト（腰撃ち）基礎スプレッドを取得する
     * @return 基礎腰撃ちスプレッド
     */
    public double getBaseHipSpread() {
        return baseHipSpread;
    }

    /**
     * デフォルトのADS基礎スプレッドを取得する
     * @return 基礎ADSスプレッド
     */
    public double getBaseAdsSpread() {
        return baseAdsSpread;
    }

    /**
     * 移動ペナルティ等に適用する重量係数を取得する
     * @return 重量係数
     */
    public double getWeightModifier() {
        return weightModifier;
    }

    /**
     * config.yml 読み込み時等にスプレッド設定・重量係数を動的に更新する
     * @param baseHipSpread 腰撃ち基礎スプレッド
     * @param baseAdsSpread ADS基礎スプレッド
     * @param weightModifier 重量係数
     */
    public void setSpreadModifiers(double baseHipSpread, double baseAdsSpread, double weightModifier) {
        this.baseHipSpread = baseHipSpread;
        this.baseAdsSpread = baseAdsSpread;
        this.weightModifier = weightModifier;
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
