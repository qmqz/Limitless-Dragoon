package legend.core.platform;

/**
 * Stand-in for the PC window class, which shared code refers to for its vsync setting.
 * Android always presents in step with the display, so no window is ever an instance of this.
 */
public abstract class SdlWindow extends Window {
  public enum VsyncMode {
    OFF(0),
    ON(1),
    ADAPTIVE(-1);

    public final int swapInterval;

    VsyncMode(final int swapInterval) {
      this.swapInterval = swapInterval;
    }
  }


  public abstract void setVsyncMode(final VsyncMode mode);
  public abstract VsyncMode getVsyncMode();
}
