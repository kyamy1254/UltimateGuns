package com.example.ultimateguns;

import com.example.ultimateguns.command.GunsCommand;
import com.example.ultimateguns.gun.GunItem;
import com.example.ultimateguns.gun.GunManager;
import com.example.ultimateguns.listener.GunShootListener;
import com.example.ultimateguns.listener.ReloadListener;
import com.example.ultimateguns.manager.AmmoManager;
import com.example.ultimateguns.manager.CooldownManager;
import com.example.ultimateguns.manager.ReloadManager;
import com.example.ultimateguns.physics.WeaponSpreadManager;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * UltimateGuns プラグインのメインクラス
 * Minecraft 1.21.11 (Mounts of Mayhem) 対応
 */
public class UltimateGuns extends JavaPlugin {

    private static final int CURRENT_CONFIG_VERSION = 7;

    private GunManager gunManager;
    private GunItem gunItem;
    private CooldownManager cooldownManager;
    private AmmoManager ammoManager;
    private ReloadManager reloadManager;
    private com.example.ultimateguns.manager.RecipeManager recipeManager;
    private WeaponSpreadManager weaponSpreadManager;
    private GunShootListener gunShootListener;

    @Override
    public void onEnable() {
        // 設定ファイルの初期化（削除時は再生成して読み込み、古い場合は自動更新）
        reloadPluginConfig();

        // マネージャーの初期化
        this.cooldownManager = new CooldownManager();
        this.gunManager = new GunManager(this);
        this.gunItem = new GunItem(this);
        this.ammoManager = new AmmoManager(this);
        this.reloadManager = new ReloadManager(this);
        this.recipeManager = new com.example.ultimateguns.manager.RecipeManager(this);
        this.weaponSpreadManager = new WeaponSpreadManager(this);
        this.recipeManager.registerRecipes();

        // リスナーの登録
        this.gunShootListener = new GunShootListener(this);
        getServer().getPluginManager().registerEvents(gunShootListener, this);
        getServer().getPluginManager().registerEvents(new ReloadListener(this), this);
        getServer().getPluginManager().registerEvents(new com.example.ultimateguns.listener.CraftingListener(this), this);
        getServer().getPluginManager().registerEvents(new com.example.ultimateguns.listener.RecipeUnlockListener(this), this);
        getServer().getPluginManager().registerEvents(weaponSpreadManager, this);

        // コマンドの登録
        GunsCommand gunsCommand = new GunsCommand(this);
        var cmd = getCommand("guns");
        if (cmd != null) {
            cmd.setExecutor(gunsCommand);
            cmd.setTabCompleter(gunsCommand);
        }

        getLogger().info("========================================");
        getLogger().info(" UltimateGuns v" + getPluginMeta().getVersion() + " が有効になりました");
        getLogger().info(" Minecraft 26.2 対応");
        getLogger().info("========================================");
    }

    @Override
    public void onDisable() {
        if (recipeManager != null) {
            recipeManager.unregisterRecipes();
        }
        // 連射タスクおよび残存グレネードエンティティのクリーンアップ
        if (gunShootListener != null) {
            gunShootListener.cleanupAll();
        }
        // リロードタスクのキャンセル
        if (reloadManager != null) {
            reloadManager.cancelAll();
        }
        // クールダウンのクリア
        if (cooldownManager != null) {
            cooldownManager.clearAll();
        }

        getLogger().info("UltimateGuns が無効になりました。");
    }

    // ========== Getters ==========

    /**
     * @return 銃設定マネージャー
     */
    public GunManager getGunManager() {
        return gunManager;
    }

    /**
     * @return 銃・弾薬アイテムユーティリティ
     */
    public GunItem getGunItem() {
        return gunItem;
    }

    /**
     * @return 発砲クールダウンマネージャー
     */
    public CooldownManager getCooldownManager() {
        return cooldownManager;
    }

    /**
     * @return 弾薬管理マネージャー
     */
    public AmmoManager getAmmoManager() {
        return ammoManager;
    }

    /**
     * @return リロード状態マネージャー
     */
    public ReloadManager getReloadManager() {
        return reloadManager;
    }

    /**
     * @return レシピマネージャー
     */
    public com.example.ultimateguns.manager.RecipeManager getRecipeManager() {
        return recipeManager;
    }

    /**
     * @return 武器スプレッド計算マネージャー
     */
    public WeaponSpreadManager getWeaponSpreadManager() {
        return weaponSpreadManager;
    }

    /**
     * 設定ファイルが削除されている場合は再生成した上で設定を読み込み、バージョンが古い場合はバックアップを作成した上で自動更新する
     */
    public void reloadPluginConfig() {
        java.io.File configFile = new java.io.File(getDataFolder(), "config.yml");
        if (!configFile.exists()) {
            getLogger().info("config.yml が見つからない（または削除されている）ため、デフォルト設定を再生成します...");
            saveDefaultConfig();
        }
        reloadConfig();

        if (getConfig().getInt("config-version", 1) < CURRENT_CONFIG_VERSION) {
            java.io.File backupFile = new java.io.File(getDataFolder(), "config.yml.bak");
            try {
                java.nio.file.Files.copy(
                        configFile.toPath(),
                        backupFile.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING
                );
                getLogger().info("旧 config.yml をバックアップしました: " + backupFile.getAbsolutePath());
            } catch (java.io.IOException e) {
                getLogger().warning("config.yml のバックアップ作成に失敗しました: " + e.getMessage());
            }
            getLogger().info("config.yml のバージョンが古いか未設定のため、最新の設定で自動更新します...");
            saveResource("config.yml", true);
            reloadConfig();
        }
    }
}
