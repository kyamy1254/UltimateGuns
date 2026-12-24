package com.example.ultimateguns.command;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.config.GunConfigEditor;
import com.example.ultimateguns.gun.AmmoType;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.gun.GunItem;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.manager.AmmoManager;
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
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * /guns コマンドハンドラ
 * サブコマンド: give, ammo, reload, list
 */
public class GunsCommand implements CommandExecutor, TabCompleter {

    private final UltimateGuns plugin;

    public GunsCommand(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    private String getPrefix() {
        return plugin.getConfig().getString("prefix", "&8[&6UltimateGuns&8]&r");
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
            case "mag", "magazine" -> handleMag(sender, args);
            case "config" -> handleConfig(sender, label, args);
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
            MessageUtil.send(sender, getPrefix(), "&c権限が不足しています。");
            return;
        }
        if (args.length < 2) {
            MessageUtil.send(sender, getPrefix(), "&c使い方: /guns give <銃種> [プレイヤー名]");
            return;
        }

        GunType gunType = GunType.fromConfigKey(args[1].toLowerCase());
        if (gunType == null) {
            MessageUtil.send(sender, getPrefix(), "&c不明な銃種: &f" + args[1]);
            MessageUtil.send(sender, getPrefix(), "&7銃種一覧: &f" + getGunTypeList());
            return;
        }

        // 対象プレイヤーの取得
        Player target;
        if (args.length >= 3) {
            target = Bukkit.getPlayer(args[2]);
            if (target == null) {
                MessageUtil.send(sender, getPrefix(), "&cプレイヤーが見つかりません: &f" + args[2]);
                return;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            MessageUtil.send(sender, getPrefix(), "&cコンソールから実行する場合はプレイヤー名を指定してください。");
            return;
        }

        ItemStack gun = plugin.getGunItem().createGun(gunType);
        AmmoManager.giveOrDrop(target, gun);
        MessageUtil.send(target, getPrefix(), "&a銃を受け取りました: &f" + plugin.getGunManager().getGunData(gunType).getDisplayName());
        if (!sender.equals(target)) {
            MessageUtil.send(sender, getPrefix(), "&a" + target.getName() + " に銃を付与しました: &f" + gunType.getConfigKey());
        }
    }

    /**
     * /guns ammo <弾薬種> [数量] [プレイヤー名]
     * 指定プレイヤーに弾薬を付与する
     */
    private void handleAmmo(CommandSender sender, String[] args) {
        if (!sender.hasPermission("ultimateguns.give")) {
            MessageUtil.send(sender, getPrefix(), "&c権限が不足しています。");
            return;
        }
        if (args.length < 2) {
            MessageUtil.send(sender, getPrefix(), "&c使い方: /guns ammo <弾薬種> [数量] [プレイヤー名]");
            return;
        }

        AmmoType ammoType = AmmoType.fromConfigKey(args[1].toUpperCase());
        if (ammoType == null) {
            MessageUtil.send(sender, getPrefix(), "&c不明な弾薬種: &f" + args[1]);
            MessageUtil.send(sender, getPrefix(), "&7弾薬種一覧: &f" + getAmmoTypeList());
            return;
        }

        // 数量（省略時は32）
        int amount = 32;
        if (args.length >= 3) {
            try {
                amount = Math.max(1, Math.min(Integer.parseInt(args[2]), 64));
            } catch (NumberFormatException e) {
                MessageUtil.send(sender, getPrefix(), "&c数量は1〜64の整数で入力してください。");
                return;
            }
        }

        // 対象プレイヤーの取得
        Player target;
        if (args.length >= 4) {
            target = Bukkit.getPlayer(args[3]);
            if (target == null) {
                MessageUtil.send(sender, getPrefix(), "&cプレイヤーが見つかりません: &f" + args[3]);
                return;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            MessageUtil.send(sender, getPrefix(), "&cコンソールから実行する場合はプレイヤー名を指定してください。");
            return;
        }

        ItemStack ammo = plugin.getGunItem().createAmmo(ammoType, Math.min(amount, 64));
        if (plugin.getGunItem().isMagazine(ammo)) {
            int remaining = amount;
            while (remaining > 0) {
                int batch = Math.min(remaining, GunItem.MAX_MAGAZINE_STACK_SIZE);
                AmmoManager.giveOrDrop(target, plugin.getGunItem().createAmmo(ammoType, batch));
                remaining -= batch;
            }
        } else {
            AmmoManager.giveOrDrop(target, ammo);
        }
        MessageUtil.send(target, getPrefix(), "&a弾薬を受け取りました: &f" + ammoType.getConfigKey() + " x" + amount);
        if (!sender.equals(target)) {
            MessageUtil.send(sender, getPrefix(), "&a" + target.getName() + " に弾薬を付与しました: &f" + ammoType.getConfigKey() + " x" + amount);
        }
    }

    /**
     * /guns mag <マガジン種> [数量] [状態: full/empty/弾数] [プレイヤー名]
     * 指定プレイヤーにマガジンを付与する
     */
    private void handleMag(CommandSender sender, String[] args) {
        if (!sender.hasPermission("ultimateguns.give")) {
            MessageUtil.send(sender, getPrefix(), "&c権限が不足しています。");
            return;
        }
        if (args.length < 2) {
            MessageUtil.send(sender, getPrefix(), "&c使い方: /guns mag <マガジン種> [数量] [full/empty/弾数] [プレイヤー名]");
            return;
        }

        AmmoType ammoType = AmmoType.fromConfigKey(args[1].toUpperCase());
        if (ammoType == null) {
            MessageUtil.send(sender, getPrefix(), "&c不明なマガジン種: &f" + args[1]);
            MessageUtil.send(sender, getPrefix(), "&7マガジン種一覧: &fPISTOL_AMMO, SNIPER_AMMO, SMG_AMMO");
            return;
        }

        int amount = 1;
        if (args.length >= 3) {
            try {
                amount = Math.max(1, Math.min(Integer.parseInt(args[2]), 64));
            } catch (NumberFormatException ignored) {}
        }

        Player target = null;
        String stateArg = "full";

        for (int i = 2; i < args.length; i++) {
            String arg = args[i];
            Player p = Bukkit.getPlayer(arg);
            if (p != null) {
                target = p;
            } else if (arg.equalsIgnoreCase("full") || arg.equalsIgnoreCase("empty")) {
                stateArg = arg.toLowerCase();
            } else {
                try {
                    int val = Integer.parseInt(arg);
                    if (i == 2 && val >= 1 && val <= 64 && args.length > 3 && !args[3].equalsIgnoreCase("full") && !args[3].equalsIgnoreCase("empty") && Bukkit.getPlayer(args[3]) == null) {
                        stateArg = String.valueOf(val);
                    } else if (i > 2) {
                        stateArg = String.valueOf(val);
                    }
                } catch (NumberFormatException ignored) {}
            }
        }

        if (target == null) {
            if (sender instanceof Player p) {
                target = p;
            } else {
                MessageUtil.send(sender, getPrefix(), "&cコンソールから実行する場合はプレイヤー名を指定してください。");
                return;
            }
        }

        ItemStack sampleMag = plugin.getGunItem().createAmmo(ammoType, 1);
        if (plugin.getGunItem().isMagazine(sampleMag)) {
            int max = plugin.getGunItem().getMagazineMaxAmmo(sampleMag);
            int targetAmmo = max;
            if (stateArg.equals("empty")) {
                targetAmmo = 0;
            } else if (!stateArg.equals("full")) {
                try {
                    targetAmmo = Math.max(0, Math.min(Integer.parseInt(stateArg), max));
                } catch (NumberFormatException ignored) {}
            }
            int remaining = amount;
            while (remaining > 0) {
                int batch = Math.min(remaining, GunItem.MAX_MAGAZINE_STACK_SIZE);
                ItemStack magStack = plugin.getGunItem().createAmmo(ammoType, batch);
                plugin.getGunItem().setMagazineAmmo(magStack, targetAmmo);
                magStack.setAmount(batch);
                AmmoManager.giveOrDrop(target, magStack);
                remaining -= batch;
            }
            stateArg = targetAmmo + "/" + max;
        } else {
            ItemStack ammo = plugin.getGunItem().createAmmo(ammoType, amount);
            AmmoManager.giveOrDrop(target, ammo);
            stateArg = "弾薬スタック";
        }

        MessageUtil.send(target, getPrefix(), "&aマガジンを受け取りました: &f" + ammoType.getConfigKey() + " (&e" + stateArg + "&f) x" + amount);
        if (!sender.equals(target)) {
            MessageUtil.send(sender, getPrefix(), "&a" + target.getName() + " にマガジンを付与しました: &f" + ammoType.getConfigKey() + " (&e" + stateArg + "&f) x" + amount);
        }
    }

    /**
     * /guns config <list|get|info|edit|reset|diff|save|help> ...
     * EnhancedEnchantBook 準拠の設定閲覧・一時変更(temp)・永続保存(save)・リセットコマンド
     */
    private void handleConfig(CommandSender sender, String label, String[] args) {
        if (!sender.hasPermission("ultimateguns.config") && !sender.hasPermission("ultimateguns.reload")) {
            MessageUtil.send(sender, getPrefix(), "&c権限が不足しています。");
            return;
        }
        GunConfigEditor editor = plugin.getConfigEditor();
        if (editor == null) {
            MessageUtil.send(sender, getPrefix(), "&c設定エディタが初期化されていません。");
            return;
        }
        if (args.length == 1 || args[1].equalsIgnoreCase("help")) {
            sendConfigHelp(sender, label);
            return;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "get", "info" -> {
                if (args.length != 3) {
                    MessageUtil.send(sender, getPrefix(), "&c使い方: /" + label + " config " + action + " <key>");
                    return;
                }
                GunConfigEditor.SettingInfo info = editor.inspect(args[2]).orElse(null);
                if (info == null) {
                    MessageUtil.send(sender, getPrefix(), "&c不明な設定キーです: &f" + args[2]);
                    return;
                }
                sendConfigInfoPanel(sender, info);
            }
            case "edit" -> {
                if (args.length < 4) {
                    MessageUtil.send(sender, getPrefix(), "&c使い方: /" + label + " config edit <key> <value> [temp|save]");
                    return;
                }
                // 末尾が temp / save の場合は反映モードとして解釈し、それ以外は値の一部として結合（display-name等の空白対応）
                GunConfigEditor.PersistenceMode mode = GunConfigEditor.PersistenceMode.TEMP;
                int valueEnd = args.length;
                if (args.length >= 5) {
                    GunConfigEditor.PersistenceMode maybeMode = parsePersistenceMode(args[args.length - 1]);
                    if (maybeMode != null) {
                        mode = maybeMode;
                        valueEnd = args.length - 1;
                    }
                }
                String rawValue = String.join(" ", Arrays.copyOfRange(args, 3, valueEnd));
                try {
                    GunConfigEditor.EditResult result = editor.edit(args[2], rawValue, mode);
                    GunConfigEditor.SettingInfo info = result.info();
                    plugin.applyRuntimeConfigChange(info.key());
                    if (mode == GunConfigEditor.PersistenceMode.SAVE) {
                        MessageUtil.send(sender, getPrefix(),
                                "&a設定を更新し config.yml に保存しました: &e" + info.key()
                                        + " &7(&f" + GunConfigEditor.formatValue(result.previousValue())
                                        + " &7→ &b" + GunConfigEditor.formatValue(info.currentValue()) + "&7)");
                    } else {
                        MessageUtil.send(sender, getPrefix(),
                                "&a設定を一時変更しました &6[一時]&a: &e" + info.key()
                                        + " &7(&f" + GunConfigEditor.formatValue(result.previousValue())
                                        + " &7→ &b" + GunConfigEditor.formatValue(info.currentValue()) + "&7)");
                        MessageUtil.send(sender, getPrefix(),
                                "&7※この変更はメモリ上のみ反映中です。永続化するには &f/" + label + " config save &7を実行してください。");
                    }
                } catch (Exception ex) {
                    MessageUtil.send(sender, getPrefix(), "&c設定変更に失敗しました (&f" + args[2] + "&c): &f" + ex.getMessage());
                }
            }
            case "reset" -> {
                if (args.length != 3 && args.length != 4) {
                    MessageUtil.send(sender, getPrefix(), "&c使い方: /" + label + " config reset <key> [temp|save]");
                    return;
                }
                GunConfigEditor.PersistenceMode mode = GunConfigEditor.PersistenceMode.TEMP;
                if (args.length == 4) {
                    mode = parsePersistenceMode(args[3]);
                    if (mode == null) {
                        MessageUtil.send(sender, getPrefix(), "&c反映モードは temp または save を指定してください: &f" + args[3]);
                        return;
                    }
                }
                try {
                    GunConfigEditor.EditResult result = editor.reset(args[2], mode);
                    GunConfigEditor.SettingInfo info = result.info();
                    plugin.applyRuntimeConfigChange(info.key());
                    if (mode == GunConfigEditor.PersistenceMode.SAVE) {
                        MessageUtil.send(sender, getPrefix(),
                                "&a設定を既定値へリセットし保存しました: &e" + info.key()
                                        + " &f= &b" + GunConfigEditor.formatValue(info.currentValue()));
                    } else {
                        MessageUtil.send(sender, getPrefix(),
                                "&a設定を既定値へ一時リセットしました: &e" + info.key()
                                        + " &f= &b" + GunConfigEditor.formatValue(info.currentValue()));
                        if (info.temporary()) {
                            MessageUtil.send(sender, getPrefix(),
                                    "&7※永続化するには &f/" + label + " config save &7を実行してください。");
                        }
                    }
                } catch (Exception ex) {
                    MessageUtil.send(sender, getPrefix(), "&cリセットに失敗しました (&f" + args[2] + "&c): &f" + ex.getMessage());
                }
            }
            case "list" -> handleConfigList(sender, label, editor, args);
            case "diff" -> {
                if (args.length != 2) {
                    MessageUtil.send(sender, getPrefix(), "&c使い方: /" + label + " config diff");
                    return;
                }
                List<GunConfigEditor.SettingInfo> changed = editor.diff();
                if (changed.isEmpty()) {
                    MessageUtil.send(sender, getPrefix(), "&7既定値から変更されている設定項目はありません。");
                    return;
                }
                MessageUtil.sendRaw(sender, "&8&m------------------------------------");
                MessageUtil.sendRaw(sender, "&6&l UltimateGuns - 設定差分一覧 &7(" + changed.size() + "件)");
                MessageUtil.sendRaw(sender, "&8&m------------------------------------");
                for (GunConfigEditor.SettingInfo info : changed) {
                    String badge = buildConfigStatusBadge(info);
                    MessageUtil.sendRaw(sender, "&e" + info.key() + " &f= &b"
                            + GunConfigEditor.formatValue(info.currentValue())
                            + (badge.isEmpty() ? "" : " " + badge));
                    MessageUtil.sendRaw(sender, "&7  └ 既定値: &f" + GunConfigEditor.formatValue(info.defaultValue())
                            + (info.temporary() ? " &7/ 保存値: &f" + GunConfigEditor.formatValue(info.persistedValue()) : ""));
                }
                MessageUtil.sendRaw(sender, "&8&m------------------------------------");
            }
            case "save" -> {
                if (args.length != 2) {
                    MessageUtil.send(sender, getPrefix(), "&c使い方: /" + label + " config save");
                    return;
                }
                try {
                    GunConfigEditor.SaveResult saved = editor.saveTemporary();
                    if (saved.savedKeyCount() == 0) {
                        MessageUtil.send(sender, getPrefix(), "&7保存対象の一時変更はありません。");
                        return;
                    }
                    MessageUtil.send(sender, getPrefix(),
                            "&a一時変更 &e" + saved.savedKeyCount() + "件 &aを &f" + saved.fileName() + " &aへ保存しました。");
                } catch (Exception ex) {
                    MessageUtil.send(sender, getPrefix(), "&c保存に失敗しました: &f" + ex.getMessage());
                }
            }
            default -> sendConfigHelp(sender, label);
        }
    }

    private void handleConfigList(CommandSender sender, String label, GunConfigEditor editor, String[] args) {
        if (args.length > 4) {
            MessageUtil.send(sender, getPrefix(), "&c使い方: /" + label + " config list [filter|page] [page]");
            return;
        }
        String filter = null;
        int requestedPage = 1;
        if (args.length == 3) {
            Integer maybePage = parsePositiveInt(args[2]);
            if (maybePage != null) {
                requestedPage = maybePage;
            } else {
                filter = args[2];
            }
        } else if (args.length == 4) {
            filter = args[2];
            Integer maybePage = parsePositiveInt(args[3]);
            if (maybePage == null) {
                MessageUtil.send(sender, getPrefix(), "&cページ番号は1以上の整数で指定してください。");
                return;
            }
            requestedPage = maybePage;
        }

        List<GunConfigEditor.SettingInfo> items = editor.list(filter);
        if (items.isEmpty()) {
            MessageUtil.send(sender, getPrefix(), "&7該当する設定項目が見つかりません: &f" + (filter == null ? "all" : filter));
            return;
        }

        final int pageSize = 8;
        int maxPages = Math.max(1, (items.size() + pageSize - 1) / pageSize);
        int page = Math.max(1, Math.min(maxPages, requestedPage));
        int from = (page - 1) * pageSize;
        int to = Math.min(items.size(), from + pageSize);

        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
        MessageUtil.sendRaw(sender, "&6&l UltimateGuns - 設定一覧 &7(" + (filter == null ? "all" : filter) + ")");
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
        for (int i = from; i < to; i++) {
            GunConfigEditor.SettingInfo info = items.get(i);
            String badge = buildConfigStatusBadge(info);
            String defaultNote = info.modifiedFromDefault()
                    ? " &8(既定: " + GunConfigEditor.formatValue(info.defaultValue()) + ")"
                    : "";
            MessageUtil.sendRaw(sender, "&e" + info.key() + " &f= &b" + GunConfigEditor.formatValue(info.currentValue())
                    + (badge.isEmpty() ? "" : " " + badge) + defaultNote);
            MessageUtil.sendRaw(sender, "&7  └ " + info.description());
        }
        String filterHint = (filter == null || filter.isBlank()) ? "" : filter + " ";
        MessageUtil.sendRaw(sender, "&7ページ &e" + page + "&7/&e" + maxPages + " &8(全" + items.size()
                + "件) | &f/" + label + " config list " + filterHint + "<ページ>");
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
    }

    private void sendConfigInfoPanel(CommandSender sender, GunConfigEditor.SettingInfo info) {
        String badge = buildConfigStatusBadge(info);
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
        MessageUtil.sendRaw(sender, "&6&l 設定詳細: &e" + info.key());
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
        MessageUtil.sendRaw(sender, "&e▶ &7現在値: &b" + GunConfigEditor.formatValue(info.currentValue())
                + (badge.isEmpty() ? "" : " " + badge));
        MessageUtil.sendRaw(sender, "&e▶ &7既定値: &f" + GunConfigEditor.formatValue(info.defaultValue()));
        MessageUtil.sendRaw(sender, "&e▶ &7保存値: &f" + GunConfigEditor.formatValue(info.persistedValue()));
        MessageUtil.sendRaw(sender, "&e▶ &7型: &f" + info.typeName());
        MessageUtil.sendRaw(sender, "&e▶ &7説明: &f" + info.description());
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
    }

    private void sendConfigHelp(CommandSender sender, String label) {
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
        MessageUtil.sendRaw(sender, "&6&l UltimateGuns - 設定コマンド");
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
        MessageUtil.sendRaw(sender, "&e/" + label + " config list &7[フィルタ|ページ] [ページ] &8- 設定一覧");
        MessageUtil.sendRaw(sender, "&e/" + label + " config get &7<key> &8- 項目の詳細表示");
        MessageUtil.sendRaw(sender, "&e/" + label + " config edit &7<key> <value> [temp|save] &8- 設定変更");
        MessageUtil.sendRaw(sender, "&e/" + label + " config reset &7<key> [temp|save] &8- 既定値へ戻す");
        MessageUtil.sendRaw(sender, "&e/" + label + " config diff &8- 変更済み・未保存の一覧");
        MessageUtil.sendRaw(sender, "&e/" + label + " config save &8- 一時変更を config.yml へ保存");
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
    }

    private static String buildConfigStatusBadge(GunConfigEditor.SettingInfo info) {
        if (info.temporary()) {
            return "&6[一時]";
        }
        if (info.modifiedFromDefault()) {
            return "&a[変更済]";
        }
        return "";
    }

    private static GunConfigEditor.PersistenceMode parsePersistenceMode(String raw) {
        if (raw == null) return null;
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "temp" -> GunConfigEditor.PersistenceMode.TEMP;
            case "save" -> GunConfigEditor.PersistenceMode.SAVE;
            default -> null;
        };
    }

    private static Integer parsePositiveInt(String raw) {
        try {
            int val = Integer.parseInt(raw);
            return val > 0 ? val : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * /guns reload [force]
     * プラグインの設定をリロードする（force指定時はデフォルト設定で上書き）
     */
    private void handleReload(CommandSender sender, String[] args) {
        if (!sender.hasPermission("ultimateguns.reload")) {
            MessageUtil.send(sender, getPrefix(), "&c権限が不足しています。");
            return;
        }
        if (args.length >= 2 && args[1].equalsIgnoreCase("force")) {
            plugin.saveResource("config.yml", true);
            MessageUtil.send(sender, getPrefix(), "&e設定ファイルをデフォルト設定で上書きリセットしました。");
        }
        plugin.reloadPluginConfig();
        plugin.getGunManager().loadGuns();
        if (plugin.getRecipeManager() != null) {
            plugin.getRecipeManager().registerRecipes();
        }
        if (plugin.getAdsManager() != null) {
            plugin.getAdsManager().cleanupAll();
        }
        if (plugin.getHudManager() != null) {
            plugin.getHudManager().start();
        }
        MessageUtil.send(sender, getPrefix(), "&a設定をリロードしました。");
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
        MessageUtil.sendRaw(sender, "&7/guns mag <マガジン種> [数量] [状態] [プレイヤー] &8- マガジンを付与");
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
    }

    /**
     * ヘルプを表示する
     */
    private void sendHelp(CommandSender sender) {
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
        MessageUtil.sendRaw(sender, "&6&l UltimateGuns &7v" + plugin.getPluginMeta().getVersion());
        MessageUtil.sendRaw(sender, "&8&m------------------------------------");
        MessageUtil.sendRaw(sender, "&e/guns give &7<銃種> [プレイヤー]");
        MessageUtil.sendRaw(sender, "&e/guns ammo &7<弾薬種> [数量] [プレイヤー]");
        MessageUtil.sendRaw(sender, "&e/guns mag &7<マガジン種> [数量] [full/empty/弾数] [プレイヤー]");
        MessageUtil.sendRaw(sender, "&e/guns config &7<list|get|edit|reset|diff|save> &8- 設定の閲覧・編集");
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
            completions.addAll(List.of("give", "ammo", "mag", "magazine", "config", "list", "reload"));
        } else if (args[0].equalsIgnoreCase("config")) {
            return suggestConfig(sender, args);
        } else if (args.length == 2) {
            switch (args[0].toLowerCase()) {
                case "give" -> Arrays.stream(GunType.values())
                        .map(GunType::getConfigKey)
                        .forEach(completions::add);
                case "ammo", "mag", "magazine" -> Arrays.stream(AmmoType.values())
                        .map(AmmoType::getConfigKey)
                        .forEach(completions::add);
                case "reload" -> completions.add("force");
            }
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("give"))) {
            Bukkit.getOnlinePlayers().forEach(p -> completions.add(p.getName()));
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("ammo") || args[0].equalsIgnoreCase("mag") || args[0].equalsIgnoreCase("magazine"))) {
            completions.addAll(List.of("1", "8", "16", "32", "64"));
        } else if (args.length == 4 && args[0].equalsIgnoreCase("ammo")) {
            Bukkit.getOnlinePlayers().forEach(p -> completions.add(p.getName()));
        } else if (args.length == 4 && (args[0].equalsIgnoreCase("mag") || args[0].equalsIgnoreCase("magazine"))) {
            completions.addAll(List.of("full", "empty"));
            Bukkit.getOnlinePlayers().forEach(p -> completions.add(p.getName()));
        } else if (args.length == 5 && (args[0].equalsIgnoreCase("mag") || args[0].equalsIgnoreCase("magazine"))) {
            Bukkit.getOnlinePlayers().forEach(p -> completions.add(p.getName()));
        }

        return completions.stream()
                .filter(s -> s.toLowerCase().startsWith(args[args.length - 1].toLowerCase()))
                .collect(Collectors.toList());
    }

    private List<String> suggestConfig(CommandSender sender, String[] args) {
        if (!sender.hasPermission("ultimateguns.config") && !sender.hasPermission("ultimateguns.reload")) {
            return List.of();
        }
        GunConfigEditor editor = plugin.getConfigEditor();
        if (editor == null) return List.of();

        String prefix = args[args.length - 1];
        if (args.length == 2) {
            return matchPrefix(List.of("edit", "get", "info", "list", "diff", "reset", "save", "help"), prefix);
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        if (args.length == 3) {
            if (Set.of("edit", "get", "info", "reset").contains(action)) {
                return matchKey(editor.allKeys(), prefix);
            }
            if ("list".equals(action)) {
                LinkedHashSet<String> filters = new LinkedHashSet<>(List.of("all", "guns", "ammo", "damage", "ads", "effects", "hud", "1", "2", "3"));
                for (GunType type : GunType.values()) {
                    filters.add("guns." + type.getConfigKey());
                }
                return matchKey(filters, prefix);
            }
            return List.of();
        }

        if (args.length == 4) {
            if ("edit".equals(action)) {
                return matchPrefix(editor.suggestValues(args[2]), prefix);
            }
            if ("reset".equals(action)) {
                return matchPrefix(List.of("temp", "save"), prefix);
            }
            if ("list".equals(action)) {
                return matchPrefix(List.of("1", "2", "3", "4", "5"), prefix);
            }
            return List.of();
        }

        if (args.length == 5 && "edit".equals(action)) {
            return matchPrefix(List.of("temp", "save"), prefix);
        }
        return List.of();
    }

    private static List<String> matchKey(Collection<String> choices, String prefix) {
        List<String> starts = matchPrefix(choices, prefix);
        String lower = prefix.toLowerCase(Locale.ROOT);
        if (!starts.isEmpty() || lower.isEmpty()) {
            return starts;
        }
        return choices.stream()
                .filter(s -> s.toLowerCase(Locale.ROOT).contains(lower))
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private static List<String> matchPrefix(Collection<String> choices, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return choices.stream()
                .filter(s -> s.toLowerCase(Locale.ROOT).startsWith(lower))
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }
}
