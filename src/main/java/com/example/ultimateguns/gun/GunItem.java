package com.example.ultimateguns.gun;

import com.example.ultimateguns.UltimateGuns;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * 銃・弾薬アイテムの生成ユーティリティクラス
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

    private final UltimateGuns plugin;

    public GunItem(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    /**
     * 指定したGunTypeの銃アイテムを生成する
     * @param type 銃種
     * @return 銃アイテム
     */
    public ItemStack createGun(GunType type) {
        GunData data = plugin.getGunManager().getGunData(type);
        if (data == null) {
            throw new IllegalArgumentException("不明な銃種: " + type);
        }

        // 銃種ごとのマテリアル設定
        Material material = getMaterialForGun(type);
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        // 表示名の設定（アイテム名に初期弾数を表示）
        meta.displayName(toLegacyComponent(data.getDisplayName() + " &8[&e" + data.getMagazineSize() + " &8/ &7" + data.getMagazineSize() + "&8]"));

        // CustomModelData の設定 (リソースパック対応)
        if (data.getCustomModelData() > 0) {
            meta.setCustomModelData(data.getCustomModelData());
        }

        // Loreの設定（config から）
        List<String> loreStrings = plugin.getConfig().getStringList("guns." + type.getConfigKey() + ".lore");
        List<Component> lore = new ArrayList<>();
        for (String line : loreStrings) {
            lore.add(toLegacyComponent(line));
        }

        // 弾数情報を末尾に追加
        lore.add(toLegacyComponent(""));
        lore.add(toLegacyComponent("&7弾数: &f" + data.getMagazineSize() + "/" + data.getMagazineSize()));
        meta.lore(lore);

        // PersistentDataContainer に銃種・弾数を保存
        NamespacedKey gunTypeKey = new NamespacedKey(plugin, GUN_TYPE_KEY);
        NamespacedKey ammoCountKey = new NamespacedKey(plugin, AMMO_COUNT_KEY);
        meta.getPersistentDataContainer().set(gunTypeKey, PersistentDataType.STRING, type.getConfigKey());
        meta.getPersistentDataContainer().set(ammoCountKey, PersistentDataType.INTEGER, data.getMagazineSize());

        item.setItemMeta(meta);
        return item;
    }

    /**
     * 指定したAmmoTypeの弾薬アイテムを生成する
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

        ItemStack item = new ItemStack(material, Math.max(1, Math.min(amount, 64)));
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        meta.displayName(toLegacyComponent(displayName));

        List<Component> lore = new ArrayList<>();
        for (String line : loreStrings) {
            lore.add(toLegacyComponent(line));
        }
        meta.lore(lore);

        // PDCに弾薬種を保存
        NamespacedKey ammoTypeKey = new NamespacedKey(plugin, AMMO_TYPE_KEY);
        meta.getPersistentDataContainer().set(ammoTypeKey, PersistentDataType.STRING, ammoType.getConfigKey());

        int magazineSize = plugin.getConfig().getInt(configKey + ".magazine-size", 0);
        if (magazineSize > 0) {
            NamespacedKey magAmmoKey = new NamespacedKey(plugin, MAG_AMMO_KEY);
            NamespacedKey magMaxAmmoKey = new NamespacedKey(plugin, MAG_MAX_AMMO_KEY);
            meta.getPersistentDataContainer().set(magAmmoKey, PersistentDataType.INTEGER, magazineSize);
            meta.getPersistentDataContainer().set(magMaxAmmoKey, PersistentDataType.INTEGER, magazineSize);

            int cmdFull = plugin.getConfig().getInt(configKey + ".custom-model-data", 0);
            if (cmdFull > 0) {
                meta.setCustomModelData(cmdFull);
            }

            meta.displayName(toLegacyComponent(displayName + " &8[&e" + magazineSize + " &8/ &7" + magazineSize + "&8]"));
            lore.add(toLegacyComponent(""));
            lore.add(toLegacyComponent("&7残弾数: &f" + magazineSize + "/" + magazineSize));
            meta.lore(lore);
        }

        item.setItemMeta(meta);
        return item;
    }

    public boolean isMagazine(ItemStack item) {
        if (!isAmmo(item)) return false;
        ItemMeta meta = item.getItemMeta();
        NamespacedKey key = new NamespacedKey(plugin, MAG_AMMO_KEY);
        return meta.getPersistentDataContainer().has(key, PersistentDataType.INTEGER);
    }

    public int getMagazineAmmo(ItemStack item) {
        if (!isMagazine(item)) return 0;
        ItemMeta meta = item.getItemMeta();
        NamespacedKey key = new NamespacedKey(plugin, MAG_AMMO_KEY);
        Integer count = meta.getPersistentDataContainer().get(key, PersistentDataType.INTEGER);
        return count != null ? count : 0;
    }

    public int getMagazineMaxAmmo(ItemStack item) {
        if (!isMagazine(item)) return 0;
        ItemMeta meta = item.getItemMeta();
        NamespacedKey key = new NamespacedKey(plugin, MAG_MAX_AMMO_KEY);
        Integer max = meta.getPersistentDataContainer().get(key, PersistentDataType.INTEGER);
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

        NamespacedKey key = new NamespacedKey(plugin, MAG_AMMO_KEY);
        meta.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, count);

        String displayName = plugin.getConfig().getString(configKey + ".display-name", ammoType.getConfigKey());
        if (count <= 0) {
            meta.displayName(toLegacyComponent(displayName + " &8[&c" + count + " &8/ &7" + max + "&8]"));
            int cmdEmpty = plugin.getConfig().getInt(configKey + ".custom-model-data-empty", 0);
            if (cmdEmpty > 0) {
                meta.setCustomModelData(cmdEmpty);
            }
        } else {
            meta.displayName(toLegacyComponent(displayName + " &8[&e" + count + " &8/ &7" + max + "&8]"));
            int cmdFull = plugin.getConfig().getInt(configKey + ".custom-model-data", 0);
            if (cmdFull > 0) {
                meta.setCustomModelData(cmdFull);
            }
        }

        List<Component> lore = meta.lore();
        if (lore != null && !lore.isEmpty()) {
            lore.set(lore.size() - 1, toLegacyComponent("&7残弾数: &f" + count + "/" + max));
            meta.lore(lore);
        }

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
        NamespacedKey key = new NamespacedKey(plugin, GUN_TYPE_KEY);
        return meta.getPersistentDataContainer().has(key, PersistentDataType.STRING);
    }

    /**
     * アイテムから銃種を取得する
     * @param item 銃アイテム
     * @return GunType、銃でない場合はnull
     */
    public GunType getGunType(ItemStack item) {
        if (!isGun(item)) return null;
        ItemMeta meta = item.getItemMeta();
        NamespacedKey key = new NamespacedKey(plugin, GUN_TYPE_KEY);
        String typeKey = meta.getPersistentDataContainer().get(key, PersistentDataType.STRING);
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
        NamespacedKey key = new NamespacedKey(plugin, AMMO_COUNT_KEY);
        Integer count = meta.getPersistentDataContainer().get(key, PersistentDataType.INTEGER);
        return count != null ? count : 0;
    }

    /**
     * 銃アイテムの弾数を更新する
     * @param item 銃アイテム
     * @param count 新しい弾数
     */
    public void setAmmoCount(ItemStack item, int count) {
        if (!isGun(item)) return;
        ItemMeta meta = item.getItemMeta();
        NamespacedKey ammoCountKey = new NamespacedKey(plugin, AMMO_COUNT_KEY);
        meta.getPersistentDataContainer().set(ammoCountKey, PersistentDataType.INTEGER, count);

        // Loreの弾数表示も更新
        GunType type = getGunType(item);
        if (type != null) {
            GunData data = plugin.getGunManager().getGunData(type);
            if (data != null) {
                List<Component> lore = meta.lore();
                if (lore != null && !lore.isEmpty()) {
                    // 最後の弾数行を更新
                    lore.set(lore.size() - 1,
                            toLegacyComponent("&7弾数: &f" + count + "/" + data.getMagazineSize()));
                    meta.lore(lore);
                }
                // アイテムの表示名にも現在の弾数を表示
                boolean isReloading = plugin.getReloadManager().isReloadingItem(item);
                if (isReloading) {
                    meta.displayName(toLegacyComponent(data.getDisplayName() + " &8[&6⚡ 装填中... &e" + count + " &8/ &7" + data.getMagazineSize() + "&8]"));
                    if (data.getCustomModelDataReload() > 0) {
                        meta.setCustomModelData(data.getCustomModelDataReload());
                    }
                } else {
                    if (count <= 0) {
                        meta.displayName(toLegacyComponent(data.getDisplayName() + " &8[&c" + count + " &8/ &7" + data.getMagazineSize() + "&8]"));
                        if (data.getCustomModelDataEmpty() > 0) meta.setCustomModelData(data.getCustomModelDataEmpty());
                    } else {
                        meta.displayName(toLegacyComponent(data.getDisplayName() + " &8[&e" + count + " &8/ &7" + data.getMagazineSize() + "&8]"));
                        if (data.getCustomModelData() > 0) meta.setCustomModelData(data.getCustomModelData());
                    }
                }
            }
        }
        item.setItemMeta(meta);
    }

    /**
     * リロード開始/キャンセル時などにアイテム表示名とテクスチャ状態を更新する
     */
    public void setReloadingState(ItemStack item, boolean reloading) {
        if (!isGun(item)) return;
        ItemMeta meta = item.getItemMeta();
        GunType type = getGunType(item);
        if (type == null || meta == null) return;
        GunData data = plugin.getGunManager().getGunData(type);
        if (data == null) return;

        if (reloading) {
            meta.displayName(toLegacyComponent(data.getDisplayName() + " &8[&6⚡ RELOADING...&8]"));
            if (data.getCustomModelDataReload() > 0) {
                meta.setCustomModelData(data.getCustomModelDataReload());
            }
        } else {
            int count = getAmmoCount(item);
            if (count <= 0) {
                meta.displayName(toLegacyComponent(data.getDisplayName() + " &8[&c" + count + " &8/ &7" + data.getMagazineSize() + "&8]"));
                if (data.getCustomModelDataEmpty() > 0) meta.setCustomModelData(data.getCustomModelDataEmpty());
            } else {
                meta.displayName(toLegacyComponent(data.getDisplayName() + " &8[&e" + count + " &8/ &7" + data.getMagazineSize() + "&8]"));
                if (data.getCustomModelData() > 0) meta.setCustomModelData(data.getCustomModelData());
            }
        }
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
        NamespacedKey key = new NamespacedKey(plugin, AMMO_TYPE_KEY);
        return meta.getPersistentDataContainer().has(key, PersistentDataType.STRING);
    }

    /**
     * アイテムから弾薬種を取得する
     * @param item 弾薬アイテム
     * @return AmmoType、弾薬でない場合はnull
     */
    public AmmoType getAmmoType(ItemStack item) {
        if (!isAmmo(item)) return null;
        ItemMeta meta = item.getItemMeta();
        NamespacedKey key = new NamespacedKey(plugin, AMMO_TYPE_KEY);
        String typeKey = meta.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return AmmoType.fromConfigKey(typeKey);
    }

    /**
     * 銃種に対応するマテリアルを返す
     */
    private Material getMaterialForGun(GunType type) {
        return switch (type) {
            case PISTOL -> Material.IRON_HOE;
            case SHOTGUN -> Material.GOLDEN_HOE;
            case SNIPER -> Material.DIAMOND_HOE;
            case SMG -> Material.STONE_HOE;
        };
    }

    /**
     * レガシーカラーコード文字列をAdventureコンポーネントに変換する
     * @param text カラーコード付き文字列
     * @return Adventure Component
     */
    private Component toLegacyComponent(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }
}
