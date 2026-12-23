package com.example.ultimateguns.manager;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.AmmoType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;

/**
 * 空のマガジンやショットガン散弾（バードショット）のクラフトレシピを管理するクラス
 */
public class RecipeManager {

    private final UltimateGuns plugin;
    private final NamespacedKey keyPistolEmpty;
    private final NamespacedKey keySmgEmpty;
    private final NamespacedKey keySniperEmpty;
    private final NamespacedKey keyShotgunBirdshot;
    private final NamespacedKey keyBullet9mm;
    private final NamespacedKey keyBullet50bmg;
    private final NamespacedKey keyBullet577;

    public RecipeManager(UltimateGuns plugin) {
        this.plugin = plugin;
        this.keyPistolEmpty = new NamespacedKey(plugin, "empty_pistol_mag");
        this.keySmgEmpty = new NamespacedKey(plugin, "empty_smg_mag");
        this.keySniperEmpty = new NamespacedKey(plugin, "empty_sniper_mag");
        this.keyShotgunBirdshot = new NamespacedKey(plugin, "shotgun_birdshot");
        this.keyBullet9mm = new NamespacedKey(plugin, "bullet_9mm");
        this.keyBullet50bmg = new NamespacedKey(plugin, "bullet_50bmg");
        this.keyBullet577 = new NamespacedKey(plugin, "bullet_577");
    }

    /**
     * バニラレシピテーブルに各種定形/不定形レシピを登録する
     */
    public void registerRecipes() {
        // 既存の登録をクリア
        unregisterRecipes();

        // 1. ピストル用空マガジン x3 (1列並び: 上＝鉄塊、中・下＝鉄インゴット)
        try {
            ItemStack emptyPistol = plugin.getGunItem().createAmmo(AmmoType.PISTOL_AMMO, 3);
            plugin.getGunItem().setMagazineAmmo(emptyPistol, 0);
            emptyPistol.setAmount(3);
            ShapedRecipe pistolRecipe = new ShapedRecipe(keyPistolEmpty, emptyPistol);
            pistolRecipe.shape("N", "I", "I");
            pistolRecipe.setIngredient('N', Material.IRON_NUGGET);
            pistolRecipe.setIngredient('I', Material.IRON_INGOT);
            Bukkit.addRecipe(pistolRecipe);
        } catch (Exception e) {
            plugin.getLogger().warning("ピストル用空マガジンレシピの登録に失敗しました: " + e.getMessage());
        }

        // 2. SMG用空マガジン x3 (2列並び: 上＝鉄塊x2、中・下＝鉄インゴットx4)
        try {
            ItemStack emptySmg = plugin.getGunItem().createAmmo(AmmoType.SMG_AMMO, 3);
            plugin.getGunItem().setMagazineAmmo(emptySmg, 0);
            emptySmg.setAmount(3);
            ShapedRecipe smgRecipe = new ShapedRecipe(keySmgEmpty, emptySmg);
            smgRecipe.shape("NN", "II", "II");
            smgRecipe.setIngredient('N', Material.IRON_NUGGET);
            smgRecipe.setIngredient('I', Material.IRON_INGOT);
            Bukkit.addRecipe(smgRecipe);
        } catch (Exception e) {
            plugin.getLogger().warning("SMG用空マガジンレシピの登録に失敗しました: " + e.getMessage());
        }

        // 3. スナイパー用空マガジン x2 (鉄のインゴット x5 + 鉄塊 x2)
        try {
            ItemStack emptySniper = plugin.getGunItem().createAmmo(AmmoType.SNIPER_AMMO, 2);
            plugin.getGunItem().setMagazineAmmo(emptySniper, 0);
            emptySniper.setAmount(2);
            ShapedRecipe sniperRecipe = new ShapedRecipe(keySniperEmpty, emptySniper);
            sniperRecipe.shape("I I", "I I", "NIN");
            sniperRecipe.setIngredient('I', Material.IRON_INGOT);
            sniperRecipe.setIngredient('N', Material.IRON_NUGGET);
            Bukkit.addRecipe(sniperRecipe);
        } catch (Exception e) {
            plugin.getLogger().warning("スナイパー用空マガジンレシピの登録に失敗しました: " + e.getMessage());
        }

        // 4. ショットガン用12ゲージ散弾 x8 (鉄のインゴット x4 + 火薬 x4 + 紙 x1)
        try {
            ItemStack birdshot = plugin.getGunItem().createAmmo(AmmoType.SHOTGUN_AMMO, 8);
            ShapelessRecipe shotgunRecipe = new ShapelessRecipe(keyShotgunBirdshot, birdshot);
            shotgunRecipe.addIngredient(4, Material.IRON_INGOT);
            shotgunRecipe.addIngredient(4, Material.GUNPOWDER);
            shotgunRecipe.addIngredient(1, Material.PAPER);
            Bukkit.addRecipe(shotgunRecipe);
        } catch (Exception e) {
            plugin.getLogger().warning("ショットガン用散弾レシピの登録に失敗しました: " + e.getMessage());
        }

        // 5. 9mm弾 x16 (銅インゴット x2 + 火薬 x2 + 鉄塊 x1)
        try {
            ItemStack bullet9mm = plugin.getGunItem().createAmmo(AmmoType.BULLET_9MM, 16);
            ShapelessRecipe recipe9mm = new ShapelessRecipe(keyBullet9mm, bullet9mm);
            recipe9mm.addIngredient(2, Material.COPPER_INGOT);
            recipe9mm.addIngredient(2, Material.GUNPOWDER);
            recipe9mm.addIngredient(1, Material.IRON_NUGGET);
            Bukkit.addRecipe(recipe9mm);
        } catch (Exception e) {
            plugin.getLogger().warning("9mm弾レシピの登録に失敗しました: " + e.getMessage());
        }

        // 6. .50 BMG弾 x8 (銅インゴット x3 + 火薬 x4 + 鉄インゴット x1)
        try {
            ItemStack bullet50bmg = plugin.getGunItem().createAmmo(AmmoType.BULLET_50BMG, 8);
            ShapelessRecipe recipe50bmg = new ShapelessRecipe(keyBullet50bmg, bullet50bmg);
            recipe50bmg.addIngredient(3, Material.COPPER_INGOT);
            recipe50bmg.addIngredient(4, Material.GUNPOWDER);
            recipe50bmg.addIngredient(1, Material.IRON_INGOT);
            Bukkit.addRecipe(recipe50bmg);
        } catch (Exception e) {
            plugin.getLogger().warning(".50 BMG弾レシピの登録に失敗しました: " + e.getMessage());
        }

        // 7. .577 紙薬莢（ミニエー弾） x8 (鉄インゴット x2 + 火薬 x3 + 紙 x2)
        try {
            ItemStack bullet577 = plugin.getGunItem().createAmmo(AmmoType.BULLET_577, 8);
            ShapelessRecipe recipe577 = new ShapelessRecipe(keyBullet577, bullet577);
            recipe577.addIngredient(2, Material.IRON_INGOT);
            recipe577.addIngredient(3, Material.GUNPOWDER);
            recipe577.addIngredient(2, Material.PAPER);
            Bukkit.addRecipe(recipe577);
        } catch (Exception e) {
            plugin.getLogger().warning(".577 紙薬莢レシピの登録に失敗しました: " + e.getMessage());
        }

        plugin.getLogger().info("空マガジン・各種弾丸のクラフトレシピを登録しました。");

        // オンライン全プレイヤーにただちにレシピを解放
        for (org.bukkit.entity.Player p : Bukkit.getOnlinePlayers()) {
            discoverAllRecipes(p);
        }
    }

    /**
     * 登録したレシピを削除する（プラグイン無効化・リロード時）
     */
    public void unregisterRecipes() {
        Bukkit.removeRecipe(keyPistolEmpty);
        Bukkit.removeRecipe(keySmgEmpty);
        Bukkit.removeRecipe(keySniperEmpty);
        Bukkit.removeRecipe(keyShotgunBirdshot);
        Bukkit.removeRecipe(keyBullet9mm);
        Bukkit.removeRecipe(keyBullet50bmg);
        Bukkit.removeRecipe(keyBullet577);
    }

    /**
     * 指定したプレイヤーに対して全公式レシピを解放（発見済みに）する
     */
    public void discoverAllRecipes(org.bukkit.entity.Player player) {
        if (player == null || !player.isOnline()) return;
        java.util.List<NamespacedKey> keys = java.util.Arrays.asList(
                keyPistolEmpty,
                keySmgEmpty,
                keySniperEmpty,
                keyShotgunBirdshot,
                keyBullet9mm,
                keyBullet50bmg,
                keyBullet577
        );
        player.discoverRecipes(keys);
    }
}
