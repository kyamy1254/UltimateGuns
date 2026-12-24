package com.example.ultimateguns.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GunConfigEditor の一時編集(temp)・保存(save)・リセット・差分・バリデーションの単体テスト
 */
class GunConfigEditorTest {

    @TempDir
    Path tempDir;

    private GunConfigEditor createEditor(Path configPath) throws IOException {
        YamlConfiguration defaults = new YamlConfiguration();
        defaults.set("config-version", 10);
        defaults.set("prefix", "&8[&6UltimateGuns&8]&r");
        defaults.set("guns.pistol.damage", 6.0);
        defaults.set("guns.pistol.cooldown-ticks", 10);
        defaults.set("guns.pistol.ads-zoom-level", 1);
        defaults.set("guns.pistol.ammo-type", "PISTOL_AMMO");
        defaults.set("guns.pistol.lore", List.of("&7ダメージ: &c{damage}"));
        defaults.set("damage.falloff-enabled", true);
        defaults.set("damage.falloff-rate", 0.5);
        defaults.set("effects.muzzle-flash-level", "NORMAL");
        defaults.set("effects.muzzle-smoke-level", "NORMAL");
        defaults.set("effects.ads-self-muzzle-level", "LOW");
        defaults.set("hud.enabled", true);
        defaults.save(configPath.toFile());

        YamlConfiguration working = YamlConfiguration.loadConfiguration(configPath.toFile());
        return new GunConfigEditor(configPath, working, defaults);
    }

    @Test
    @DisplayName("temp編集はメモリのみ反映され、saveTemporaryでファイルへ一括保存される")
    void tempEditAndSaveTemporaryPersistCleanly() throws IOException {
        Path cfg = tempDir.resolve("config.yml");
        GunConfigEditor editor = createEditor(cfg);

        // config-version や lore は編集キーから除外される
        assertFalse(editor.allKeys().contains("config-version"));
        assertFalse(editor.allKeys().contains("guns.pistol.lore"));

        // temp 編集
        GunConfigEditor.EditResult res = editor.edit("guns.pistol.damage", "8.5", GunConfigEditor.PersistenceMode.TEMP);
        assertEquals(6.0, (double) res.previousValue(), 1e-6);
        assertEquals(8.5, (double) res.info().currentValue(), 1e-6);
        assertTrue(res.info().temporary());
        assertTrue(res.info().modifiedFromDefault());

        // ファイル上はまだ 6.0 のまま
        assertEquals(6.0, YamlConfiguration.loadConfiguration(cfg.toFile()).getDouble("guns.pistol.damage"), 1e-6);
        assertEquals(1, editor.diff().size());

        // 一括保存
        GunConfigEditor.SaveResult saved = editor.saveTemporary();
        assertEquals(1, saved.savedKeyCount());
        assertEquals(8.5, YamlConfiguration.loadConfiguration(cfg.toFile()).getDouble("guns.pistol.damage"), 1e-6);
        assertFalse(editor.inspect("guns.pistol.damage").orElseThrow().temporary());
        assertTrue(editor.inspect("guns.pistol.damage").orElseThrow().modifiedFromDefault());
    }

    @Test
    @DisplayName("マズルフラッシュ・煙レベル設定とリセットおよびバリデーションが正しく動作する")
    void effectLevelsResetAndValidationWork() throws IOException {
        Path cfg = tempDir.resolve("config.yml");
        GunConfigEditor editor = createEditor(cfg);

        // 小文字入力も大文字へ正規化されて保存される
        GunConfigEditor.EditResult edit = editor.edit("effects.muzzle-flash-level", "none", GunConfigEditor.PersistenceMode.SAVE);
        assertEquals("NONE", edit.info().currentValue());
        assertFalse(edit.info().temporary());
        assertEquals("NONE", YamlConfiguration.loadConfiguration(cfg.toFile()).getString("effects.muzzle-flash-level"));

        // リセットで既定値 NORMAL へ戻る
        GunConfigEditor.EditResult reset = editor.reset("effects.muzzle-flash-level", GunConfigEditor.PersistenceMode.SAVE);
        assertEquals("NORMAL", reset.info().currentValue());
        assertFalse(reset.info().modifiedFromDefault());

        // 不正値（範囲外・型不一致・不正Enum）は例外を投げ、値を壊さない
        assertThrows(IllegalArgumentException.class,
                () -> editor.edit("effects.muzzle-flash-level", "ULTRA", GunConfigEditor.PersistenceMode.TEMP));
        assertThrows(IllegalArgumentException.class,
                () -> editor.edit("effects.ads-self-muzzle-level", "HIGH", GunConfigEditor.PersistenceMode.TEMP));
        assertThrows(IllegalArgumentException.class,
                () -> editor.edit("guns.pistol.ads-zoom-level", "9", GunConfigEditor.PersistenceMode.TEMP));
        assertThrows(IllegalArgumentException.class,
                () -> editor.edit("guns.pistol.damage", "-1.0", GunConfigEditor.PersistenceMode.TEMP));
        assertThrows(IllegalArgumentException.class,
                () -> editor.edit("damage.falloff-rate", "1.5", GunConfigEditor.PersistenceMode.TEMP));
        assertThrows(IllegalArgumentException.class,
                () -> editor.edit("hud.enabled", "maybe", GunConfigEditor.PersistenceMode.TEMP));
    }

    @Test
    @DisplayName("値補完候補とフィルタ一覧が期待通り返される")
    void suggestionsAndListFiltersWork() throws IOException {
        Path cfg = tempDir.resolve("config.yml");
        GunConfigEditor editor = createEditor(cfg);

        assertEquals(List.of("NONE", "LOW", "NORMAL", "HIGH"), editor.suggestValues("effects.muzzle-smoke-level"));
        assertEquals(List.of("NONE", "LOW", "NORMAL"), editor.suggestValues("effects.ads-self-muzzle-level"));
        assertEquals(List.of("true", "false"), editor.suggestValues("hud.enabled"));

        List<GunConfigEditor.SettingInfo> effectItems = editor.list("effects");
        assertEquals(3, effectItems.size());
        assertTrue(effectItems.stream().allMatch(i -> i.key().startsWith("effects.")));
    }

    @Test
    @DisplayName("実リソースのconfig.ymlが正常にYAMLパースでき、未使用キーが削除されADS設定が含まれる")
    void bundledConfigYamlIsValidAndCleaned() {
        java.io.File realConfig = new java.io.File("src/main/resources/config.yml");
        assertTrue(realConfig.exists());
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(realConfig);

        assertEquals(11, yaml.getInt("config-version"));
        assertEquals(0.35, yaml.getDouble("ads.spread-multiplier"), 1e-6);
        assertEquals(0.5, yaml.getDouble("ads.look-penalty-multiplier"), 1e-6);

        // 未使用設定が削除されていることを確認
        assertFalse(yaml.contains("guns.pistol.projectile-speed"));
        assertFalse(yaml.contains("guns.sniper.projectile-speed"));
        assertFalse(yaml.contains("guns.pistol.particle-shoot"));
        assertFalse(yaml.contains("guns.grenade_launcher.range"));
        assertFalse(yaml.contains("guns.rpg7.headshot-multiplier"));
        // 実際に使用する設定は維持されていることを確認
        assertTrue(yaml.contains("guns.rpg7.projectile-speed"));
        assertTrue(yaml.contains("guns.grenade_launcher.projectile-speed"));
        assertTrue(yaml.contains("guns.enfield_m1861.particle-shoot"));
    }
}
