import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** 交付物校验：贴图标记 → 透明；片元原样；顶点注入 9 处且不写 Color；mcmeta 一致 */
public class Verify {

    static String base = "C:\\Users\\Admin\\Desktop\\生存服";

    public static void main(String[] a) throws Exception {
        Path xerr = Paths.get(base, "plugins", "Xerr", "generated", "resource_pack.zip");
        Path mine = Paths.get(base, "plugins", "XerrExtension", "generated", "resource_pack.zip");
        if (!Files.isRegularFile(mine)) throw new IllegalStateException("missing " + mine);

        Map<String, byte[]> theirs = readAll(xerr);
        Map<String, byte[]> ours = readAll(mine);
        int fail = 0;

        // 1) Xerr 的每一个条目都还在
        int missing = 0;
        for (String n : theirs.keySet()) if (!ours.containsKey(n)) { missing++; if (missing <= 5) System.out.println("  MISSING " + n); }
        System.out.println("entries   : ours=" + ours.size() + " xerr=" + theirs.size() + " missing=" + missing);
        if (missing != 0) fail++;

        // 2) pack.mcmeta 逐字节一致
        byte[] m1 = theirs.get("pack.mcmeta"), m2 = ours.get("pack.mcmeta");
        System.out.println("mcmeta    : " + (Arrays.equals(m1, m2) ? "IDENTICAL" : "DIFFERENT"));
        if (!Arrays.equals(m1, m2)) fail++;

        // 3) 片元着色器必须和 Xerr 原版一字不差
        int fshTotal = 0, fshSame = 0;
        for (String n : theirs.keySet()) {
            if (!(n.endsWith("/shaders/core/text.fsh") || n.endsWith("/shaders/core/rendertype_text.fsh"))) continue;
            fshTotal++;
            if (Arrays.equals(theirs.get(n), ours.get(n))) fshSame++;
            else System.out.println("  FSH CHANGED " + n);
        }
        System.out.println("fragment  : " + fshSame + "/" + fshTotal + " untouched");
        if (fshSame != fshTotal) fail++;

        // 4) 顶点着色器：9 处注入，且绝不写 Color
        int vshTotal = 0, vshInjected = 0, badColor = 0, badFlag = 0;
        for (String n : ours.keySet()) {
            if (!(n.endsWith("/shaders/core/text.vsh") || n.endsWith("/shaders/core/rendertype_text.vsh"))) continue;
            vshTotal++;
            String s = new String(ours.get(n), java.nio.charset.StandardCharsets.UTF_8);
            if (s.contains("=== XerrExtension hover ===")) vshInjected++;
            if (s.contains("Color = vec4(1.0)")) badColor++;
            if (!s.contains("xerrBitmapColorOverride = true;")) badFlag++;
            if (s.contains("xerrBitmapColorOverride = true;")) {
                int at = s.indexOf("xerrBitmapColorOverride = true;");
                int use = s.indexOf("if (xerrBitmapColorOverride) vertexColor.rgb = vec3(1.0);");
                if (use < 0 || use < at) { badFlag++; System.out.println("  FLAG USED BEFORE SET " + n); }
            }
        }
        System.out.println("vertex    : " + vshInjected + "/" + vshTotal + " injected, illegalColor=" + badColor + ", badFlag=" + badFlag);
        if (badColor != 0 || badFlag != 0 || vshInjected == 0) fail++;

        // 5) 悬停贴图：标记边与签名色必须 alpha=0、RGB 精确
        int pngs = 0, pngOk = 0;
        for (Map.Entry<String, byte[]> e : ours.entrySet()) {
            String n = e.getKey();
            if (!n.startsWith("assets/minecraft/textures/font/default_extension/") || !n.endsWith(".png")) continue;
            pngs++;
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(e.getValue()));
            if (img == null) { System.out.println("  UNREADABLE " + n); continue; }
            int side = img.getWidth();
            int[] want = {0x0B000B, 0x0C000C, 0x0D000D, 0x0E000E};
            int[] xs = {0, side - 2, 0, side - 2};
            int[] ys = {0, 0, side - 2, side - 2};
            boolean ok = img.getHeight() == side;
            for (int i = 0; i < 4 && ok; i++) ok = check(img.getRGB(xs[i], ys[i]), want[i]);
            if (ok) ok = check(img.getRGB(side / 2, 0), 0x76D776);       // 上边标记边
            if (ok) ok = check(img.getRGB(0, side / 2), 0x76D776);       // 左边标记边
            if (ok) ok = img.getRGB(side / 2, side / 2) >>> 24 == 255;   // 中间是不透明内容
            if (ok) pngOk++;
            else System.out.println("  BAD PNG " + n + " side=" + side);
        }
        System.out.println("hover png : " + pngOk + "/" + pngs + " markers transparent+exact");
        if (pngs != pngOk || pngs == 0) fail++;

        // 6) 字体
        byte[] font = ours.get("assets/minecraft/font/default_extension.json");
        System.out.println("font json : " + (font == null ? "MISSING" : new String(font, java.nio.charset.StandardCharsets.UTF_8)));
        if (font == null) fail++;

        System.out.println(fail == 0 ? "VERIFY OK" : "VERIFY FAILED (" + fail + ")");
        if (fail != 0) System.exit(1);
    }

    static boolean check(int argb, int wantRgb) {
        int rgb = argb & 0x00FFFFFF;
        int alpha = (argb >>> 24) & 0xFF;
        return rgb == wantRgb && alpha == 0;
    }

    static Map<String, byte[]> readAll(Path zip) throws IOException {
        Map<String, byte[]> out = new LinkedHashMap<>();
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory()) continue;
                try (InputStream in = zf.getInputStream(e)) { out.put(e.getName(), in.readAllBytes()); }
            }
        }
        return out;
    }
}