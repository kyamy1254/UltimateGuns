package com.example.ultimateguns.gun;

/**
 * 銃の設定データを保持するデータクラス
 */
public class GunData {

    private final GunType type;
    private final String displayName;
    private final double damage;
    private final int cooldownTicks;
    private final double range;
    private final AmmoType ammoType;
    private final int ammoPerShot;
    private final int magazineSize;
    private final int reloadTicks;
    private final double spread;
    private final int pellets;
    private final double projectileSpeed;
    private final String soundShoot;
    private final String soundReload;
    private final String particleShoot;
    private final int customModelData;
    private final int customModelDataEmpty;
    private final int customModelDataReload;
    private final float recoilPitch;
    private final float recoilYaw;
    private final double headshotMultiplier;
    private final boolean incrementalReload;
    private final double penaltyLook;
    private final double penaltyMove;
    private final double penaltySprint;
    private final double penaltyJump;
    private final int adsZoomLevel;

    public GunData(
            GunType type,
            String displayName,
            double damage,
            int cooldownTicks,
            double range,
            AmmoType ammoType,
            int ammoPerShot,
            int magazineSize,
            int reloadTicks,
            double spread,
            int pellets,
            double projectileSpeed,
            String soundShoot,
            String soundReload,
            String particleShoot,
            int customModelData,
            int customModelDataEmpty,
            int customModelDataReload,
            float recoilPitch,
            float recoilYaw,
            double headshotMultiplier,
            boolean incrementalReload,
            double penaltyLook,
            double penaltyMove,
            double penaltySprint,
            double penaltyJump,
            int adsZoomLevel) {
        this.type = type;
        this.displayName = displayName;
        this.damage = damage;
        this.cooldownTicks = cooldownTicks;
        this.range = range;
        this.ammoType = ammoType;
        this.ammoPerShot = ammoPerShot;
        this.magazineSize = magazineSize;
        this.reloadTicks = reloadTicks;
        this.spread = spread;
        this.pellets = pellets;
        this.projectileSpeed = projectileSpeed;
        this.soundShoot = soundShoot;
        this.soundReload = soundReload;
        this.particleShoot = particleShoot;
        this.customModelData = customModelData;
        this.customModelDataEmpty = customModelDataEmpty;
        this.customModelDataReload = customModelDataReload;
        this.recoilPitch = recoilPitch;
        this.recoilYaw = recoilYaw;
        this.headshotMultiplier = headshotMultiplier;
        this.incrementalReload = incrementalReload;
        this.penaltyLook = penaltyLook;
        this.penaltyMove = penaltyMove;
        this.penaltySprint = penaltySprint;
        this.penaltyJump = penaltyJump;
        this.adsZoomLevel = adsZoomLevel;
    }

    public GunType getType() { return type; }
    public String getDisplayName() { return displayName; }
    public double getDamage() { return damage; }
    public int getCooldownTicks() { return cooldownTicks; }
    public double getRange() { return range; }
    public AmmoType getAmmoType() { return ammoType; }
    public int getAmmoPerShot() { return ammoPerShot; }
    public int getMagazineSize() { return magazineSize; }
    public int getReloadTicks() { return reloadTicks; }
    public double getSpread() { return spread; }
    public int getPellets() { return pellets; }
    public double getProjectileSpeed() { return projectileSpeed; }
    public String getSoundShoot() { return soundShoot; }
    public String getSoundReload() { return soundReload; }
    public String getParticleShoot() { return particleShoot; }
    public int getCustomModelData() { return customModelData; }
    public int getCustomModelDataEmpty() { return customModelDataEmpty; }
    public int getCustomModelDataReload() { return customModelDataReload; }
    public float getRecoilPitch() { return recoilPitch; }
    public float getRecoilYaw() { return recoilYaw; }
    public double getHeadshotMultiplier() { return headshotMultiplier; }
    public boolean isIncrementalReload() { return incrementalReload; }
    public double getPenaltyLook() { return penaltyLook; }
    public double getPenaltyMove() { return penaltyMove; }
    public double getPenaltySprint() { return penaltySprint; }
    public double getPenaltyJump() { return penaltyJump; }
    public int getAdsZoomLevel() { return adsZoomLevel; }
}
