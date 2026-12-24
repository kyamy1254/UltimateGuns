package com.example.ultimateguns.gun;

import com.example.ultimateguns.UltimateGuns;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.inventory.meta.components.UseCooldownComponent;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 銃・弾薬アイテムの生成およびメタデータ操作ユーティリティクラス
 */
public class GunItem {

    /** PDCキー: 銃種識別 */
    public static final String GUN_TYPE_KEY = "gun_type";
    /** PDCキー: 現在の弾数 */
    public static final String AMMO_COUNT_KEY = "ammo_count";
    /** PDCキー: 弾薬種識別 */
    public static final String AMMO_TYPE_KEY = "ammo_type";
    /** PDCキー: マガジン残弾数 */
    public static final String MAG_AMMO_KEY = "mag_ammo";
    /** PDCキー: マガジン最大弾数 */
    public static final String MAG_MAX_AMMO_KEY = "mag_max_ammo";
    /** マガジンの最大スタック数 */
    public static final int MAX_MAGAZINE_STACK_SIZE = 16;

    private final UltimateGuns plugin;
    private final NamespacedKey gunTypeKey;
    private final NamespacedKey ammoCountKey;
    private final NamespacedKey ammoTypeKey;
    private final NamespacedKey magAmmoKey;
    private final NamespacedKey magMaxAmmoKey;
    private final Map<GunType, NamespacedKey> cooldownGroupKeys = new EnumMap<>(GunType.class);

    public GunItem(UltimateGuns plugin) {
        this.plugin = plugin;
        this.gunTypeKey = new NamespacedKey(plugin, GUN_TYPE_KEY);
        this.ammoCountKey = new NamespacedKey(plugin, AMMO_COUNT_KEY);
        this.ammoTypeKey = new NamespacedKey(plugin, AMMO_TYPE_KEY);
        this.magAmmoKey = new NamespacedKey(plugin, MAG_AMMO_KEY);
        this.magMaxAmmoKey = new NamespacedKey(plugin, MAG_MAX_AMMO_KEY);
        for (GunType type : GunType.values()) {
            cooldownGroupKeys.put(type, new NamespacedKey(plugin, "gun_" + type.getConfigKey()));
        }
    }

    /**
     * 銃種固有のUseCooldownグループキーを返す
     * @param type 銃種
     * @return グループキー
     */
    public NamespacedKey getCooldownGroupKey(GunType type) {
        return cooldownGroupKeys.get(type);
    }

    /**
     * 銃アイテムのUseCooldownComponentを設定する（銃種ごとの独立クールダウン表示用）
     */
    public void applyCooldownGroup(ItemMeta meta, GunType type, GunData data) {
        if (meta == null || type == null || data == null) return;
        UseCooldownComponent cooldown = meta.getUseCooldown();
        cooldown.setCooldownGroup(getCooldownGroupKey(type));
        cooldown.setCooldownSeconds(Math.max(0.05f, data.getCooldownTicks() / 20.0f));
        meta.setUseCooldown(cooldown);
    }

    /**
     * CustomModelDataComponentに数値（floats）と文字列（strings）の両方を設定する
     * crossbow.json等のrange_dispatchと染料系selectの両方に互換性を持たせる
     * @param meta 対象ItemMeta
     * @param cmd カスタムモデルデータ値
     */
    public void applyCustomModelData(ItemMeta meta, int cmd) {
        if (meta == null || cmd <= 0) return;
        CustomModelDataComponent comp = meta.getCustomModelDataComponent();
        comp.setFloats(List.of((float) cmd));
        comp.setStrings(List.of(String.valueOf(cmd)));
        meta.setCustomModelDataComponent(comp);
    }

    /**
     * ItemMetaから設定済みのカスタムモデルデータ整数値を取得する
     * @param meta 対象ItemMeta
     * @return 設定値、未設定時は0
     */
    public int getCustomModelDataValue(ItemMeta meta) {
        if (meta == null || !meta.hasCustomModelDataComponent()) return 0;
        CustomModelDataComponent comp = meta.getCustomModelDataComponent();
        List<Float> floats = comp.getFloats();
        if (!floats.isEmpty()) {
            return Math.round(floats.get(0));
        }
        List<String> strings = comp.getStrings();
        if (!strings.isEmpty()) {
            try {
                return Integer.parseInt(strings.get(0));
            } catch (NumberFormatException ignored) {
            }
        }
        return 0;
    }

    /**
     * 銃アイテムにADSモデル表示フラグ (flags[0]) が立っているか判定する
     */
    public boolean isAdsModelState(ItemStack item) {
        if (!isGun(item)) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasCustomModelDataComponent()) return false;
        List<Boolean> flags = meta.getCustomModelDataComponent().getFlags();
        return !flags.isEmpty() && Boolean.TRUE.equals(flags.get(0));
    }

    /**
     * 銃アイテムのADSモデル表示フラグ (CustomModelDataComponent.flags[0]) を切り替える
     * 状態が変わらない場合はItemMetaを書き換えない（不要な再装備モーションを防止）
     */
    public void setAdsModelState(ItemStack item, boolean ads) {
        if (!isGun(item)) return;
        if (isAdsModelState(item) == ads) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        CustomModelDataComponent comp = meta.getCustomModelDataComponent();
        comp.setFlags(List.of(ads));
        meta.setCustomModelDataComponent(comp);
        item.setItemMeta(meta);
    }

    /**
     * 指定したGunTypeの銃アイテムを生成する
     * 表示名は常に銃名のみ固定とし、残弾やリロード状態はアクションバーHUDへ集約する
     * @param type 銃種
     * @return 銃アイテム
     */
    public ItemStack createGun(GunType type) {
        GunData data = plugin.getGunManager().getGunData(type);
        if (data == null) {
            throw new IllegalArgumentException("不明な銃種: " + type);
        }

        Material material = getMaterialForGun(type);
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        // 銃本体はスタック不可にする
        meta.setMaxStackSize(1);

        // 銃種固有のクールダウングループを設定
        applyCooldownGroup(meta, type, data);

        // クロスボウの場合は常にチャージ状態（両手持ちエイムモーション）にする
        if (meta instanceof CrossbowMeta crossbowMeta) {
            crossbowMeta.addChargedProjectile(new ItemStack(Material.ARROW));
        }

        // 表示名は純粋な銃名のみに固定（動的ステータスはアクションバーHUDに表示）
        meta.displayName(toLegacyComponent(data.getDisplayName()));

        // CustomModelDataComponent の設定（ADSフラグは初期値false）
        applyCustomModelData(meta, data.getCustomModelData());
        CustomModelDataComponent initComp = meta.getCustomModelDataComponent();
        initComp.setFlags(List.of(false));
        meta.setCustomModelDataComponent(initComp);

        // Loreの設定（config から読み込み、プレースホルダーを展開）
        List<String> loreStrings = plugin.getConfig().getStringList("guns." + type.getConfigKey() + ".lore");
        List<Component> lore = new ArrayList<>();
        for (String line : loreStrings) {
            String formatted = applyGunPlaceholders(line, data);
            lore.add(toLegacyComponent(formatted));
        }

        // チェスト・インベントリ確認用の弾数情報をLore末尾に追加
        lore.add(toLegacyComponent(""));
        lore.add(toLegacyComponent("&7弾数: &f" + data.getMagazineSize() + "/" + data.getMagazineSize()));
        meta.lore(lore);

        // PersistentDataContainer に銃種・弾数を保存
        meta.getPersistentDataContainer().set(gunTypeKey, PersistentDataType.STRING, type.getConfigKey());
        meta.getPersistentDataContainer().set(ammoCountKey, PersistentDataType.INTEGER, data.getMagazineSize());

        item.setItemMeta(meta);
        return item;
    }

    /**
     * 指定したAmmoTypeの弾薬・マガジンアイテムを生成する
     * @param ammoType 弾薬種
     * @param amount 数量
     * @return 弾薬アイテム
     */
    public ItemStack createAmmo(AmmoType ammoType, int amount) {
        String configKey = "ammo." + ammoType.getConfigKey();
        String materialName = plugin.getConfig().getString(configKey + ".material", "IRON_NUGGET");
        String displayName = plugin.getConfig().getString(configKey + ".display-name", ammoType.getConfigKey());
        List<String> loreStrings = plugin.getConfig().getStringList(configKey + ".lore");

        Material material;
        try {
            material = Material.valueOf(materialName);
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("不明なマテリアル: " + materialName + " (デフォルトに戻します)");
            material = Material.IRON_NUGGET;
        }

        int safeAmount = Math.max(1, Math.min(amount, 64));
        ItemStack item = new ItemStack(material, safeAmount);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        meta.displayName(toLegacyComponent(displayName));

        List<Component> lore = new ArrayList<>();
        for (String line : loreStrings) {
            lore.add(toLegacyComponent(line));
        }
        meta.lore(lore);

        // PDCに弾薬種を保存
        meta.getPersistentDataContainer().set(ammoTypeKey, PersistentDataType.STRING, ammoType.getConfigKey());

        int cmd = plugin.getConfig().getInt(configKey + ".custom-model-data", 0);
        applyCustomModelData(meta, cmd);

        int magazineSize = plugin.getConfig().getInt(configKey + ".magazine-size", 0);
        if (magazineSize > 0) {
            meta.getPersistentDataContainer().set(magAmmoKey, PersistentDataType.INTEGER, magazineSize);
            meta.getPersistentDataContainer().set(magMaxAmmoKey, PersistentDataType.INTEGER, magazineSize);
            // マガジンは最大16個までスタック可能
            meta.setMaxStackSize(MAX_MAGAZINE_STACK_SIZE);

            meta.displayName(toLegacyComponent(displayName + " &8[&e" + magazineSize + " &8/ &7" + magazineSize + "&8]"));
            lore.add(toLegacyComponent(""));
            lore.add(toLegacyComponent("&7残弾数: &f" + magazineSize + "/" + magazineSize));
            meta.lore(lore);
        }

        item.setItemMeta(meta);
        if (magazineSize > 0 && safeAmount > MAX_MAGAZINE_STACK_SIZE) {
            item.setAmount(MAX_MAGAZINE_STACK_SIZE);
        }
        return item;
    }

    public boolean isMagazine(ItemStack item) {
        if (!isAmmo(item)) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        return meta.getPersistentDataContainer().has(magAmmoKey, PersistentDataType.INTEGER);
    }

    public int getMagazineAmmo(ItemStack item) {
        if (!isMagazine(item)) return 0;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return 0;
        Integer count = meta.getPersistentDataContainer().get(magAmmoKey, PersistentDataType.INTEGER);
        return count != null ? count : 0;
    }

    public int getMagazineMaxAmmo(ItemStack item) {
        if (!isMagazine(item)) return 0;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return 0;
        Integer max = meta.getPersistentDataContainer().get(magMaxAmmoKey, PersistentDataType.INTEGER);
        return max != null ? max : 0;
    }

    public void setMagazineAmmo(ItemStack item, int count) {
        if (!isMagazine(item)) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;

        AmmoType ammoType = getAmmoType(item);
        if (ammoType == null) return;

        String configKey = "ammo." + ammoType.getConfigKey();
        int max = getMagazineMaxAmmo(item);
        count = Math.max(0, Math.min(count, max));

        meta.getPersistentDataContainer().set(magAmmoKey, PersistentDataType.INTEGER, count);
        // マガジンは残弾数に関わらず最大16個までスタック可能（同一残弾のマガジン同士がスタックする）
        meta.setMaxStackSize(MAX_MAGAZINE_STACK_SIZE);

        String displayName = plugin.getConfig().getString(configKey + ".display-name", ammoType.getConfigKey());
        if (count <= 0) {
            meta.displayName(toLegacyComponent(displayName + " &8[&c" + count + " &8/ &7" + max + "&8]"));
            int cmdEmpty = plugin.getConfig().getInt(configKey + ".custom-model-data-empty", 0);
            applyCustomModelData(meta, cmdEmpty);
        } else {
            meta.displayName(toLegacyComponent(displayName + " &8[&e" + count + " &8/ &7" + max + "&8]"));
            int cmdFull = plugin.getConfig().getInt(configKey + ".custom-model-data", 0);
            applyCustomModelData(meta, cmdFull);
        }

        List<Component> lore = meta.lore();
        if (lore == null) {
            lore = new ArrayList<>();
        } else {
            lore = stripDefaultItalic(lore);
        }
        updateOrAppendLoreLine(lore, "残弾数:", toLegacyComponent("&7残弾数: &f" + count + "/" + max));
        meta.lore(lore);

        item.setItemMeta(meta);
    }

    /**
     * アイテムが銃かどうかを判定する
     * @param item 判定するアイテム
     * @return 銃であればtrue
     */
    public boolean isGun(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(gunTypeKey, PersistentDataType.STRING);
    }

    /**
     * アイテムから銃種を取得する
     * @param item 銃アイテム
     * @return GunType、銃でない場合はnull
     */
    public GunType getGunType(ItemStack item) {
        if (!isGun(item)) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;
        String typeKey = meta.getPersistentDataContainer().get(gunTypeKey, PersistentDataType.STRING);
        return GunType.fromConfigKey(typeKey);
    }

    /**
     * 銃アイテムの現在弾数を取得する
     * @param item 銃アイテム
     * @return 弾数
     */
    public int getAmmoCount(ItemStack item) {
        if (!isGun(item)) return 0;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return 0;
        Integer count = meta.getPersistentDataContainer().get(ammoCountKey, PersistentDataType.INTEGER);
        return count != null ? count : 0;
    }

    /**
     * 銃アイテムの弾数・Lore・モデル状態を更新する
     * 表示名は常に銃名のみに保ち、動的状態はアクションバーHUDへ委ねる
     * @param item 銃アイテム
     * @param count 新しい弾数
     */
    public void setAmmoCount(ItemStack item, int count) {
        if (!isGun(item)) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        meta.getPersistentDataContainer().set(ammoCountKey, PersistentDataType.INTEGER, count);

        GunType type = getGunType(item);
        if (type != null) {
            GunData data = plugin.getGunManager().getGunData(type);
            if (data != null) {
                // 旧バージョン個体のクリーンアップを兼ねて表示名を純粋な銃名へ統一
                meta.displayName(toLegacyComponent(data.getDisplayName()));
                if (!meta.hasUseCooldown()) {
                    applyCooldownGroup(meta, type, data);
                }

                List<Component> lore = meta.lore();
                if (lore == null) {
                    lore = new ArrayList<>();
                } else {
                    lore = stripDefaultItalic(lore);
                }
                updateOrAppendLoreLine(lore, "弾数:", toLegacyComponent("&7弾数: &f" + count + "/" + data.getMagazineSize()));
                meta.lore(lore);

                boolean isReloading = plugin.getReloadManager().isReloadingItem(item);
                if (isReloading) {
                    applyCustomModelData(meta, data.getCustomModelDataReload());
                } else if (count <= 0) {
                    applyCustomModelData(meta, data.getCustomModelDataEmpty());
                } else {
                    applyCustomModelData(meta, data.getCustomModelData());
                }
            }
        }
        item.setItemMeta(meta);
    }

    /**
     * リロード開始/キャンセル時などに銃のテクスチャ状態のみを更新する
     * （アイテム表示名は書き換えず、リロード中メッセージはアクションバーHUDで表示する）
     */
    public void setReloadingState(ItemStack item, boolean reloading) {
        if (!isGun(item)) return;
        ItemMeta meta = item.getItemMeta();
        GunType type = getGunType(item);
        if (type == null || meta == null) return;
        GunData data = plugin.getGunManager().getGunData(type);
        if (data == null) return;

        // 旧バージョンの [⚡ RELOADING...] 表記等が残っていた場合も純粋な銃名へ復元（非イタリック）
        meta.displayName(toLegacyComponent(data.getDisplayName()));
        List<Component> existingLore = meta.lore();
        if (existingLore != null && !existingLore.isEmpty()) {
            meta.lore(stripDefaultItalic(existingLore));
        }
        if (!meta.hasUseCooldown()) {
            applyCooldownGroup(meta, type, data);
        }

        if (reloading) {
            applyCustomModelData(meta, data.getCustomModelDataReload());
        } else {
            int count = getAmmoCount(item);
            if (count <= 0) {
                applyCustomModelData(meta, data.getCustomModelDataEmpty());
            } else {
                applyCustomModelData(meta, data.getCustomModelData());
            }
        }
        // リロード開始・終了時はADSフラグを確実にオフにする
        CustomModelDataComponent reloadComp = meta.getCustomModelDataComponent();
        reloadComp.setFlags(List.of(false));
        meta.setCustomModelDataComponent(reloadComp);
        item.setItemMeta(meta);
    }

    /**
     * アイテムが弾薬かどうかを判定する
     * @param item 判定するアイテム
     * @return 弾薬であればtrue
     */
    public boolean isAmmo(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(ammoTypeKey, PersistentDataType.STRING);
    }

    /**
     * アイテムから弾薬種を取得する
     * @param item 弾薬アイテム
     * @return AmmoType、弾薬でない場合はnull
     */
    public AmmoType getAmmoType(ItemStack item) {
        if (!isAmmo(item)) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;
        String typeKey = meta.getPersistentDataContainer().get(ammoTypeKey, PersistentDataType.STRING);
        return AmmoType.fromConfigKey(typeKey);
    }

    /**
     * 銃のLore文字列内のプレースホルダーをGunDataの値で置換する
     */
    private String applyGunPlaceholders(String line, GunData data) {
        return line
                .replace("{damage}", formatNumber(data.getDamage()))
                .replace("{pellets}", String.valueOf(data.getPellets()))
                .replace("{headshot}", formatNumber(data.getHeadshotMultiplier()))
                .replace("{range}", formatNumber(data.getRange()))
                .replace("{magazine}", String.valueOf(data.getMagazineSize()));
    }

    private String formatNumber(double value) {
        if (value == Math.floor(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }

    /**
     * Loreの末尾から指定キーワードを含む行を検索して更新する（見つからない場合は追記）
     */
    private void updateOrAppendLoreLine(List<Component> lore, String marker, Component newLine) {
        PlainTextComponentSerializer plain = PlainTextComponentSerializer.plainText();
        for (int i = lore.size() - 1; i >= 0; i--) {
            if (plain.serialize(lore.get(i)).contains(marker)) {
                lore.set(i, newLine);
                return;
            }
        }
        if (!lore.isEmpty()) {
            lore.add(toLegacyComponent(""));
        }
        lore.add(newLine);
    }

    /**
     * 銃種に対応するマテリアルを返す
     */
    private Material getMaterialForGun(GunType type) {
        return Material.CROSSBOW;
    }

    /**
     * レガシーカラーコード文字列をアイテム名・Lore用の非イタリック Adventure コンポーネントに変換する
     * Minecraft のデフォルト斜体（italic: true）を明示的に無効化し、&o が指定された箇所のみ斜体を維持する
     * @param text カラーコード付き文字列
     * @return 非イタリック設定済みの Adventure Component
     */
    public static Component toItemComponent(String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty().decoration(TextDecoration.ITALIC, false);
        }
        return LegacyComponentSerializer.legacyAmpersand()
                .deserialize(text)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /**
     * 既存アイテムの Lore 各行からデフォルトの斜体継承を取り除く
     */
    public static List<Component> stripDefaultItalic(List<Component> lore) {
        List<Component> normalized = new ArrayList<>(lore.size());
        for (Component line : lore) {
            normalized.add(line == null
                    ? Component.empty().decoration(TextDecoration.ITALIC, false)
                    : line.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        }
        return normalized;
    }

    /**
     * レガシーカラーコード文字列をアイテム表示用 Adventure コンポーネントに変換する
     * @param text カラーコード付き文字列
     * @return 非イタリック設定済みの Adventure Component
     */
    private Component toLegacyComponent(String text) {
        return toItemComponent(text);
    }
}
