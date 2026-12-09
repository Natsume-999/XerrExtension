import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import com.beautiful.xerr.extension.shader.ShaderInjector;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL31.*;

public class ShaderCompileReview {
    private static final Pattern IMPORT = Pattern.compile(
        "(?m)^[ \\t]*#(moj_import|include)[ \\t]+<([^>]+)>[^\\r\\n]*");
    private static final Pattern VERSION = Pattern.compile("(?m)^[ \\t]*#version[^\\r\\n]*");
    private static final String[] STAGES = {"vsh", "fsh"};

    private record Overlay(String name, String fixture, String stem, String directive) {
        String path(String stage) {
            return name + "/assets/minecraft/shaders/core/" + stem + "." + stage;
        }
    }

    private static final List<Overlay> OVERLAYS = List.of(
        new Overlay("v1_21_6", "1_21_6", "rendertype_text", "moj_import"),
        new Overlay("v1_21_9", "1_21_9", "rendertype_text", "moj_import"),
        new Overlay("v260100", "26_1", "rendertype_text", "moj_import"),
        new Overlay("v260200", "26_2", "text", "moj_import"),
        new Overlay("v260300", "26_3", "text", "include")
    );

    private record Variant(String name, List<String> defines) {
        Variant(String name, String... defines) { this(name, List.of(defines)); }

        String preamble() {
            StringBuilder result = new StringBuilder();
            for (String define : defines) result.append("#define ").append(define).append('\n');
            return result.toString();
        }
    }

    private static List<Variant> variants(Overlay overlay) {
        if (overlay.stem.equals("rendertype_text")) return List.of(new Variant("default"));
        List<Variant> variants = new ArrayList<>(List.of(
            new Variant("gui", "IS_GUI"), new Variant("world"),
            new Variant("see-through", "IS_SEE_THROUGH"),
            new Variant("grayscale-gui", "IS_GUI", "IS_GRAYSCALE"),
            new Variant("grayscale-world", "IS_GRAYSCALE"),
            new Variant("grayscale-see-through", "IS_SEE_THROUGH", "IS_GRAYSCALE")
        ));
        if (overlay.name.equals("v260300")) {
            String[] constants = {"OIT", "OIT_COEFF_COUNT 8", "OIT_COEFF_ATTACHMENT_COUNT 2", "OIT_WAVELET_RANK 3"};
            for (Variant base : List.copyOf(variants)) {
                if (base.defines.contains("IS_GUI")) continue;
                for (String mode : List.of("DEPTH_BOUNDS", "TRANSMITTANCE", "ACCUMULATE")) {
                    List<String> defines = new ArrayList<>(base.defines);
                    defines.addAll(List.of(constants));
                    defines.add("OIT_" + mode);
                    if (!mode.equals("ACCUMULATE")) defines.add("OIT_ALPHA_ONLY");
                    variants.add(new Variant(base.name + "-oit-" + mode.toLowerCase(Locale.ROOT), defines));
                }
            }
        }
        return variants;
    }

    private static String includes(String source, Path vanilla,
                                   String directive, Set<String> seen) throws Exception {
        Matcher matches = IMPORT.matcher(source);
        StringBuilder output = new StringBuilder();
        while (matches.find()) {
            String resource = matches.group(2);
            if (!matches.group(1).equals(directive)) {
                throw new IllegalStateException("Unexpected #" + matches.group(1) + " <" + resource
                    + "> in a #" + directive + " shader");
            }
            String key = resource.contains(":") ? resource : "minecraft:" + resource;
            String expanded = "";
            // The legacy Mojang preprocessor includes each resolved file at most once per stage.
            if (!directive.equals("moj_import") || seen.add(key)) {
                String included;
                if (key.startsWith("minecraft:")) {
                    included = Files.readString(vanilla.resolve(key.substring("minecraft:".length())));

                } else {
                    throw new NoSuchFileException(key);
                }
                expanded = includes(VERSION.matcher(included).replaceAll(""), vanilla, directive, seen);
            }
            matches.appendReplacement(output, Matcher.quoteReplacement(expanded));
        }
        return matches.appendTail(output).toString();
    }

    private static String preprocess(String source, Path vanilla,
                                     Overlay overlay, Variant variant) throws Exception {
        String expanded = includes(source, vanilla, overlay.directive, new HashSet<>());
        int end = expanded.indexOf('\n') + 1;
        if (!expanded.startsWith("#version") || end == 0) throw new IllegalStateException("Missing #version");
        return expanded.substring(0, end) + variant.preamble() + expanded.substring(end);
    }

    private static String transform(String source, String mode, boolean vertex) {
        return mode.equals("injected") && vertex ? ShaderInjector.INSTANCE.injectVertexSource(source) : source;
    }

    private static int uploadBlock(int program, String name, int binding, float[] data) {
        int block = glGetUniformBlockIndex(program, name);
        if (block == GL_INVALID_INDEX) return 0;
        int buffer = glGenBuffers();
        glBindBuffer(GL_UNIFORM_BUFFER, buffer);
        glBufferData(GL_UNIFORM_BUFFER, data, GL_STATIC_DRAW);
        glUniformBlockBinding(program, block, binding);
        glBindBufferBase(GL_UNIFORM_BUFFER, binding, buffer);
        return buffer;
    }

    /** Verify hover pixels are preserved on both sides of the former tooltip boundary. */
    private static void checkFullHoverPixels(int program) {
        float[] transform = new float[40];
        for (int i : new int[]{0, 5, 10, 15, 16, 21, 26, 31, 32, 33, 34, 35}) transform[i] = 1;
        float[] projection = new float[16];
        projection[0] = 2f / 128;
        projection[5] = -2f / 128;
        projection[10] = projection[13] = projection[15] = 1;
        projection[12] = -1;
        int model = uploadBlock(program, "DynamicTransforms", 0, transform);
        int proj = uploadBlock(program, "Projection", 1, projection);
        int globals = uploadBlock(program, "Globals", 2, new float[12]);
        int vao = glGenVertexArrays(), vbo = glGenBuffers(), texture = glGenTextures();
        try {
            var pixels = BufferUtils.createByteBuffer(32 * 32 * 4);
            for (int i = 0; i < 32 * 32; i++) pixels.put(i * 4, (byte) 255).put(i * 4 + 3, (byte) 255);
            int[] corners = {0, 30, 30 * 32, 30 * 32 + 30};
            for (int i = 0; i < corners.length; i++) {
                int base = corners[i] * 4;
                pixels.put(base, (byte) (11 + i)).put(base + 2, (byte) (11 + i)).put(base + 3, (byte) 0);
            }
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 32, 32, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);

            // The glyph starts at x=76; the relocated image spans x=48..80 without clipping at x=64.
            float low = 0.5f / 32, high = 30.5f / 32;
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glBufferData(GL_ARRAY_BUFFER, new float[]{76, 70, 0, low, low, 76, 70, 0, low, high,
                76, 70, 0, high, low, 76, 70, 0, high, high}, GL_STATIC_DRAW);
            glEnableVertexAttribArray(0);
            glVertexAttribPointer(0, 3, GL_FLOAT, false, 20, 0L);
            glVertexAttrib4f(1, 144f / 255, 112f / 255, 32f / 255, 1);
            glEnableVertexAttribArray(2);
            glVertexAttribPointer(2, 2, GL_FLOAT, false, 20, 12L);
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program, "Sampler0"), 0);
            glViewport(0, 0, 16, 16);
            glDisable(GL_DEPTH_TEST);
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT);
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
            var samples = BufferUtils.createByteBuffer(8);
            glReadPixels(7, 7, 2, 1, GL_RGBA, GL_UNSIGNED_BYTE, samples);
            if (Byte.toUnsignedInt(samples.get(0)) != 255 || Byte.toUnsignedInt(samples.get(4)) != 255) {
                throw new IllegalStateException("Expected hover art on both sides of the former tooltip boundary. Red samples: "
                    + Byte.toUnsignedInt(samples.get(0)) + ", " + Byte.toUnsignedInt(samples.get(4)));
            }
        } finally {
            glUseProgram(0);
            glDeleteTextures(texture);
            glDeleteBuffers(vbo);
            glDeleteVertexArrays(vao);
            for (int buffer : new int[]{model, proj, globals}) if (buffer != 0) glDeleteBuffers(buffer);
        }
    }

    private static void report(List<String> report, String row) {
        report.add(row);
        System.out.println(row);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Expected Xerr root, vanilla fixtures and output directory");
        Path xerr = Path.of(args[0]), fixtures = Path.of(args[1]), output = Path.of(args[2]);
        Files.createDirectories(output);
        if (!GLFW.glfwInit()) throw new IllegalStateException("GLFW initialization failed");
        long window = 0;
        List<String> report = new ArrayList<>();
        int failures = 0;
        try {
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 3);
            GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
            window = GLFW.glfwCreateWindow(16, 16, "Shader compile review", 0, 0);
            if (window == 0) throw new IllegalStateException("Hidden OpenGL window failed");
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            report(report, "Driver: " + glGetString(GL_VENDOR) + " | " + glGetString(GL_RENDERER) + " | " + glGetString(GL_VERSION));
            for (String mode : List.of("original", "injected")) {
                int attempted = 0, compiled = 0, linked = 0;
                for (Overlay overlay : OVERLAYS) {
                    for (Variant variant : variants(overlay)) {
                        attempted++;
                        String label = mode + " " + overlay.name + " " + variant.name;
                        List<Integer> shaders = new ArrayList<>();
                        boolean both = true;
                        for (String stage : STAGES) {
                            try {
                                String path = overlay.path(stage);
                                boolean vertex = stage.equals("vsh");
                                String source = transform(Files.readString(xerr.resolve(path)), mode, vertex);
                                Path dir = output.resolve(mode).resolve(overlay.name).resolve(variant.name);
                                Files.createDirectories(dir);
                                Files.writeString(dir.resolve(overlay.stem + "." + stage + ".generated"), source);
                                source = preprocess(source, fixtures.resolve(overlay.fixture).resolve("include"), overlay, variant);
                                Files.writeString(dir.resolve(overlay.stem + "." + stage), source);
                                int shader = glCreateShader(vertex ? GL_VERTEX_SHADER : GL_FRAGMENT_SHADER);
                                shaders.add(shader);
                                glShaderSource(shader, source);
                                glCompileShader(shader);
                                boolean ok = glGetShaderi(shader, GL_COMPILE_STATUS) != 0;
                                String log = glGetShaderInfoLog(shader).strip();
                                report(report, label + " " + stage + (ok ? " PASS" : " FAIL") + (log.isEmpty() ? "" : "\n" + log));
                                both &= ok;
                                if (ok) compiled++;
                            } catch (Exception e) {
                                report(report, label + " " + stage + " FAIL " + e);
                                both = false;
                            }
                        }
                        if (both) {
                            int program = glCreateProgram();
                            for (int shader : shaders) glAttachShader(program, shader);
                            glLinkProgram(program);
                            boolean ok = glGetProgrami(program, GL_LINK_STATUS) != 0;
                            String log = glGetProgramInfoLog(program).strip();
                            report(report, label + " LINK" + (ok ? " PASS" : " FAIL") + (log.isEmpty() ? "" : "\n" + log));
                            if (ok) {
                                linked++;
                                if (mode.equals("injected") && overlay.name.equals("v260300") && variant.name.equals("gui")) {
                                    try {
                                        checkFullHoverPixels(program);
                                        report(report, "Full hover framebuffer PASS");
                                    } catch (IllegalStateException e) {
                                        failures++;
                                        report(report, "Full hover framebuffer FAIL: " + e.getMessage());
                                    }
                                }
                            }
                            glDeleteProgram(program);
                        }
                        for (int shader : shaders) glDeleteShader(shader);
                    }
                }
                failures += attempted - linked;
                report(report, "SUMMARY " + mode + " compiled=" + compiled + "/" + (attempted * 2)
                    + " linked=" + linked + "/" + attempted);
            }
        } finally {
            if (window != 0) GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
            Files.write(output.resolve("compile-results.txt"), report);
        }
        if (failures > 0) throw new IllegalStateException(failures + " shader program(s) failed review");
    }
}
