package android.util;

public final class Log {
  private Log() { }

  public static int d(final String tag, final String message) {
    return 0;
  }

  public static int w(final String tag, final String message) {
    System.err.println(tag + ": " + message);
    return 0;
  }

  public static int w(final String tag, final String message, final Throwable t) {
    return w(tag, message + ": " + t);
  }
}
