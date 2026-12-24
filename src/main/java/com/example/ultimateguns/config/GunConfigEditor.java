package com.example.ultimateguns.config;

import com.example.ultimateguns.gun.AmmoType;
import com.example.ultimateguns.gun.GunType;
import org.bukkit.Material;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * config.yml の設定項目をゲーム内コマンドから安全に閲覧・検証付き編集（一時反映 temp / 永続保存 save）・リセットするエディタ
 * EnhancedEnchantBook の ConfigEditor 設計に準拠
 */
public final class GunConfigEditor {

    /** 変更の反映方式 */
    public enum PersistenceMode {
        TEMP,
        SAVE
    }

    /** 設定項目のスナップショット情報 */
    public record SettingInfo(
            String key,
            Object currentValue,
            Object defaultValue,
            Object persistedValue,
            String typeName,
            String description,
            boolean modifiedFromDefault,
            boolean temporary
    ) {}

    /** 編集・リセット操作の結果 */
    public record EditResult(SettingInfo info, Object previousValue, PersistenceMode mode) {}

    /** 一時変更の一括保存結果 */
    public record SaveResult(int savedKeyCount, String fileName) {}

    private static final Set<String> EXCLUDED_KEYS = Set.of("config-version");
    private static final List<String> EFFECT_LEVEL_CHOICES = List.of("NONE", "LOW", "NORMAL", "HIGH");
    private static final List<String> ADS_SELF_LEVEL_CHOICES = List.of("NONE", "LOW", "NORMAL");
    private static final String FILE_NAME = "config.yml";

    private final Path configFilePath;
    private final FileConfiguration working;
    private final YamlConfiguration persisted;
    private final YamlConfiguration defaults;

    public GunConfigEditor(Path configFilePath, FileConfiguration working, YamlConfiguration defaults) {
        this.configFilePath = Objects.requireNonNull(configFilePath, "configFilePath");
        this.working = Objects.requireNonNull(working, "working");
        this.defaults = defaults != null ? cloneScalarYaml(defaults) : new YamlConfiguration();
        this.persisted = cloneScalarYaml(working);
    }

    /**
     * 編集可能な全スカラー設定キーを昇順で返す
     */
    public List<String> allKeys() {
        TreeSet<String> keys = new TreeSet<>();
        collectEditableKeys(defaults, keys);
        collectEditableKeys(persisted, keys);
        collectEditableKeys(working, keys);
        return List.copyOf(keys);
    }

    private static void collectEditableKeys(Configuration source, Set<String> out) {
        if (source == null) return;
        for (String key : source.getKeys(true)) {
            if (isExcludedKey(key)) continue;
            Object val = source.get(key);
            if (val instanceof ConfigurationSection || val instanceof List<?>) {
                continue;
            }
            out.add(key);
        }
    }

    private static boolean isExcludedKey(String key) {
        if (key == null || key.isBlank()) return true;
        if (EXCLUDED_KEYS.contains(key)) return true;
        return key.endsWith(".lore");
    }

    /**
     * 指定キーの詳細情報を取得する
     */
    public Optional<SettingInfo> inspect(String rawKey) {
        String key = resolveKey(rawKey);
        if (key == null) return Optional.empty();
        return Optional.of(buildInfo(key));
    }

    /**
     * フィルタ条件に一致する設定項目一覧を返す（null / 空 / "all" で全件）
     */
    public List<SettingInfo> list(String filter) {
        String norm = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        boolean showAll = norm.isEmpty() || "all".equals(norm);
        List<SettingInfo> results = new ArrayList<>();
        for (String key : allKeys()) {
            if (!showAll && !matchesFilter(key, norm)) {
                continue;
            }
            results.add(buildInfo(key));
        }
        return results;
    }

    private static boolean matchesFilter(String key, String normFilter) {
        String lower = key.toLowerCase(Locale.ROOT);
        if (Set.of("guns", "ammo", "damage", "ads", "effects", "hud").contains(normFilter)) {
            return lower.startsWith(normFilter + ".");
        }
        return lower.startsWith(normFilter) || lower.contains(normFilter);
    }

    /**
     * 既定値と異なる項目、または未保存の一時変更中項目の一覧を返す
     */
    public List<SettingInfo> diff() {
        List<SettingInfo> changed = new ArrayList<>();
        for (String key : allKeys()) {
            SettingInfo info = buildInfo(key);
            if (info.temporary() || info.modifiedFromDefault()) {
                changed.add(info);
            }
        }
        return changed;
    }

    /**
     * 指定キーに新しい値を検証付きで適用する
     * 失敗時はメモリ上の値もファイルも変更せず例外を送出する
     */
    public EditResult edit(String rawKey, String rawValue, PersistenceMode mode) throws IOException {
        Objects.requireNonNull(mode, "mode");
        String key = requireKey(rawKey);
        Object previousValue = working.get(key);
        Object sample = resolveExpectedSample(key, previousValue);
        Object parsedValue = parseAndValidate(key, rawValue, sample);

        if (mode == PersistenceMode.SAVE) {
            YamlConfiguration diskNext = loadDiskBase();
            diskNext.set(key, parsedValue);
            diskNext.save(configFilePath.toFile());
            persisted.set(key, parsedValue);
        }

        working.set(key, parsedValue);
        return new EditResult(buildInfo(key), previousValue, mode);
    }

    /**
     * 指定キーを既定値（デフォルト config.yml の値）へ戻す
     */
    public EditResult reset(String rawKey, PersistenceMode mode) throws IOException {
        Objects.requireNonNull(mode, "mode");
        String key = requireKey(rawKey);
        if (!defaults.contains(key, true)) {
            throw new IllegalArgumentException("この項目には既定値が定義されていません: " + key);
        }
        Object defaultValue = defaults.get(key);
        Object previousValue = working.get(key);

        if (mode == PersistenceMode.SAVE) {
            YamlConfiguration diskNext = loadDiskBase();
            diskNext.set(key, defaultValue);
            diskNext.save(configFilePath.toFile());
            persisted.set(key, defaultValue);
        }

        working.set(key, defaultValue);
        return new EditResult(buildInfo(key), previousValue, mode);
    }

    /**
     * メモリ上の一時変更をすべて config.yml へ一括保存する
     */
    public SaveResult saveTemporary() throws IOException {
        List<String> tempKeys = new ArrayList<>();
        for (String key : allKeys()) {
            Object cur = working.get(key);
            Object saved = persisted.get(key);
            if (!valuesEqual(cur, saved)) {
                tempKeys.add(key);
            }
        }
        if (tempKeys.isEmpty()) {
            return new SaveResult(0, FILE_NAME);
        }

        YamlConfiguration diskNext = loadDiskBase();
        for (String key : tempKeys) {
            Object val = working.get(key);
            diskNext.set(key, val);
        }
        diskNext.save(configFilePath.toFile());

        for (String key : tempKeys) {
            persisted.set(key, working.get(key));
        }
        return new SaveResult(tempKeys.size(), FILE_NAME);
    }

    /**
     * 指定キーに対する TAB 補完用の値候補リストを返す
     */
    public List<String> suggestValues(String rawKey) {
        String key = resolveKey(rawKey);
        if (key == null) return List.of();

        Object cur = working.get(key);
        Object def = defaults.get(key);
        Object sample = resolveExpectedSample(key, cur);

        if (sample instanceof Boolean) {
            return List.of("true", "false");
        }
        if (key.endsWith(".ammo-type")) {
            return Arrays.stream(AmmoType.values()).map(AmmoType::getConfigKey).toList();
        }
        if (key.endsWith(".ads-zoom-level")) {
            return List.of("0", "1", "2", "3", "4", "5");
        }
        if (key.equals("effects.muzzle-flash-level") || key.equals("effects.muzzle-smoke-level")) {
            return EFFECT_LEVEL_CHOICES;
        }
        if (key.equals("effects.ads-self-muzzle-level")) {
            return ADS_SELF_LEVEL_CHOICES;
        }
        if (key.endsWith(".material")) {
            LinkedHashSet<String> choices = new LinkedHashSet<>();
            addChoice(choices, cur);
            addChoice(choices, def);
            choices.addAll(List.of("IRON_NUGGET", "GOLD_NUGGET", "PAPER", "RED_DYE", "YELLOW_DYE", "BLUE_DYE", "GREEN_DYE", "FIREWORK_STAR"));
            return List.copyOf(choices);
        }

        LinkedHashSet<String> choices = new LinkedHashSet<>();
        addChoice(choices, cur);
        addChoice(choices, def);
        return List.copyOf(choices);
    }

    /**
     * 指定キーの日本語説明文を返す
     */
    public static String describe(String key) {
        if (key == null) return "";
        return switch (key) {
            case "prefix" -> "チャットメッセージの先頭に付くプラグインプレフィックス。";
            case "damage.falloff-enabled" -> "距離によるダメージ減衰を有効にするか。";
            case "damage.falloff-rate" -> "最大射程時のダメージ減衰率（0.0=減衰なし〜1.0=最大射程で0）。";
            case "ads.spread-multiplier" -> "ADS（Shift覗き込み）中の基礎ブレ倍率（0.0〜1.0、小さいほど高精度）。";
            case "ads.look-penalty-multiplier" -> "ADS中の視点移動ブレペナルティ軽減倍率（0.0〜1.0）。";
            case "effects.enable-camera-recoil" -> "発砲時に視点角度（カメラ）を跳ね上げる反動を有効にするか。";
            case "effects.enable-knockback-recoil" -> "発砲時にプレイヤーを後方へ押し戻す物理反動を有効にするか。";
            case "effects.knockback-recoil-strength" -> "物理ノックバック反動の基準強度（0.0以上）。";
            case "effects.shoot-volume" -> "発砲音の基準音量（0.0以上）。";
            case "effects.shoot-pitch" -> "発砲音の基準ピッチ（0.5〜2.0）。";
            case "effects.reload-complete-sound" -> "リロード完了時に再生するサウンド名。";
            case "effects.cooldown-finish-sound" -> "長クールダウン完了時（コッキング終了時）に再生するサウンド名。";
            case "effects.muzzle-flash-level" -> "マズルフラッシュの強さ（NONE=なし / LOW=控えめ / NORMAL=標準 / HIGH=強め）。";
            case "effects.muzzle-smoke-level" -> "発砲時の煙（銃煙・黒色火薬煙）の強さ（NONE=なし / LOW=控えめ / NORMAL=標準 / HIGH=強め）。";
            case "effects.ads-self-muzzle-level" -> "ADS中の発砲者本人視点でのマズル演出上限（NONE=非表示 / LOW=控えめ / NORMAL=通常）。";
            case "hud.enabled" -> "銃・マガジン保持時の常時アクションバー HUD を有効にするか。";
            case "hud.update-interval-ticks" -> "アクションバー HUD の更新間隔（tick、1以上・20tick=1秒）。";
            default -> describeDynamicKey(key);
        };
    }

    private static String describeDynamicKey(String key) {
        if (key.startsWith("guns.")) {
            String rest = key.substring("guns.".length());
            int dot = rest.indexOf('.');
            if (dot > 0) {
                String gunId = rest.substring(0, dot);
                String param = rest.substring(dot + 1);
                String label = gunLabel(gunId);
                return switch (param) {
                    case "display-name" -> "[" + label + "] アイテム・HUD に表示される銃名（&カラーコード対応）。";
                    case "damage" -> "[" + label + "] 1発（散弾は1ペレット）あたりの基礎ダメージ（0以上）。";
                    case "cooldown-ticks" -> "[" + label + "] 発砲間隔クールダウン（tick、1以上・20tick=1秒）。";
                    case "range" -> "[" + label + "] 最大射程距離（ブロック単位、0より大きい値）。";
                    case "ammo-type" -> "[" + label + "] 消費する弾薬・マガジン種別（AmmoType名）。";
                    case "ammo-per-shot" -> "[" + label + "] 1射撃あたりの消費弾数（1以上）。";
                    case "magazine-size" -> "[" + label + "] マガジン最大装弾数（1以上）。";
                    case "reload-ticks" -> "[" + label + "] リロード所要時間（tick、1以上・20tick=1秒）。";
                    case "spread" -> "[" + label + "] 基礎弾道ブレ（スプレッド値、0以上）。";
                    case "penalty-look" -> "[" + label + "] 視点移動時の精度ペナルティ係数（0以上）。";
                    case "penalty-move" -> "[" + label + "] 歩行時の精度ペナルティ係数（0以上）。";
                    case "penalty-sprint" -> "[" + label + "] ダッシュ時の精度ペナルティ係数（0以上）。";
                    case "penalty-jump" -> "[" + label + "] ジャンプ・空中時の精度ペナルティ係数（0以上）。";
                    case "pellets" -> "[" + label + "] 1射撃で同時に発射する散弾ペレット数（1以上）。";
                    case "projectile-speed" -> "[" + label + "] ロケット・グレネード等の初速（0より大きい値）。";
                    case "custom-model-data" -> "[" + label + "] 通常状態の CustomModelData 値（0以上）。";
                    case "custom-model-data-empty" -> "[" + label + "] 弾切れ／コッキング状態の CustomModelData 値（0以上）。";
                    case "custom-model-data-reload" -> "[" + label + "] リロード状態の CustomModelData 値（0以上）。";
                    case "recoil-pitch" -> "[" + label + "] 発砲時の縦反動（上方向ピッチ量、0以上）。";
                    case "recoil-yaw" -> "[" + label + "] 発砲時の横反動（左右ブレ幅、0以上）。";
                    case "headshot-multiplier" -> "[" + label + "] ヘッドショット時のダメージ倍率（0以上）。";
                    case "ads-zoom-level" -> "[" + label + "] ADS 覗き込み時のズーム段階（0=なし〜5=最大）。";
                    case "incremental-reload" -> "[" + label + "] 1発ずつ装填し射撃で中断できる単発装填方式にするか。";
                    case "sound-shoot" -> "[" + label + "] 発砲時に再生するサウンド名。";
                    case "sound-reload" -> "[" + label + "] リロード開始時に再生するサウンド名。";
                    case "particle-shoot" -> "[" + label + "] 発砲時に銃口から出る追加パーティクル名。";
                    default -> "[" + label + "] 設定項目: " + param;
                };
            }
        }
        if (key.startsWith("ammo.")) {
            String rest = key.substring("ammo.".length());
            int dot = rest.indexOf('.');
            if (dot > 0) {
                String ammoId = rest.substring(0, dot);
                String param = rest.substring(dot + 1);
                return switch (param) {
                    case "display-name" -> "[" + ammoId + "] 弾薬・マガジンのアイテム表示名。";
                    case "material" -> "[" + ammoId + "] アイテムのベースマテリアル名。";
                    case "custom-model-data" -> "[" + ammoId + "] 通常／装填済み状態の CustomModelData 値。";
                    case "custom-model-data-empty" -> "[" + ammoId + "] 空マガジン状態の CustomModelData 値。";
                    case "magazine-size" -> "[" + ammoId + "] マガジン最大容量（0=通常弾薬、1以上=マガジン式）。";
                    default -> "[" + ammoId + "] 設定項目: " + param;
                };
            }
        }
        return "設定項目: " + key;
    }

    private static String gunLabel(String gunId) {
        GunType type = GunType.fromConfigKey(gunId);
        if (type == null) return gunId;
        return switch (type) {
            case PISTOL -> "拳銃";
            case SHOTGUN -> "ショットガン";
            case SNIPER -> "スナイパー";
            case SMG -> "SMG";
            case RPG7 -> "RPG-7";
            case GRENADE_LAUNCHER -> "グレネードランチャー";
            case ENFIELD_M1861 -> "M1861エンフィールド";
        };
    }

    /**
     * 値の表示用フォーマット
     */
    public static String formatValue(Object value) {
        return value == null ? "null" : String.valueOf(value);
    }

    private SettingInfo buildInfo(String key) {
        Object current = working.get(key);
        Object def = defaults.contains(key, true) ? defaults.get(key) : null;
        Object saved = persisted.contains(key, true) ? persisted.get(key) : null;
        Object sample = resolveExpectedSample(key, current);
        String typeName = resolveTypeName(sample);
        boolean modifiedFromDefault = def != null && !valuesEqual(current, def);
        boolean temporary = !valuesEqual(current, saved);
        return new SettingInfo(
                key,
                current,
                def,
                saved,
                typeName,
                describe(key),
                modifiedFromDefault,
                temporary
        );
    }

    private String resolveKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) return null;
        String trimmed = rawKey.trim();
        for (String candidate : allKeys()) {
            if (candidate.equalsIgnoreCase(trimmed)) {
                return candidate;
            }
        }
        return null;
    }

    private String requireKey(String rawKey) {
        String resolved = resolveKey(rawKey);
        if (resolved == null) {
            throw new IllegalArgumentException("不明な設定キーです: " + rawKey);
        }
        return resolved;
    }

    private Object resolveExpectedSample(String key, Object current) {
        if (defaults.contains(key, true)) {
            return defaults.get(key);
        }
        if (persisted.contains(key, true)) {
            return persisted.get(key);
        }
        return current;
    }

    private static String resolveTypeName(Object sample) {
        if (sample instanceof Boolean) return "boolean";
        if (sample instanceof Integer || sample instanceof Long) return "int";
        if (sample instanceof Double || sample instanceof Float) return "double";
        return "string";
    }

    private static Object parseAndValidate(String key, String rawValue, Object sample) {
        if (rawValue == null) {
            throw new IllegalArgumentException("値が空です。");
        }
        String trimmed = rawValue.trim();

        if (sample instanceof Boolean) {
            if ("true".equalsIgnoreCase(trimmed)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(trimmed)) return Boolean.FALSE;
            throw new IllegalArgumentException("true または false を指定してください: " + rawValue);
        }

        if (sample instanceof Integer || sample instanceof Long) {
            int val;
            try {
                val = Integer.parseInt(trimmed);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("整数を指定してください: " + rawValue);
            }
            validateIntRange(key, val);
            return val;
        }

        if (sample instanceof Double || sample instanceof Float) {
            double val;
            try {
                val = Double.parseDouble(trimmed);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("数値を指定してください: " + rawValue);
            }
            if (!Double.isFinite(val)) {
                throw new IllegalArgumentException("有限の数値を指定してください: " + rawValue);
            }
            validateDoubleRange(key, val);
            return val;
        }

        return validateAndNormalizeStringValue(key, trimmed);
    }

    private static void validateIntRange(String key, int val) {
        if (key.endsWith(".ads-zoom-level")) {
            if (val < 0 || val > 5) {
                throw new IllegalArgumentException("ads-zoom-level は 0〜5 の範囲で指定してください。");
            }
            return;
        }
        if (key.endsWith(".cooldown-ticks")
                || key.endsWith(".reload-ticks")
                || key.endsWith(".ammo-per-shot")
                || key.endsWith(".pellets")
                || key.equals("hud.update-interval-ticks")
                || (key.startsWith("guns.") && key.endsWith(".magazine-size"))) {
            if (val < 1) {
                throw new IllegalArgumentException(key + " は 1 以上の整数を指定してください。");
            }
            return;
        }
        if (key.endsWith(".custom-model-data")
                || key.endsWith(".custom-model-data-empty")
                || key.endsWith(".custom-model-data-reload")
                || (key.startsWith("ammo.") && key.endsWith(".magazine-size"))) {
            if (val < 0) {
                throw new IllegalArgumentException(key + " は 0 以上の整数を指定してください。");
            }
        }
    }

    private static void validateDoubleRange(String key, double val) {
        if (key.equals("damage.falloff-rate")
                || key.equals("ads.spread-multiplier")
                || key.equals("ads.look-penalty-multiplier")) {
            if (val < 0.0 || val > 1.0) {
                throw new IllegalArgumentException(key + " は 0.0〜1.0 の範囲で指定してください。");
            }
            return;
        }
        if (key.equals("effects.shoot-pitch")) {
            if (val < 0.5 || val > 2.0) {
                throw new IllegalArgumentException("effects.shoot-pitch は 0.5〜2.0 の範囲で指定してください。");
            }
            return;
        }
        if (key.endsWith(".range") || key.endsWith(".projectile-speed")) {
            if (val <= 0.0) {
                throw new IllegalArgumentException(key + " は 0 より大きい数値を指定してください。");
            }
            return;
        }
        if (val < 0.0) {
            throw new IllegalArgumentException(key + " は 0.0 以上の数値を指定してください。");
        }
    }

    private static String validateAndNormalizeStringValue(String key, String value) {
        if (value.isEmpty() && !key.equals("prefix")) {
            throw new IllegalArgumentException(key + " に空文字列は指定できません。");
        }
        if (key.equals("effects.muzzle-flash-level") || key.equals("effects.muzzle-smoke-level")) {
            String upper = value.toUpperCase(Locale.ROOT);
            if (!EFFECT_LEVEL_CHOICES.contains(upper)) {
                throw new IllegalArgumentException(key + " は NONE / LOW / NORMAL / HIGH のいずれかを指定してください: " + value);
            }
            return upper;
        }
        if (key.equals("effects.ads-self-muzzle-level")) {
            String upper = value.toUpperCase(Locale.ROOT);
            if (!ADS_SELF_LEVEL_CHOICES.contains(upper)) {
                throw new IllegalArgumentException(key + " は NONE / LOW / NORMAL のいずれかを指定してください: " + value);
            }
            return upper;
        }
        if (key.endsWith(".ammo-type")) {
            String upper = value.toUpperCase(Locale.ROOT);
            if (AmmoType.fromConfigKey(upper) == null) {
                throw new IllegalArgumentException("不明な弾薬種です: " + value);
            }
            return upper;
        }
        if (key.endsWith(".material")) {
            String upper = value.toUpperCase(Locale.ROOT);
            try {
                Material.valueOf(upper);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("不明なマテリアル名です: " + value);
            }
            return upper;
        }
        return value;
    }

    private YamlConfiguration loadDiskBase() {
        if (configFilePath.toFile().exists()) {
            return YamlConfiguration.loadConfiguration(configFilePath.toFile());
        }
        return cloneScalarYaml(persisted);
    }

    private static YamlConfiguration cloneScalarYaml(Configuration source) {
        YamlConfiguration copy = new YamlConfiguration();
        if (source == null) return copy;
        for (String key : source.getKeys(true)) {
            Object val = source.get(key);
            if (!(val instanceof ConfigurationSection)) {
                copy.set(key, val instanceof List<?> list ? new ArrayList<>(list) : val);
            }
        }
        return copy;
    }

    private static boolean valuesEqual(Object a, Object b) {
        if (Objects.equals(a, b)) return true;
        if (a instanceof Number na && b instanceof Number nb) {
            return Math.abs(na.doubleValue() - nb.doubleValue()) < 1e-9;
        }
        return false;
    }

    private static void addChoice(Set<String> choices, Object val) {
        if (val != null) {
            String s = String.valueOf(val);
            if (!s.contains(" ")) {
                choices.add(s);
            }
        }
    }
}
