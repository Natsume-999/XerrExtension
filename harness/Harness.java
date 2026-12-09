import com.beautiful.xerr.extension.hover.HoverRegistry;
import com.beautiful.xerr.extension.pack.PackBuilder;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

import java.io.File;

/**
 * 离线跑一遍 PackBuilder：用真实的 Xerr 包 + 真实的 assets 目录，
 * 产出和线上完全一样的一个 zip，供后续逐项校验。
 */
public class Harness {

    public static void main(String[] args) throws Exception {
        String root = args.length > 0 ? args[0] : ".";
        File dataDir = new File(root, "plugins/XerrExtension");
        File xerr = new File(root, "plugins/Xerr/generated/resource_pack.zip");
        File outDir = new File(dataDir, "generated");

        System.out.println("root    = " + new File(root).getAbsolutePath());
        System.out.println("assets  = " + new File(dataDir, "assets"));
        System.out.println("xerr    = " + xerr + " (exists=" + xerr.isFile() + ", len=" + xerr.length() + ")");

        HoverRegistry registry = new HoverRegistry(new File(dataDir, HoverRegistry.DIR)).reload();
        System.out.println("hovers  = " + registry.getEntries().size());
        for (HoverRegistry.Entry e : registry.getEntries().values()) {
            System.out.println("   " + e.getId() + "  size=" + e.getSize() + "  glyph=U+"
                    + Integer.toHexString(e.getGlyph().codePointAt(0)).toUpperCase());
        }

        Function1<String, Unit> debug = new Function1<String, Unit>() {
            @Override
            public Unit invoke(String s) {
                System.out.println("[debug] " + s);
                return Unit.INSTANCE;
            }
        };

        PackBuilder builder = new PackBuilder(outDir, registry, new PackBuilder.Options("resource_pack.zip", true), debug);
        PackBuilder.Result r = builder.build(xerr);
        if (r == null) {
            System.out.println("RESULT = null  (build failed)");
            System.exit(2);
        }
        System.out.println("RESULT  = " + r.getFile().getAbsolutePath());
        System.out.println("entries = " + r.getEntries());
        System.out.println("bytes   = " + r.getBytes());
        System.out.println("millis  = " + r.getMillis());
        System.out.println("changed = " + r.getChanged());
        System.out.println("injected= " + r.getInjected());
        System.out.println("hovers  = " + r.getHovers());
    }
}