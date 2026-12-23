package org.lwjgl.opengles;

import java.util.Set;

/** LWJGL's GLES entry class; capabilities come from the current context. */
public final class GLES {
  private GLES() { }

  public static GLESCapabilities createCapabilities() {
    return getCapabilities();
  }

  /** Must be called with a context current, like LWJGL's. */
  public static GLESCapabilities getCapabilities() {
    final String extensions = GLES20.glGetString(GLES20.GL_EXTENSIONS);
    return new GLESCapabilities(extensions == null ? Set.of() : Set.of(java.util.Arrays.stream(extensions.trim().split("\\s+")).distinct().toArray(String[]::new)));
  }
}
