package com.example.ultimateguns.manager;

import com.example.ultimateguns.gun.GunType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * プレイヤーかつ銃種ごとの発砲クールダウンを独立管理するクラス
 */
public class CooldownManager {

    /** プレイヤーUUID -> (銃種 -> クールダウン終了時刻(ms)) */
    private final Map<UUID, Map<GunType, Long>> cooldowns = new ConcurrentHashMap<>();

    /**
     * 指定プレイヤーの指定銃種がクールダウン中かどうかを判定する
     * @param uuid プレイヤーUUID
     * @param gunType 銃種
     * @return クールダウン中であればtrue
     */
    public boolean isOnCooldown(UUID uuid, GunType gunType) {
        if (uuid == null || gunType == null) return false;
        Map<GunType, Long> gunMap = cooldowns.get(uuid);
        if (gunMap == null) return false;
        Long endTime = gunMap.get(gunType);
        if (endTime == null) return false;
        if (System.currentTimeMillis() >= endTime) {
            gunMap.remove(gunType);
            if (gunMap.isEmpty()) {
                cooldowns.remove(uuid);
            }
            return false;
        }
        return true;
    }

    /**
     * 指定プレイヤーの指定銃種にクールダウンを設定する
     * @param uuid プレイヤーUUID
     * @param gunType 銃種
     * @param ticks クールダウンのtick数 (20tick = 1秒)
     */
    public void setCooldown(UUID uuid, GunType gunType, int ticks) {
        if (uuid == null || gunType == null || ticks <= 0) return;
        long durationMs = (long) ticks * 50L; // 1tick = 50ms
        cooldowns.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>())
                .put(gunType, System.currentTimeMillis() + durationMs);
    }

    /**
     * 指定プレイヤーの指定銃種の残りクールダウン時間(ms)を取得する
     * @param uuid プレイヤーUUID
     * @param gunType 銃種
     * @return 残りms、クールダウン中でなければ0
     */
    public long getRemainingMs(UUID uuid, GunType gunType) {
        if (uuid == null || gunType == null) return 0;
        Map<GunType, Long> gunMap = cooldowns.get(uuid);
        if (gunMap == null) return 0;
        Long endTime = gunMap.get(gunType);
        if (endTime == null) return 0;
        return Math.max(0, endTime - System.currentTimeMillis());
    }

    /**
     * 指定プレイヤーの特定銃種のクールダウンをリセットする
     * @param uuid プレイヤーUUID
     * @param gunType 銃種
     */
    public void clearCooldown(UUID uuid, GunType gunType) {
        if (uuid == null || gunType == null) return;
        Map<GunType, Long> gunMap = cooldowns.get(uuid);
        if (gunMap != null) {
            gunMap.remove(gunType);
            if (gunMap.isEmpty()) {
                cooldowns.remove(uuid);
            }
        }
    }

    /**
     * 指定プレイヤーの全銃種クールダウンをリセットする
     * @param uuid プレイヤーUUID
     */
    public void clearCooldown(UUID uuid) {
        if (uuid == null) return;
        cooldowns.remove(uuid);
    }

    /**
     * 全クールダウンデータをクリアする (プラグインリロード・停止時)
     */
    public void clearAll() {
        cooldowns.clear();
    }
}
