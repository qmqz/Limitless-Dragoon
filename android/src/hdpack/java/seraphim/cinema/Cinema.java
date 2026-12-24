package seraphim.cinema;

import legend.core.renderer.Texture;
import legend.core.renderer.TextureDataFormat;
import legend.core.renderer.TextureDataType;
import legend.core.renderer.TextureInternalFormat;
import legend.core.renderer.opengles.GlesApi;
import legend.game.fmv.Fmv;
import legend.game.unpacker.FileData;
import org.legendofdragoon.modloader.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import static legend.core.GameEngine.MODS;
import static legend.core.GameEngine.RENDERER;
import static legend.game.android.ModGl.*;

/**
 * Only the texture supplied to the stock IKI quad is replaced. The game owns
 * decoding, output timing, letterboxing, audio, input, rumble and transitions.
 */
@Mod(id = "iki_cinema", version = "^3.0.0")
public final class Cinema {
    private static final Logger LOG = LogManager.getLogger(Cinema.class);
    private static boolean installed;
    private Field display, callback;
    private int restore, reconstruct;
    private boolean running, disabled;
    private static final String VERTEX = """
        #version 330 core
        out vec2 uv;
        void main() {
            uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
            gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
        }
        """;

    public Cinema() {
        if (!installed) {
            installed = true;
            // Mods can load before the engine creates the window and GL context.
            RENDERER.addTask(this::install);
        }
    }

    private void install() {
        if (!(RENDERER.api() instanceof GlesApi)) return;
        try {
            display = Fmv.class.getDeclaredField("displayTexture");
            callback = RENDERER.getClass().getDeclaredField("renderCallback");
            display.setAccessible(true);
            callback.setAccessible(true);
            restore = compile("restore.glsl");
            reconstruct = compile("reconstruct.glsl");
            RENDERER.events().onDraw(this::afterDraw);
            RENDERER.events().onClose(this::dispose);
        } catch (Exception | LinkageError failure) {
            dispose();
            LOG.warn("Cinema unavailable. Using the engine's original movie texture.", failure);
        }
    }

    private void dispose() {
        if (restore != 0) glDeleteProgram(restore);
        if (reconstruct != 0) glDeleteProgram(reconstruct);
        restore = reconstruct = 0;
    }

    private static int compile(String file) throws Exception {
        String fragment;
        try (var stream = Cinema.class.getResourceAsStream(file)) {
            if (stream == null) throw new IllegalArgumentException("Missing " + file);
            fragment = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        int vs = glCreateShader(GL_VERTEX_SHADER);
        int fs = glCreateShader(GL_FRAGMENT_SHADER);
        int program = glCreateProgram();
        try {
            glShaderSource(vs, VERTEX);
            glShaderSource(fs, fragment);
            for (int shader : new int[] { vs, fs }) {
                glCompileShader(shader);
                if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE)
                    throw new IllegalStateException(file + " " + glGetShaderInfoLog(shader));
                glAttachShader(program, shader);
            }
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE)
                throw new IllegalStateException(file + " " + glGetProgramInfoLog(program));
            return program;
        } catch (RuntimeException e) {
            glDeleteProgram(program);
            throw e;
        } finally {
            glDeleteShader(vs);
            glDeleteShader(fs);
        }
    }

    // The IKI callback captures the already loaded FileData. Read its first
    // frame size before frame 0 is decoded. Never replace or call the callback.
    // If an engine update changes that capture, wait for its native texture.
    private int firstWidth() throws IllegalAccessException {
        Object play = callback.get(RENDERER);
        for (var f : play.getClass().getDeclaredFields()) {
            if (f.getType() == FileData.class && seraphim.pixel.Art.accessible(f)) {
                FileData file = (FileData)f.get(play);
                // 24-byte sector header + 32-byte video header + 4-byte frame prefix
                if (file != null && file.size() >= 64 && file.readUShort(62) == 192)
                    return file.readUShort(60);
            }
        }
        return 0;
    }

    private void afterDraw() {
        if (!Fmv.isPlaying) { running = false; return; }
        if (running || disabled || !MODS.isLoaded("iki_cinema")) return;
        CinemaTexture texture = null;
        try {
            Texture old = (Texture)display.get(null);
            if (old != null && (!"FMV".equals(old.name) || old.height != 192)) return;
            int width = old == null ? firstWidth() : old.width;
            if (width != 320 && width != 640) return;
            texture = new CinemaTexture(width);
            texture.prepare();
            display.set(null, texture);
            if (old != null) old.delete();
            running = true;
        } catch (Exception | LinkageError failure) {
            if (texture != null) texture.delete();
            disabled = true;
            LOG.warn("Cinema could not attach to the IKI display. Retaining native playback.", failure);
        }
    }

    // To Fmv the upload side remains exactly the decoder width and height.
    // To QueuedModelStandard the sampler is the reconstructed colour surface.
    private final class CinemaTexture extends Texture {
        private Texture raw, corrected, result;
        private int fixFbo, scaleFbo, vao;
        private final int[] viewport = new int[4];
        private boolean ready;

        CinemaTexture(int width) { super("Cinema IKI", width, 192); }

        private static Texture image(String name, int w, int h) {
            return Texture.create(name, b -> {
                b.size(w, h);
                b.magFilter(true); b.minFilter(true);
                b.wrapS(false); b.wrapT(false);
            });
        }

        private void prepare() {
            // Both source widths use the same 320-unit quad. Match the actual
            // display lattice, including 4K, without de-anamorphosing twice.
            float scale = Math.clamp(RENDERER.getRenderHeight() / 240f, 2f, 12f);
            int w = Math.round(320 * scale), h = Math.round(192 * scale);
            raw = image("Cinema original", width, height);
            corrected = image("Cinema MDEC", width, height);
            result = image("Cinema reconstructed", w, h);
            vao = glGenVertexArrays();
            int fbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            int active = glGetInteger(GL_ACTIVE_TEXTURE);
            try {
                glActiveTexture(GL_TEXTURE0);
                fixFbo = glGenFramebuffers();
                scaleFbo = glGenFramebuffers();
                attach(fixFbo, corrected);
                attach(scaleFbo, result);
            } finally {
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo);
                glActiveTexture(active);
            }
        }

        private static void attach(int fbo, Texture colour) {
            colour.use(0);
            int id = glGetInteger(GL_TEXTURE_BINDING_2D);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, id, 0);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Incomplete IKI framebuffer");
        }

        private static void draw(int fbo, int program, Texture input, Texture output) {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo);
            glViewport(0, 0, output.width, output.height);
            glUseProgram(program);
            input.use(0);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        }

        private void refresh() {
            int fbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            int program = glGetInteger(GL_CURRENT_PROGRAM);
            int vertexArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
            glGetIntegerv(GL_VIEWPORT, viewport);
            boolean blend = glIsEnabled(GL_BLEND);
            boolean cull = glIsEnabled(GL_CULL_FACE);
            boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
            try {
                if (blend) glDisable(GL_BLEND);
                if (cull) glDisable(GL_CULL_FACE);
                if (scissor) glDisable(GL_SCISSOR_TEST);
                glBindVertexArray(vao);
                draw(fixFbo, restore, raw, corrected);
                draw(scaleFbo, reconstruct, corrected, result);
                ready = true;
            } catch (RuntimeException e) {
                disabled = true;
                ready = false;
                LOG.warn("Cinema render failed. Returning to the original texture.", e);
            } finally {
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo);
                glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
                glBindVertexArray(vertexArray);
                glUseProgram(program);
                if (blend) glEnable(GL_BLEND);
                if (cull) glEnable(GL_CULL_FACE);
                if (scissor) glEnable(GL_SCISSOR_TEST);
            }
        }

        @Override public void data(int x,int y,int w,int h,TextureDataType type,int[] pixels) {
            glActiveTexture(GL_TEXTURE0);
            raw.data(x,y,w,h,type,pixels);
            if (!disabled) refresh();
        }
        @Override public void data(int x,int y,int w,int h,TextureDataType type,ByteBuffer pixels) {
            glActiveTexture(GL_TEXTURE0);
            raw.data(x,y,w,h,type,pixels);
            if (!disabled) refresh();
        }
        @Override public void use() { use(0); }
        @Override public void use(int unit) { (ready ? result : raw).use(unit); }
        @Override public TextureInternalFormat internalFormat() { return raw.internalFormat(); }
        @Override public TextureDataFormat dataFormat() { return raw.dataFormat(); }
        @Override public TextureDataType dataType() { return raw.dataType(); }
        @Override public boolean minFilter() { return true; }
        @Override public boolean magFilter() { return true; }
        @Override public boolean wrapS() { return false; }
        @Override public boolean wrapT() { return false; }
        @Override public void delete() {
            if (raw != null) raw.delete();
            if (corrected != null) corrected.delete();
            if (result != null) result.delete();
            super.delete();
        }
        @Override protected void performDelete() {
            glDeleteFramebuffers(fixFbo);
            glDeleteFramebuffers(scaleFbo);
            glDeleteVertexArrays(vao);
        }
    }
}
