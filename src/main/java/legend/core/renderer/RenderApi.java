package legend.core.renderer;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.Buffer;
import java.nio.FloatBuffer;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.function.Supplier;

public interface RenderApi {
  void init();
  void resize(final int renderWidth, final int renderHeight);
  Mesh makeMesh(final String name, final VertexOrder vertexOrder, final float[] vertexData, final int[] indices);
  Mesh makeMesh(final String name, final VertexOrder vertexOrder, final float[] vertexData, final int[] indices, final boolean textured, final boolean translucent, @Nullable final Translucency translucencyMode, final BufferUsage bufferUsage);
  Mesh makeMesh(final String name, final VertexOrder vertexOrder, final float[] vertexData, final int vertexCount);
  Mesh makeMesh(final String name, final VertexOrder vertexOrder, final float[] vertexData, final int vertexCount, final boolean textured, final boolean translucent, @Nullable final Translucency translucencyMode, final BufferUsage bufferUsage);
  Texture makeTexture(@Nullable final Buffer buffer, final String name, final int w, final int h, final TextureInternalFormat internalFormat, final TextureDataFormat dataFormat, final TextureDataType dataType, final boolean minFilter, final boolean magFilter, final boolean wrapS, final boolean wrapT);
  default Texture makeTexture(@Nullable final Buffer buffer, final String name, final int w, final int h, final TextureInternalFormat internalFormat, final TextureDataFormat dataFormat, final TextureDataType dataType, final boolean minFilter, final boolean magFilter, final boolean wrapS, final boolean wrapT, final boolean generateMipmaps, final float maxAnisotropy) {
    return this.makeTexture(buffer, name, w, h, internalFormat, dataFormat, dataType, minFilter, magFilter, wrapS, wrapT);
  }
  default Texture makeCompressedTexture(final CompressedTextureLoader.CompressedTexture compressed, final String name, final boolean minFilter, final boolean magFilter, final boolean wrapS, final boolean wrapT, final float maxAnisotropy) {
    throw new UnsupportedOperationException("Compressed textures are not supported by " + this.getClass().getSimpleName());
  }
  default boolean supportsCompressedFormat(final CompressedTextureLoader.CompressedFormat format) {
    return false;
  }
  default Texture makeR16uiTexture(final String name, final int w, final int h) {
    return this.makeTexture(null, name, w, h, TextureInternalFormat.R_32_UINT, TextureDataFormat.RED_INT, TextureDataType.UINT, false, false, false, false);
  }
  default boolean supportsR16uiTexture() {
    return false;
  }
  default boolean beginCopyToTexture(final Texture target, final int[] savedState) {
    return false;
  }
  default void endCopyToTexture(final int[] savedState) {}
  FrameBuffer makeFrameBuffer(final String name, final FrameBufferAttachment[] attachments);
  <Options extends ShaderOptions> Shader<Options> makeShader(final String name, final Path vert, final Path frag, final Function<Shader<Options>, Supplier<Options>> options) throws IOException;
  <Options extends ShaderOptions> Shader<Options> makeShader(final String name, final Path vert, final Path geom, final Path frag, final Function<Shader<Options>, Supplier<Options>> options) throws IOException;

  ShaderUniformBuffer makeUniformBuffer(final long size, final int binding);

  void clear(final boolean colour, final boolean depth, final boolean stencil);
  void clearColour(final float r, final float g, final float b);

  void viewport(final int x, final int y, final int w, final int h);

  default void invalidateDepth() {}
  void unbindFramebuffer();
  void unbindTexture();

  void initBatch(final RenderBatch batch);
  void backfaceCulling(final boolean enable);
  void enableDepthTest(final DepthComparator comparator);
  void disableDepthTest();
  void scissor(final QueuedModel<?, ?> model, final FloatBuffer scissorBuffer, final ShaderUniformBuffer scissorUniform);
  void translucency(@Nullable final Translucency translucency);

  void wireframe(final boolean enable);

  boolean debugEnabled();

  default void shutdown() {}
}
