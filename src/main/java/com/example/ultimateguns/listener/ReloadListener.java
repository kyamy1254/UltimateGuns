package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * プレイヤー退出時のリロードキャンセルリスナー
 */
public class ReloadListener implements Listener {

    private final UltimateGuns plugin;

    public ReloadListener(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    /**
     * プレイヤーが退出した際にリロードタスクをキャンセルする
     */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        plugin.getReloadManager().cancelReload(event.getPlayer().getUniqueId());
        plugin.getCooldownManager().clearCooldown(event.getPlayer().getUniqueId());
    }
}
