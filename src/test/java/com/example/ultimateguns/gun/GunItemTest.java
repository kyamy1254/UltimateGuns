package com.example.ultimateguns.gun;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GunItem のアイテム表示名・Lore コンポーネント（非イタリック化）の単体テスト
 */
class GunItemTest {

    @Test
    @DisplayName("通常のアイテム名・Lore文字列はデフォルトの斜体が明示的に無効化される")
    void toItemComponentDisablesDefaultItalic() {
        Component name = GunItem.toItemComponent("&6ショットガン &7(Shotgun)");
        assertEquals(TextDecoration.State.FALSE, name.decoration(TextDecoration.ITALIC));

        Component loreLine = GunItem.toItemComponent("&7ダメージ: &c6 &8(ヘッドショット x1.8)");
        assertEquals(TextDecoration.State.FALSE, loreLine.decoration(TextDecoration.ITALIC));

        Component empty = GunItem.toItemComponent("");
        assertEquals(TextDecoration.State.FALSE, empty.decoration(TextDecoration.ITALIC));
    }

    @Test
    @DisplayName("明示的に &o を指定した場合は斜体指定が維持される")
    void toItemComponentPreservesExplicitItalic() {
        Component explicitItalic = GunItem.toItemComponent("&o斜体テスト");
        assertEquals(TextDecoration.State.TRUE, explicitItalic.decoration(TextDecoration.ITALIC));
    }

    @Test
    @DisplayName("既存アイテムのLoreリストからもデフォルト斜体が安全に取り除かれる")
    void stripDefaultItalicNormalizesExistingLore() {
        Component oldLine = Component.text("弾数: 15/15");
        assertEquals(TextDecoration.State.NOT_SET, oldLine.decoration(TextDecoration.ITALIC));

        List<Component> normalized = GunItem.stripDefaultItalic(List.of(oldLine));
        assertEquals(1, normalized.size());
        assertEquals(TextDecoration.State.FALSE, normalized.get(0).decoration(TextDecoration.ITALIC));
    }

    @Test
    @DisplayName("マガジンの最大スタック数が16に設定されている")
    void magazineMaxStackSizeIsSixteen() {
        assertEquals(16, GunItem.MAX_MAGAZINE_STACK_SIZE);
    }
}
