package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * プレイヤーがサーバーに参加した際に全マガジン・弾丸レシピを自動解放（発見済みに）するリスナー
 */
public class RecipeUnlockListener implements Listener {

    private final UltimateGuns plugin;

    public RecipeUnlockListener(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        // 参加時にレシピマネージャーから全レシピを解放
        if (plugin.getRecipeManager() != null) {
            plugin.getRecipeManager().discoverAllRecipes(event.getPlayer());
        }
    }
}
