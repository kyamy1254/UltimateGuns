package com.example.ultimateguns.command;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.AmmoType;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.util.MessageUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * /guns コマンドハンドラ
 * サブコマンド: give, ammo, reload, list
 */
public class GunsCommand implements CommandExecutor, TabCompleter {

    private final UltimateGuns plugin;
    private final String prefix;

    public GunsCommand(UltimateGuns plugin) {
        this.plugin = plugin;
        this.prefix = plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "give" -> handleGive(sender, args);
            case "ammo" -> handleAmmo(sender, args);
            case "reload" -> handleReload(sender, args);
            case "list" -> handleList(sender);
            default -> sendHelp(sender);
        }
        return true;
    }

    /**
     * /guns give <銃種> [プレイヤー名]
     * 指定プレイヤーに銃を付与する
     */
    private void handleGive(CommandSender sender, String[] args) {
        if (!sender.hasPermission("ultimateguns.give")) {
            MessageUtil.send(sender, prefix, "&c権限が不足しています。");
            return;
        }
        if (args.length < 2) {
            MessageUtil.send(sender, prefix, "&c使い方: /guns give <銃種> [プレイヤー名]");
            return;
        }

        GunType gunType = GunType.fromConfigKey(args[1].toLowerCase());
        if (gunType == null) {
            MessageUtil.send(sender, prefix, "&c不明な銃種: &f" + args[1]);
            MessageUtil.send(sender, prefix, "&7銃種一覧: &f" + getGunTypeList());
            return;
        }

        // 対象プレイヤーの取得
        Player target;
        if (args.length >= 3) {
            target = Bukkit.getPlayer(args[2]);
            if (target == null) {
                MessageUtil.send(sender, prefix, "&cプレイヤーが見つかりません: &f" + args[2]);
                return;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            MessageUtil.send(sender, prefix, "&cコンソールから実行する場合はプレイヤー名を指定してください。");
            return;
        }

        ItemStack gun = plugin.getGunItem().createGun(gunType);
        target.getInventory().addItem(gun);
        MessageUtil.send(target, prefix, "&a銃を受け取りました: &f" + plugin.getGunManager().getGunData(gunType).getDisplayName());
        if (!sender.equals(target)) {
            MessageUtil.send(sender, prefix, "&a" + target.getName() + " に銃を付与しました: &f" + gunType.getConfigKey());
        }
    }

    /**
     * /guns ammo <弾薬種> [数量] [プレイヤー名]
     * 指定プレイヤーに弾薬を付与する
     */
    private void handleAmmo(CommandSender sender, String[] args) {
        if (!sender.hasPermission("ultimateguns.give")) {
            MessageUtil.send(sender, prefix, "&c権限が不足しています。");
            return;
        }
        if (args.length < 2) {
            MessageUtil.send(sender, prefix, "&c使い方: /guns ammo <弾薬種> [数量] [プレイヤー名]");
            return;
        }

        AmmoType ammoType = AmmoType.fromConfigKey(args[1].toUpperCase());
        if (ammoType == null) {
            MessageUtil.send(sender, prefix, "&c不明な弾薬種: &f" + args[1]);
            MessageUtil.send(sender, prefix, "&7弾薬種一覧: &f" + getAmmoTypeList());
            return;
        }

        // 数量（省略時は32）
        int amount = 32;
        if (args.length >= 3) {
            try {
                amount = Math.max(1, Math.min(Integer.parseInt(args[2]), 64));
            } catch (NumberFormatException e) {
                MessageUtil.send(sender, prefix, "&c数量は1〜64の整数で入力してください。");
                return;
            }
        }

        // 対象プレイヤーの取得
        Player target;
        if (args.length >= 4) {
            target = Bukkit.getPlayer(args[3]);
            if (target == null) {
                MessageUtil.send(sender, prefix, "&cプレイヤーが見つかりません: &f" + args[3]);
                return;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            MessageUtil.send(sender, prefix, "&cコンソールから実行する場合はプレイヤー名を指定してください。");
            return;
        }

        ItemStack ammo = plugin.getGunItem().createAmmo(ammoType, amount);
        target.getInventory().addItem(ammo);
        MessageUtil.send(target, prefix, "&a弾薬を受け取りました: &f" + ammoType.getConfigKey() + " x" + amount);
        if (!sender.equals(target)) {
            MessageUtil.send(sender, prefix, "&a" + target.getName() + " に弾薬を付与しました: &f" + ammoType.getConfigKey() + " x" + amount);
        }
    }

    /**
     * /guns reload [force]
     * プラグインの設定をリロードする（force指定時はデフォルト設定で上書き）
     */
    private void handleReload(CommandSender sender, String[] args) {
        if (!sender.hasPermission("ultimateguns.reload")) {
            MessageUtil.send(sender, prefix, "&c権限が不足しています。");
            return;
        }
        if (args.length >= 2 && args[1].equalsIgnoreCase("force")) {
            plugin.saveResource("config.yml", true);
            MessageUtil.send(sender, prefix, "&e設定ファイルをデフォルト設定で上書きリセットしました。");
        }
        plugin.reloadConfig();
        plugin.getGunManager().loadGuns();
        MessageUtil.send(sender, prefix, "&a設定をリロードしました。");
    }

    /**
     * /guns list
     * 銃の一覧を表示する
     */
    private void handleList(CommandSender sender) {
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
        MessageUtil.sendRaw(sender, "&6&l UltimateGuns - 銃一覧");
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");

        Map<GunType, GunData> allGuns = plugin.getGunManager().getAllGunData();
        for (Map.Entry<GunType, GunData> entry : allGuns.entrySet()) {
            GunData data = entry.getValue();
            MessageUtil.sendRaw(sender,
                    " " + data.getDisplayName()
                    + " &8(&7" + entry.getKey().getConfigKey() + "&8)"
            );
            MessageUtil.sendRaw(sender,
                    "   &7ダメージ:&f" + data.getDamage()
                    + " &7CD:&f" + data.getCooldownTicks() + "tick"
                    + " &7射程:&f" + data.getRange() + "m"
                    + " &7弾数:&f" + data.getMagazineSize()
            );
        }
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
        MessageUtil.sendRaw(sender, "&7/guns give <銃種> [プレイヤー] &8- 銃を付与");
        MessageUtil.sendRaw(sender, "&7/guns ammo <弾薬種> [数量] [プレイヤー] &8- 弾薬を付与");
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
    }

    /**
     * ヘルプを表示する
     */
    private void sendHelp(CommandSender sender) {
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
        MessageUtil.sendRaw(sender, "&6&l UltimateGuns &7v" + plugin.getDescription().getVersion());
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
        MessageUtil.sendRaw(sender, "&e/guns give &7<銃種> [プレイヤー]");
        MessageUtil.sendRaw(sender, "&e/guns ammo &7<弾薬種> [数量] [プレイヤー]");
        MessageUtil.sendRaw(sender, "&e/guns list &7- 銃一覧");
        MessageUtil.sendRaw(sender, "&e/guns reload &7- 設定リロード");
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
    }

    /**
     * 銃種の一覧文字列を返す
     */
    private String getGunTypeList() {
        return Arrays.stream(GunType.values())
                .map(GunType::getConfigKey)
                .collect(Collectors.joining(", "));
    }

    /**
     * 弾薬種の一覧文字列を返す
     */
    private String getAmmoTypeList() {
        return Arrays.stream(AmmoType.values())
                .map(AmmoType::getConfigKey)
                .collect(Collectors.joining(", "));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            completions.addAll(List.of("give", "ammo", "list", "reload"));
        } else if (args.length == 2) {
            switch (args[0].toLowerCase()) {
                case "give" -> Arrays.stream(GunType.values())
                        .map(GunType::getConfigKey)
                        .forEach(completions::add);
                case "ammo" -> Arrays.stream(AmmoType.values())
                        .map(AmmoType::getConfigKey)
                        .forEach(completions::add);
            }
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("give"))) {
            Bukkit.getOnlinePlayers().forEach(p -> completions.add(p.getName()));
        } else if (args.length == 3 && args[0].equalsIgnoreCase("ammo")) {
            completions.addAll(List.of("1", "8", "16", "32", "64"));
        } else if (args.length == 4 && args[0].equalsIgnoreCase("ammo")) {
            Bukkit.getOnlinePlayers().forEach(p -> completions.add(p.getName()));
        }

        return completions.stream()
                .filter(s -> s.toLowerCase().startsWith(args[args.length - 1].toLowerCase()))
                .collect(Collectors.toList());
    }
}
