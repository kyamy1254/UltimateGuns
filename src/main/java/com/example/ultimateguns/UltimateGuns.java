package com.example.ultimateguns;

import com.example.ultimateguns.command.GunsCommand;
import com.example.ultimateguns.config.GunConfigEditor;
import com.example.ultimateguns.gun.GunItem;
import com.example.ultimateguns.gun.GunManager;
import com.example.ultimateguns.listener.CraftingListener;
import com.example.ultimateguns.listener.GunShootListener;
import com.example.ultimateguns.listener.RecipeUnlockListener;
import com.example.ultimateguns.listener.ReloadListener;
import com.example.ultimateguns.manager.AdsManager;
import com.example.ultimateguns.manager.AmmoManager;
import com.example.ultimateguns.manager.CooldownManager;
import com.example.ultimateguns.manager.HudManager;
import com.example.ultimateguns.manager.RecipeManager;
import com.example.ultimateguns.manager.ReloadManager;
import com.example.ultimateguns.physics.WeaponSpreadManager;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * UltimateGuns プラグインのメインクラス
 * Minecraft 26.2 対応
 */
public class UltimateGuns extends JavaPlugin {

    private static final int CURRENT_CONFIG_VERSION = 11;

    private GunManager gunManager;
    private GunItem gunItem;
    private CooldownManager cooldownManager;
    private AmmoManager ammoManager;
    private ReloadManager reloadManager;
    private RecipeManager recipeManager;
    private WeaponSpreadManager weaponSpreadManager;
    private AdsManager adsManager;
    private HudManager hudManager;
    private GunShootListener gunShootListener;
    private GunConfigEditor configEditor;

    @Override
    public void onEnable() {
        // 設定ファイルの初期化（削除時は再生成、古い場合はバックアップ後に自動更新）
        reloadPluginConfig();

        // マネージャーの初期化
        this.cooldownManager = new CooldownManager();
        this.gunManager = new GunManager(this);
        this.gunItem = new GunItem(this);
        this.ammoManager = new AmmoManager(this);
        this.reloadManager = new ReloadManager(this);
        this.recipeManager = new RecipeManager(this);
        this.weaponSpreadManager = new WeaponSpreadManager(this);
        this.adsManager = new AdsManager(this);
        this.hudManager = new HudManager(this);
        this.recipeManager.registerRecipes();

        // リスナーの登録
        this.gunShootListener = new GunShootListener(this);
        getServer().getPluginManager().registerEvents(gunShootListener, this);
        getServer().getPluginManager().registerEvents(new ReloadListener(this), this);
        getServer().getPluginManager().registerEvents(new CraftingListener(this), this);
        getServer().getPluginManager().registerEvents(new RecipeUnlockListener(this), this);
        getServer().getPluginManager().registerEvents(weaponSpreadManager, this);
        getServer().getPluginManager().registerEvents(adsManager, this);
        getServer().getPluginManager().registerEvents(hudManager, this);

        // 常時アクションバーHUDを開始
        this.hudManager.start();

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
        if (hudManager != null) {
            hudManager.stop();
        }
        if (adsManager != null) {
            adsManager.cleanupAll();
        }
        if (recipeManager != null) {
            recipeManager.unregisterRecipes();
        }
        if (gunShootListener != null) {
            gunShootListener.cleanupAll();
        }
        if (reloadManager != null) {
            reloadManager.cancelAll();
        }
        if (cooldownManager != null) {
            cooldownManager.clearAll();
        }

        getLogger().info("UltimateGuns が無効になりました。");
    }

    // ========== Getters ==========

    public GunManager getGunManager() {
        return gunManager;
    }

    public GunItem getGunItem() {
        return gunItem;
    }

    public CooldownManager getCooldownManager() {
        return cooldownManager;
    }

    public AmmoManager getAmmoManager() {
        return ammoManager;
    }

    public ReloadManager getReloadManager() {
        return reloadManager;
    }

    public RecipeManager getRecipeManager() {
        return recipeManager;
    }

    public WeaponSpreadManager getWeaponSpreadManager() {
        return weaponSpreadManager;
    }

    public AdsManager getAdsManager() {
        return adsManager;
    }

    public HudManager getHudManager() {
        return hudManager;
    }

    public GunShootListener getGunShootListener() {
        return gunShootListener;
    }

    public GunConfigEditor getConfigEditor() {
        return configEditor;
    }

    /**
     * /guns config による設定変更をランタイムの各マネージャーへ即時反映する
     * @param editedKey 変更された設定キー（一括反映時は null）
     */
    public void applyRuntimeConfigChange(String editedKey) {
        if (editedKey == null || editedKey.startsWith("guns.")) {
            if (gunManager != null) {
                gunManager.loadGuns();
            }
        }
        if (editedKey == null || editedKey.startsWith("ammo.")) {
            if (recipeManager != null) {
                recipeManager.registerRecipes();
            }
        }
        if (editedKey == null || editedKey.startsWith("hud.")) {
            if (hudManager != null) {
                hudManager.start();
            }
        }
    }

    /**
     * 設定ファイルが削除されている場合は再生成した上で設定を読み込み、バージョンが古い場合はバックアップを作成した上で自動更新する
     */
    public void reloadPluginConfig() {
        File configFile = new File(getDataFolder(), "config.yml");
        if (!configFile.exists()) {
            getLogger().info("config.yml が見つからない（または削除されている）ため、デフォルト設定を再生成します...");
            saveDefaultConfig();
        }
        reloadConfig();

        if (getConfig().getInt("config-version", 1) < CURRENT_CONFIG_VERSION) {
            File backupFile = new File(getDataFolder(), "config.yml.bak");
            try {
                Files.copy(
                        configFile.toPath(),
                        backupFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING
                );
                getLogger().info("旧 config.yml をバックアップしました: " + backupFile.getAbsolutePath());
            } catch (IOException e) {
                getLogger().warning("config.yml のバックアップ作成に失敗しました: " + e.getMessage());
            }
            getLogger().info("config.yml のバージョンが古いか未設定のため、最新の設定で自動更新します...");
            saveResource("config.yml", true);
            reloadConfig();
        }

        // デフォルト設定スナップショットを読み込み、コマンド設定エディタを最新化
        YamlConfiguration defaults = new YamlConfiguration();
        try (InputStream in = getResource("config.yml")) {
            if (in != null) {
                defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            getLogger().warning("デフォルト config.yml の読み込みに失敗しました: " + e.getMessage());
        }
        this.configEditor = new GunConfigEditor(configFile.toPath(), getConfig(), defaults);
    }
}
