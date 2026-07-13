package com.example.ultimateguns.physics;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunType;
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

    /**
     * プレイヤーごとの直近の視点回転量（Yaw/Pitchの合成差分）を記録するマップ
     */
    private final Map<UUID, Double> lookSpeedDeltaMap = new ConcurrentHashMap<>();

    private final UltimateGuns plugin;

    public WeaponSpreadManager(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        // Yaw または Pitch が変更されたかチェック
        float fromYaw = event.getFrom().getYaw();
        float fromPitch = event.getFrom().getPitch();
        float toYaw = event.getTo().getYaw();
        float toPitch = event.getTo().getPitch();

        if (fromYaw == toYaw && fromPitch == toPitch) {
            lookSpeedDeltaMap.put(event.getPlayer().getUniqueId(), 0.0);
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
        lookSpeedDeltaMap.put(event.getPlayer().getUniqueId(), delta);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        // メモリリーク防止：切断時に必ずUUIDを削除する
        lookSpeedDeltaMap.remove(event.getPlayer().getUniqueId());
    }

    /**
     * リアルタイムなプレイヤー状態に基づいて最終スプレッド値を算出する
     * @param player プレイヤー
     * @param isAds ADS状態かどうか（自動静止ADS等）
     * @param gunType 銃種
     * @return 最終スプレッド（拡散度）
     */
    public double calculateFinalSpread(Player player, boolean isAds, GunType gunType) {
        if (gunType == null) return 0.05;

        // 1. 基礎スプレッド (Base)
        // ADS時は設定ファイル/定義の基礎ADSスプレッド (または 10% 縮小値) を基準にする
        double baseSpread = isAds ? (gunType.getBaseAdsSpread() * 0.1) : gunType.getBaseHipSpread();

        double penalty = 0.0;

        // 2. 視線移動ペナルティ (Look Speed Penalty)
        // 視線を素早く振っている (delta > 1.5) 場合はペナルティ +1.2 を加算
        Double lookDelta = lookSpeedDeltaMap.getOrDefault(player.getUniqueId(), 0.0);
        if (lookDelta != null && lookDelta > 1.5) {
            penalty += 1.2;
        }

        // 3. 移動・ダッシュペナルティ (Movement/Sprint Penalty - Exclusive)
        // Y軸の上下移動を除外した水平移動速度でチェック
        boolean isSprinting = player.isSprinting();
        double horizontalSpeedSq = player.getVelocity().clone().setY(0).lengthSquared();
        boolean isMoving = horizontalSpeedSq > 0.0001;

        if (isSprinting) {
            penalty += 5.5;
        } else if (isMoving) {
            penalty += 3.0;
        }

        // 4. 空中・ジャンプペナルティ (Airborne/Jump Penalty)
        if (!player.isOnGround()) {
            penalty += 8.0;
        }

        // 5. 最終計算 (Final Calculation)
        // ペナルティの総和に武器種ごとの重量係数 (weightModifier) を掛け、スケール変換のうえ基礎スプレッドに加算
        double finalSpread = baseSpread + (penalty * gunType.getWeightModifier() * PENALTY_SCALE);
        return Math.max(0.0001, finalSpread);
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
