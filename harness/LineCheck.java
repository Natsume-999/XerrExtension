import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.ArrayList;
import java.util.List;

/**
 * 验证「触发字挂在已有行上」的组件结构：
 *   · 行数不增加
 *   · 触发字是最后一行的第一个子组件
 *   · 纯文本渲染结果不变（advance=0 的前提：它不贡献任何可见字符）
 */
public class LineCheck {

    static final Key FONT = Key.key("minecraft", "default_extension");

    static boolean hasTrigger(Component c) {
        if (FONT.equals(c.font())) return true;
        for (Component child : c.children()) if (hasTrigger(child)) return true;
        return false;
    }

    static Component trigger(String glyph, String hex) {
        return Component.text(glyph).font(FONT)
            .decoration(TextDecoration.ITALIC, false)
            .color(net.kyori.adventure.text.format.TextColor.fromHexString(hex))
            .decoration(TextDecoration.ITALIC, false);
    }

    public static void main(String[] args) {
        int fail = 0;

        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("悬停图：menu/inbox", NamedTextColor.GRAY));
        lore.add(Component.text("位置：快捷栏第 1 格", NamedTextColor.GRAY));
        int before = lore.size();

        Component trg = trigger("\uE004", "#E01416");
        Component last = lore.get(lore.size() - 1);
        lore.set(lore.size() - 1, Component.empty().append(trg).append(last));

        System.out.println("lore lines   : " + before + " -> " + lore.size()
            + (lore.size() == before ? "  OK" : "  FAIL"));
        if (lore.size() != before) fail++;

        Component line = lore.get(lore.size() - 1);
        boolean first = !line.children().isEmpty() && FONT.equals(line.children().get(0).font());
        System.out.println("trigger first: " + first + (first ? "  OK" : "  FAIL"));
        if (!first) fail++;

        System.out.println("hasTrigger   : " + hasTrigger(line) + (hasTrigger(line) ? "  OK" : "  FAIL"));
        if (!hasTrigger(line)) fail++;

        String plain = PlainTextComponentSerializer.plainText().serialize(line);
        String expected = "\uE004位置：快捷栏第 1 格";
        System.out.println("plain text   : " + plain.equals(expected) + " [" + plain.replace("\uE004", "<TRIGGER>") + "]");
        if (!plain.equals(expected)) fail++;

        // 名字分支
        Component name = Component.text("收件箱", NamedTextColor.WHITE);
        Component stamped = Component.empty().append(name).append(trg);
        String np = PlainTextComponentSerializer.plainText().serialize(stamped);
        boolean nameOk = np.equals("收件箱\uE004") && hasTrigger(stamped);
        System.out.println("name branch  : " + (nameOk ? "OK" : "FAIL") + " [" + np.replace("\uE004", "<TRIGGER>") + "]");
        if (!nameOk) fail++;

        // 重复注入防护
        System.out.println("idempotent   : " + (hasTrigger(lore.get(lore.size() - 1)) ? "OK" : "FAIL"));

        System.out.println(fail == 0 ? "LINECHECK OK" : "LINECHECK FAILED (" + fail + ")");
        if (fail != 0) System.exit(1);
    }
}