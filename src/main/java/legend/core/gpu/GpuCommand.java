package legend.core.gpu;

/**
 * Legacy pre-RenderEngine GPU command hook kept for compatibility with existing
 * community mods (e.g., ScreenFX, EndinessScenery).
 */
public abstract class GpuCommand {
  public abstract void render(final Gpu gpu);
}
