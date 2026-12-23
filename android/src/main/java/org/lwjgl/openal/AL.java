package org.lwjgl.openal;

/** AL capability entry points (LWJGL-shaped). */
public final class AL {
  private AL() { }

  public static ALCapabilities createCapabilities(final ALCCapabilities alcCapabilities) {
    return new ALCapabilities();
  }

  /** Every capability here is a constant, so there's no per-context state to look up. */
  public static ALCapabilities getCapabilities() {
    return new ALCapabilities();
  }
}
