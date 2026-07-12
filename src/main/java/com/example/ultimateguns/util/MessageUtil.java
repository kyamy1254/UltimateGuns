package com.example.ultimateguns.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;

/**
 * メッセージ送信ユーティリティクラス
 */
public final class MessageUtil {

    private MessageUtil() {}

    /**
     * プレフィックス付きメッセージを送信する
     * @param sender 送信先
     * @param prefix プレフィックス文字列（カラーコード付き）
     * @param message メッセージ（カラーコード付き）
     */
    public static void send(CommandSender sender, String prefix, String message) {
        String full = prefix + " " + message;
        sender.sendMessage(toLegacy(full));
    }

    /**
     * プレフィックスなしでメッセージを送信する
     * @param sender 送信先
     * @param message メッセージ（カラーコード付き）
     */
    public static void sendRaw(CommandSender sender, String message) {
        sender.sendMessage(toLegacy(message));
    }

    /**
     * プレフィックス付きでアクションバーにメッセージを表示する
     * @param player 送信先プレイヤー
     * @param prefix プレフィックス
     * @param message メッセージ（カラーコード付き）
     */
    public static void sendActionBar(org.bukkit.entity.Player player, String prefix, String message) {
        String full = prefix + " " + message;
        player.sendActionBar(toLegacy(full));
    }

    /**
     * プレフィックスなしでアクションバーにメッセージを表示する
     * @param player 送信先プレイヤー
     * @param message メッセージ（カラーコード付き）
     */
    public static void sendActionBar(org.bukkit.entity.Player player, String message) {
        player.sendActionBar(toLegacy(message));
    }

    /**
     * レガシーカラーコード文字列をAdventureコンポーネントに変換する
     * @param text カラーコード(&)付き文字列
     * @return Adventure Component
     */
    public static Component toLegacy(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }
}
