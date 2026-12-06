package com.example.ultimateguns.physics;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.gun.GunType;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * プレイヤーの移動状態・視点移動速度に応じた動的武器スプレッド（精度）を計算・管理するクラス
 */
public class WeaponSpreadManager implements Listener {

    /**
     * ペナルティ単位（％やMOA相当の数値 1.2, 3.0, 5.5, 8.0 等）を
     * 基礎スプレッド（ラジアン相当 0.01~0.08 等）のスケールに合わせて加算するための変換係数。
     */
    public static final double PENALTY_SCALE = 0.01;

    /** 移動継続とみなす猶予時間 (ms) */
    private static final long MOVE_WINDOW_MS = 150L;

    /**
     * プレイヤーごとの直近の視点回転量（Yaw/Pitchの合成差分）を記録するマップ
     */
    private final Map<UUID, Double> lookSpeedDeltaMap = new ConcurrentHashMap<>();

    /**
     * プレイヤーごとの最終水平移動時刻 (ms) を記録するマップ
     */
    private final Map<UUID, Long> lastMoveTimeMap = new ConcurrentHashMap<>();

    private final UltimateGuns plugin;

    public WeaponSpreadManager(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        Location from = event.getFrom();
        Location to = event.getTo();

        // 水平移動距離を計測し、歩行・移動判定用に最終移動時刻を記録する
        double horizDist = Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ());
        if (horizDist > 0.005) {
            lastMoveTimeMap.put(uuid, System.currentTimeMillis());
        }

        // Yaw または Pitch が変更されたかチェック
        float fromYaw = from.getYaw();
        float fromPitch = from.getPitch();
        float toYaw = to.getYaw();
        float toPitch = to.getPitch();

        if (fromYaw == toYaw && fromPitch == toPitch) {
            lookSpeedDeltaMap.put(uuid, 0.0);
            return;
        }

        // 角度差を計算（-180 ~ 180 への正規化を考慮した Yaw 差分）
        double dYaw = Math.abs(toYaw - fromYaw);
        if (dYaw > 180.0) {
            dYaw = 360.0 - dYaw;
        }
        double dPitch = Math.abs(toPitch - fromPitch);

        // 合成視点移動速度（度/tick）
        double delta = Math.sqrt(dYaw * dYaw + dPitch * dPitch);
        lookSpeedDeltaMap.put(uuid, delta);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        // メモリリーク防止：切断時に必ずUUIDを削除する
        UUID uuid = event.getPlayer().getUniqueId();
        lookSpeedDeltaMap.remove(uuid);
        lastMoveTimeMap.remove(uuid);
    }

    /**
     * 直近150ms以内にプレイヤーが水平方向に移動したかどうかを判定する
     * （サーバー側のgetVelocity()が通常歩行時に0になる仕様を回避するため座標差分で判定）
     * @param player プレイヤー
     * @return 水平移動中であればtrue
     */
    public boolean isMovingHorizontally(Player player) {
        Long lastMove = lastMoveTimeMap.get(player.getUniqueId());
        return lastMove != null && (System.currentTimeMillis() - lastMove) <= MOVE_WINDOW_MS;
    }

    /**
     * リアルタイムなプレイヤー状態および銃ごとの個別ペナルティに基づいて最終スプレッド値を算出する
     * @param player プレイヤー
     * @param isAds ADS状態かどうか（静止時およびスニーク時等）
     * @param data 銃データ
     * @return 最終スプレッド（拡散度）
     */
    public double calculateFinalSpread(Player player, boolean isAds, GunData data) {
        if (data == null) return 0.05;

        // 1. 基礎スプレッド (ADS・静止時の偏差値基準)
        double baseSpread = data.getSpread();

        double penalty = 0.0;

        // 2. 移動・ダッシュペナルティ (Movement/Sprint Penalty)
        boolean isSprinting = player.isSprinting();
        boolean isMoving = isMovingHorizontally(player);

        if (!isAds) {
            if (isSprinting) {
                penalty += data.getPenaltySprint();
            } else if (isMoving) {
                penalty += data.getPenaltyMove();
            }
        } else {
            // ADS判定中でもダッシュ中の場合などはペナルティを加算
            if (isSprinting) {
                penalty += data.getPenaltySprint();
            }
        }

        // 3. 視線移動ペナルティ (Look Speed Penalty)
        Double lookDelta = lookSpeedDeltaMap.getOrDefault(player.getUniqueId(), 0.0);
        if (lookDelta != null && lookDelta > 1.5) {
            penalty += data.getPenaltyLook();
        }

        // 4. 空中・ジャンプペナルティ (Airborne/Jump Penalty)
        if (!player.isOnGround()) {
            penalty += data.getPenaltyJump();
        }

        // 5. 最終計算 (Final Calculation)
        double finalSpread = baseSpread + (penalty * PENALTY_SCALE);
        return Math.max(0.0001, finalSpread);
    }

    /**
     * 旧互換・過渡期用のGunType指定オーバーロード
     */
    public double calculateFinalSpread(Player player, boolean isAds, GunType gunType) {
        if (gunType == null) return 0.05;
        GunData data = plugin.getGunManager().getGunData(gunType);
        return calculateFinalSpread(player, isAds, data);
    }

    /**
     * 指定したプレイヤーの直近視点移動速度（度/tick）を取得する
     * @param playerUuid UUID
     * @return 視点移動速度
     */
    public double getLookSpeedDelta(UUID playerUuid) {
        return lookSpeedDeltaMap.getOrDefault(playerUuid, 0.0);
    }
}
