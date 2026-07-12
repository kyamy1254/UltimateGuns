package com.example.ultimateguns.manager;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * プレイヤーの発砲クールダウンを管理するクラス
 */
public class CooldownManager {

    /** プレイヤーUUID -> クールダウン終了時刻(ms) */
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    /**
     * プレイヤーがクールダウン中かどうかを判定する
     * @param uuid プレイヤーUUID
     * @return クールダウン中であればtrue
     */
    public boolean isOnCooldown(UUID uuid) {
        Long endTime = cooldowns.get(uuid);
        if (endTime == null) return false;
        if (System.currentTimeMillis() >= endTime) {
            cooldowns.remove(uuid);
            return false;
        }
        return true;
    }

    /**
     * プレイヤーにクールダウンを設定する
     * @param uuid プレイヤーUUID
     * @param ticks クールダウンのtick数 (20tick = 1秒)
     */
    public void setCooldown(UUID uuid, int ticks) {
        long durationMs = (long) ticks * 50L; // 1tick = 50ms
        cooldowns.put(uuid, System.currentTimeMillis() + durationMs);
    }

    /**
     * プレイヤーの残りクールダウン時間(ms)を取得する
     * @param uuid プレイヤーUUID
     * @return 残りms、クールダウン中でなければ0
     */
    public long getRemainingMs(UUID uuid) {
        Long endTime = cooldowns.get(uuid);
        if (endTime == null) return 0;
        long remaining = endTime - System.currentTimeMillis();
        return Math.max(0, remaining);
    }

    /**
     * プレイヤーのクールダウンをリセットする
     * @param uuid プレイヤーUUID
     */
    public void clearCooldown(UUID uuid) {
        cooldowns.remove(uuid);
    }

    /**
     * 全クールダウンデータをクリアする (プラグインリロード時)
     */
    public void clearAll() {
        cooldowns.clear();
    }
}
