import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL31.*;

public final class HotbarFontProbe {
    private record Point(float x, float y, float z, float r, float g, float b, float a) {}
    private static final float[] PROJ = new float[16];
    private static final float[] MODEL = new float[16];

    private static String source(String include, String count) {
        return "#version 330 core\n" +
            "uniform mat4 ProjMat; uniform mat4 ModelViewMat;\n" +
            "in vec3 Position; in vec4 Color; out vec3 CheckedPosition;\n" +
            "const bool HOTBAR_CLASSIC = false; const bool HOTBAR_LAYERED = false;\n" +
            include + "\n" + count + "\n" +
            "void main(){ vec3 p=Position; vec2 size=vec2(320.0,180.0); " +
            "if(HOTBAR_ENABLED && hotbarAtlasDepth(p.z)){ int slot=xextHotbarCountSlot(p.xy-hotbarOrigin(size)); " +
            "if(isHotbarSlot(slot)) placeHotbarVertex(p,slot,size); } CheckedPosition=p; gl_Position=vec4(0,0,0,1); }\n";
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("expected XerrExtension generated resource_pack.zip");
        try (ZipFile zip = new ZipFile(args[0])) {
            String include = new String(zip.getInputStream(zip.getEntry("assets/xerr_extension/shaders/include/hotbar_layout.glsl")).readAllBytes());
            String count = Files.readString(Path.of("src/main/resources/hotbar/text.glsl"));
            String shaderSource = source(include, count);
            if (!GLFW.glfwInit()) throw new IllegalStateException("GLFW init failed");
            long window = 0;
            try {
                GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
                GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
                GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 3);
                GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
                window = GLFW.glfwCreateWindow(32, 32, "Hotbar font geometry regression", 0, 0);
                if (window == 0) throw new IllegalStateException("GLFW context unavailable");
                GLFW.glfwMakeContextCurrent(window);
                GL.createCapabilities();
                int shader = glCreateShader(GL_VERTEX_SHADER);
                glShaderSource(shader, shaderSource);
                glCompileShader(shader);
                if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) throw new IllegalStateException(glGetShaderInfoLog(shader));
                int program = glCreateProgram();
                glAttachShader(program, shader);
                glTransformFeedbackVaryings(program, new String[]{"CheckedPosition"}, GL_INTERLEAVED_ATTRIBS);
                glLinkProgram(program);
                if (glGetProgrami(program, GL_LINK_STATUS) == 0) throw new IllegalStateException(glGetProgramInfoLog(program));
                int projection = glGetUniformLocation(program, "ProjMat");
                int model = glGetUniformLocation(program, "ModelViewMat");
                for (int i = 0; i < 16; i++) { PROJ[i] = MODEL[i] = 0; }
                PROJ[0] = 2f/320; PROJ[5] = -2f/180; PROJ[10] = PROJ[15] = 1;
                PROJ[12] = -1; PROJ[13] = 1;
                MODEL[0] = MODEL[5] = MODEL[10] = MODEL[15] = 1; MODEL[14] = -11000;
                glUseProgram(program);
                glUniformMatrix4fv(projection, false, PROJ);
                glUniformMatrix4fv(model, false, MODEL);

                float ox = 72, oy = 161;
                List<Point> tests = List.of(
                    new Point(ox+18.5f, oy+9, 0, 1, 0, 1, 1),
                    new Point(ox+19.0f, oy+17, 0, 0, 1, 1, 1),
                    new Point(ox+18.0f, oy+8.5f, 0, 1, 1, 0, 0.8f),
                    new Point(ox+4.5f, oy+9, 0, 0.1f, 0.8f, 0.2f, 0.6f),
                    new Point(ox+19.5f, oy+17, 0, 0.3f, 0.3f, 0.3f, 1),
                    new Point(ox+2.0f, oy+9, 0, 1, 0.2f, 0.2f, 1),
                    new Point(ox+20.5f, oy+9, 0, 1, 1, 1, 1),
                    new Point(ox+118.5f, oy+9, 0, 1, 1, 1, 1),
                    new Point(ox+18.5f, oy+18.5f, 0, 1, 1, 1, 1)
                );
                int vao = glGenVertexArrays(), vbo = glGenBuffers(), tbo = glGenBuffers();
                glBindVertexArray(vao);
                glBindBuffer(GL_ARRAY_BUFFER, vbo);
                float[] vertices = new float[tests.size()*7];
                for(int i=0;i<tests.size();i++) { Point p=tests.get(i); int j=i*7; vertices[j]=p.x;vertices[j+1]=p.y;vertices[j+2]=p.z;vertices[j+3]=p.r;vertices[j+4]=p.g;vertices[j+5]=p.b;vertices[j+6]=p.a; }
                glBufferData(GL_ARRAY_BUFFER, vertices, GL_STATIC_DRAW);
                glEnableVertexAttribArray(0); glVertexAttribPointer(0,3,GL_FLOAT,false,28,0L);
                glEnableVertexAttribArray(1); glVertexAttribPointer(1,4,GL_FLOAT,false,28,12L);
                glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER,tbo);
                glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER,tests.size()*12L,GL_STATIC_READ);
                glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER,0,tbo);
                glEnable(GL_RASTERIZER_DISCARD);
                glBeginTransformFeedback(GL_POINTS);
                glDrawArrays(GL_POINTS,0,tests.size());
                glEndTransformFeedback();
                var result=BufferUtils.createFloatBuffer(tests.size()*3);
                glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER,0,result);
                float[] targetShift={141,-10};
                java.util.Set<Integer> moved = java.util.Set.of(0,1,3);
                for(int i=0;i<tests.size();i++) {
                    Point p=tests.get(i); float x=result.get(i*3), y=result.get(i*3+1);
                    boolean shouldMove = moved.contains(i);
                    boolean didMove = Math.abs((x-p.x)-targetShift[0])<=0.02 && Math.abs((y-p.y)-targetShift[1])<=0.02;
                    boolean stayed = Math.abs(x-p.x)<=0.02 && Math.abs(y-p.y)<=0.02;
                    if(shouldMove ? !didMove : !stayed) throw new AssertionError("hotbar count geometry mismatch at sample "+i+": "+x+","+y);
                    System.out.println((shouldMove ? "PASS counts move sample " : "PASS unrelated text stays sample ")+i);
                }
                glDisable(GL_RASTERIZER_DISCARD); glDeleteBuffers(vbo);glDeleteBuffers(tbo);glDeleteVertexArrays(vao);glDeleteProgram(program);glDeleteShader(shader);
            } finally { if(window!=0)GLFW.glfwDestroyWindow(window);GLFW.glfwTerminate(); }
        }
    }
}
