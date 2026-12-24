package com.example.ultimateguns.manager;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.AmmoType;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.util.MessageUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 銃・マガジン保持時の常時アクションバーHUDおよび一時通知を統合管理するクラス
 * 残弾数・リロード進捗・ADS状態・予備マガジン数をすべてアクションバーへ集約する
 */
public class HudManager implements Listener {

    /** 一時通知のデフォルト優先表示時間 (ms) */
    public static final long DEFAULT_NOTICE_DURATION_MS = 1200L;
    /** リロード進捗バーのセグメント数 */
    private static final int PROGRESS_BAR_LENGTH = 10;

    private final UltimateGuns plugin;
    private final Map<UUID, NoticeEntry> activeNotices = new ConcurrentHashMap<>();
    private final Set<UUID> hudActivePlayers = ConcurrentHashMap.newKeySet();
    private BukkitTask hudTask;

    public HudManager(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    /**
     * アクションバーHUDの定期更新タスクを開始する
     */
    public void start() {
        stop();
        if (!plugin.getConfig().getBoolean("hud.enabled", true)) {
            return;
        }
        long interval = Math.max(1L, plugin.getConfig().getLong("hud.update-interval-ticks", 2L));
        this.hudTask = new BukkitRunnable() {
            @Override
            public void run() {
                tickAllPlayers();
            }
        }.runTaskTimer(plugin, interval, interval);
    }

    /**
     * アクションバーHUDの定期更新タスクを停止し状態をクリアする
     */
    public void stop() {
        if (hudTask != null) {
            hudTask.cancel();
            hudTask = null;
        }
        activeNotices.clear();
        hudActivePlayers.clear();
    }

    /**
     * 一時的な通知メッセージをアクションバーに表示する（一定時間、常時HUDの上書きを抑制）
     * @param player 送信先プレイヤー
     * @param message レガシーカラーコード付きメッセージ
     */
    public void sendNotice(Player player, String message) {
        sendNotice(player, message, DEFAULT_NOTICE_DURATION_MS);
    }

    /**
     * 一時的な通知メッセージをアクションバーに表示する
     * @param player 送信先プレイヤー
     * @param message レガシーカラーコード付きメッセージ
     * @param durationMs 優先表示時間 (ms)
     */
    public void sendNotice(Player player, String message, long durationMs) {
        if (player == null || !player.isOnline()) return;
        long expireAt = System.currentTimeMillis() + Math.max(200L, durationMs);
        activeNotices.put(player.getUniqueId(), new NoticeEntry(message, expireAt));
        MessageUtil.sendActionBar(player, message);
    }

    /**
     * 指定プレイヤーの一時通知を即座に解除する（リロード開始時など）
     */
    public void clearNotice(UUID uuid) {
        if (uuid != null) {
            activeNotices.remove(uuid);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        activeNotices.remove(uuid);
        hudActivePlayers.remove(uuid);
    }

    /**
     * 進捗率 (0.0〜1.0) からカラーコード付きプログレスバー文字列を生成する
     * @param progress 進捗率 (0.0〜1.0、範囲外は自動クランプ)
     * @param length バーの総文字数 (1以上)
     * @return カラーコード付きバー文字列
     */
    public static String buildProgressBar(double progress, int length) {
        int safeLen = Math.max(1, length);
        double clamped = Double.isNaN(progress) ? 0.0 : Math.max(0.0, Math.min(1.0, progress));
        int filled = (int) Math.round(clamped * safeLen);
        StringBuilder sb = new StringBuilder();
        sb.append("&e");
        for (int i = 0; i < filled; i++) {
            sb.append('|');
        }
        sb.append("&7");
        for (int i = filled; i < safeLen; i++) {
            sb.append('|');
        }
        return sb.toString();
    }

    /**
     * 通常リロード中のアクションバー文字列を生成する
     */
    public static String formatMagazineReloadHud(double progress, double remainingSeconds) {
        String bar = buildProgressBar(progress, PROGRESS_BAR_LENGTH);
        return "&6⚡ リロード中 &8[" + bar + "&8] &f" + String.format(Locale.US, "%.1f", Math.max(0.0, remainingSeconds)) + "秒";
    }

    /**
     * 単発装填（インクリメンタルリロード）中のアクションバー文字列を生成する
     */
    public static String formatIncrementalReloadHud(int currentAmmo, int maxAmmo) {
        double ratio = maxAmmo > 0 ? (double) currentAmmo / maxAmmo : 1.0;
        String bar = buildProgressBar(ratio, PROGRESS_BAR_LENGTH);
        return "&6⚡ 装填中 &8[" + bar + "&8] &e" + currentAmmo + " &8/ &7" + maxAmmo + " &8| &7右クリックで即射撃";
    }

    private void tickAllPlayers() {
        long now = System.currentTimeMillis();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();

            // 一時通知の有効期限内であればHUD上書きをスキップ
            NoticeEntry notice = activeNotices.get(uuid);
            if (notice != null) {
                if (now < notice.expireAtMs) {
                    continue;
                }
                activeNotices.remove(uuid);
            }

            ItemStack mainHand = player.getInventory().getItemInMainHand();
            if (plugin.getGunItem().isGun(mainHand)) {
                String hud = buildGunHud(player, mainHand);
                if (hud != null) {
                    MessageUtil.sendActionBar(player, hud);
                    hudActivePlayers.add(uuid);
                }
            } else if (plugin.getGunItem().isMagazine(mainHand)) {
                String hud = buildMagazineHud(mainHand);
                if (hud != null) {
                    MessageUtil.sendActionBar(player, hud);
                    hudActivePlayers.add(uuid);
                }
            } else if (hudActivePlayers.remove(uuid)) {
                // 銃・マガジンから別アイテムへ切り替えた直後にアクションバーをクリア
                MessageUtil.sendActionBar(player, "");
            }
        }
    }

    private String buildGunHud(Player player, ItemStack gunItem) {
        GunType gunType = plugin.getGunItem().getGunType(gunItem);
        if (gunType == null) return null;
        GunData data = plugin.getGunManager().getGunData(gunType);
        if (data == null) return null;

        UUID uuid = player.getUniqueId();
        int currentAmmo = plugin.getGunItem().getAmmoCount(gunItem);
        int maxAmmo = data.getMagazineSize();

        // リロード中の表示（進捗バー付き）
        ReloadManager.ReloadProgress reloadProgress = plugin.getReloadManager().getReloadProgress(uuid, gunType);
        if (reloadProgress != null) {
            if (reloadProgress.incremental()) {
                return formatIncrementalReloadHud(currentAmmo, maxAmmo);
            }
            return formatMagazineReloadHud(reloadProgress.progress(), reloadProgress.remainingSeconds());
        }

        int reserve = plugin.getAmmoManager().countInventoryAmmo(player, data.getAmmoType());
        String reserveText = data.isIncrementalReload() ? (reserve + "発") : (reserve + "マグ");

        // 弾切れ時の表示
        if (currentAmmo <= 0) {
            return "&c⚠ 弾切れ &8| &c0 &8/ &7" + maxAmmo + " &8| &7予備: &b" + reserveText + " &8| &7[&eF/右クリック&7]リロード";
        }

        // 通常／ADS時の表示
        String adsBadge = plugin.getAdsManager().isAiming(player) ? "&b[ADS] &r" : "";
        return adsBadge + data.getDisplayName()
                + " &8| &e" + currentAmmo + " &8/ &7" + maxAmmo
                + " &8| &7予備: &b" + reserveText;
    }

    private String buildMagazineHud(ItemStack magItem) {
        AmmoType ammoType = plugin.getGunItem().getAmmoType(magItem);
        if (ammoType == null) return null;
        String baseName = plugin.getConfig().getString("ammo." + ammoType.getConfigKey() + ".display-name", ammoType.getConfigKey());
        int current = plugin.getGunItem().getMagazineAmmo(magItem);
        int max = plugin.getGunItem().getMagazineMaxAmmo(magItem);
        String color = current <= 0 ? "&c" : "&e";
        return baseName + " &8| " + color + current + " &8/ &7" + max + " &8| &7[&eF&7]弾込め";
    }

    private record NoticeEntry(String message, long expireAtMs) {}
}
